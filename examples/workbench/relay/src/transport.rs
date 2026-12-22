//! Bounded, loopback-only NIP-01 relays. Each append reaches open
//! subscriptions on the reader socket, including appends made during history.
use super::{atomic_write, replaceable::Latest, Result, PEOPLE};
use nostr::prelude::{Event, Keys, Kind, PublicKey};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::collections::HashMap;
use std::net::{SocketAddr, TcpListener, TcpStream};
use std::path::{Path, PathBuf};
use std::sync::{
    atomic::{AtomicBool, Ordering},
    Arc, Mutex,
};
use std::thread::{self, JoinHandle};
use std::time::Duration;
use tungstenite::handshake::server::{ErrorResponse, Request, Response};
use tungstenite::{protocol::WebSocketConfig, Message, WebSocket};

const TIMEOUT: Duration = Duration::from_secs(4);
const TICK: Duration = Duration::from_millis(150);
pub(super) const CAPACITY: usize = 2048;
type Ws = WebSocket<TcpStream>;

#[derive(Clone, Copy, Debug, Eq, PartialEq, Serialize, Deserialize, Default)]
#[serde(rename_all = "lowercase")]
pub enum Mode {
    #[default]
    Online,
    Offline,
    Denied,
    Auth,
    Readonly,
    Lost,
}

fn socket_setup(stream: &TcpStream) -> Result<()> {
    stream.set_read_timeout(Some(TIMEOUT))?;
    stream.set_write_timeout(Some(TIMEOUT))?;
    stream.set_nodelay(true)?;
    Ok(())
}

fn read(ws: &mut Ws) -> Result<Value> {
    Ok(serde_json::from_str(ws.read()?.to_text()?)?)
}

fn poll(ws: &mut Ws) -> Result<Option<Value>> {
    match ws.read() {
        Ok(msg) => Ok(Some(serde_json::from_str(msg.to_text()?)?)),
        Err(tungstenite::Error::Io(e))
            if matches!(
                e.kind(),
                std::io::ErrorKind::TimedOut | std::io::ErrorKind::WouldBlock
            ) =>
        {
            Ok(None)
        }
        Err(e) => Err(e.into()),
    }
}

fn write(ws: &mut Ws, msg: Value) -> Result<()> {
    ws.send(Message::Text(msg.to_string().into()))?;
    Ok(())
}

pub(super) const LISTS: [(Kind, &str); 4] = [
    (Kind::Metadata, "profiles.json"),
    (Kind::MuteList, "mutes.json"),
    (Kind::Bookmarks, "bookmarks.json"),
    (Kind::ContactList, "follows.json"),
];

fn kinds() -> Vec<u16> {
    std::iter::once(1)
        .chain(LISTS.iter().map(|(kind, _)| kind.as_u16()))
        .collect()
}

struct Log {
    events: Mutex<Vec<Event>>,
    lists: Vec<Mutex<Latest>>,
    path: PathBuf,
    owners: Vec<PublicKey>,
    mode: Mutex<Mode>,
    stop: AtomicBool,
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Filter {
    kinds: Vec<u16>,
    authors: Option<Vec<PublicKey>>,
}

impl Log {
    fn mode(&self) -> Mode {
        self.mode.lock().map(|m| *m).unwrap_or(Mode::Offline)
    }
    fn store(&self, event: Event) -> Result<&'static str> {
        event.verify()?;
        if let Some((index, (_, file))) = LISTS
            .iter()
            .enumerate()
            .find(|(_, (kind, _))| *kind == event.kind)
        {
            return self.lists[index]
                .lock()
                .map_err(|_| "replacement storage unavailable")?
                .store(&self.path.with_file_name(file), event, &self.owners);
        }
        if event.kind != Kind::TextNote
            || !self.owners.contains(&event.pubkey)
            || event.content.len() > 32_768
        {
            return Err("invalid: local text notes only".into());
        }
        let mut events = self.events.lock().map_err(|_| "inbox unavailable")?;
        if events.iter().any(|e| e.id == event.id) {
            return Ok("duplicate: already stored");
        }
        if events.len() >= CAPACITY {
            return Err("restricted: local inbox full".into());
        }
        events.push(event);
        if let Err(e) = atomic_write(&self.path, &*events) {
            events.pop();
            return Err(e);
        }
        Ok("")
    }
    fn since(&self, cursor: usize) -> Result<Vec<Event>> {
        Ok(self.events.lock().map_err(|_| "inbox unavailable")?[cursor..].to_vec())
    }
}

fn serve(stream: TcpStream, secret: &str, log: &Log) -> Result<()> {
    if log.mode() == Mode::Offline {
        return Ok(());
    }
    socket_setup(&stream)?;
    let conf = WebSocketConfig::default()
        .max_message_size(Some(128 * 1024))
        .max_frame_size(Some(128 * 1024));
    let mut ws = tungstenite::accept_hdr_with_config(
        stream,
        |req: &Request, response: Response| {
            if req.uri().path() != secret || req.headers().contains_key("origin") {
                let mut err = ErrorResponse::new(None);
                *err.status_mut() = tungstenite::http::StatusCode::FORBIDDEN;
                return Err(err);
            }
            Ok(response)
        },
        Some(conf),
    )
    .map_err(|_| "handshake rejected")?;
    let frame = read(&mut ws)?;
    match frame[0].as_str() {
        Some("EVENT") => {
            let event: Event = serde_json::from_value(frame[1].clone())?;
            let id = event.id;
            let mode = log.mode();
            let saved = if matches!(mode, Mode::Online | Mode::Lost) {
                log.store(event)
            } else {
                Err("restricted: no write".into())
            };
            if mode != Mode::Lost {
                write(
                    &mut ws,
                    json!([
                        "OK",
                        id,
                        saved.is_ok(),
                        saved.unwrap_or("error: write rejected")
                    ]),
                )?;
            }
        }
        Some("REQ") if frame[1].is_string() => {
            let filter: Filter = serde_json::from_value(frame[2].clone())?;
            let allowed = kinds();
            if filter.kinds.is_empty()
                || filter.kinds.len() > allowed.len()
                || filter.kinds.iter().enumerate().any(|(i, k)| {
                    !allowed.contains(k) || filter.kinds[..i].contains(k)
                })
                || filter
                    .authors
                    .as_ref()
                    .is_some_and(|keys| keys.len() > log.owners.len())
            {
                return write(&mut ws, json!(["NOTICE", "Unsupported filter"]));
            }
            let notes = filter.kinds.contains(&1);
            let sub = &frame[1];
            let mut cursor = 0;
            let mut lists: Vec<_> = LISTS
                .iter()
                .zip(&log.lists)
                .filter(|((kind, _), _)| filter.kinds.contains(&kind.as_u16()))
                .map(|(_, list)| (list, HashMap::new()))
                .collect();
            let mut history = true;
            ws.get_mut().set_read_timeout(Some(TICK))?;
            while !log.stop.load(Ordering::Acquire) {
                match log.mode() {
                    Mode::Offline => break,
                    Mode::Denied => {
                        write(&mut ws, json!(["CLOSED", sub, "restricted: denied"]))?;
                        break;
                    }
                    Mode::Auth => {
                        write(&mut ws, json!(["CLOSED", sub, "auth-required: login"]))?;
                        break;
                    }
                    _ => {}
                }
                // Capture the history boundary under the same lock as appends.
                // Never hold that lock during I/O to a slow reader.
                let mut batch = if notes { log.since(cursor)? } else { vec![] };
                cursor += batch.len();
                for (records, seen) in &mut lists {
                    records
                        .lock()
                        .map_err(|_| "list unavailable")?
                        .changes(seen, &mut batch);
                }
                if let Some(authors) = &filter.authors {
                    batch.retain(|event| authors.contains(&event.pubkey));
                }
                if history {
                    batch.reverse();
                }
                for event in batch {
                    write(&mut ws, json!(["EVENT", sub, event]))?;
                }
                if history {
                    write(&mut ws, json!(["EOSE", sub]))?;
                    history = false;
                }
                if let Some(msg) = poll(&mut ws)? {
                    if msg != json!(["CLOSE", sub]) {
                        return Err("unexpected request".into());
                    }
                    break;
                }
            }
        }
        _ => write(
            &mut ws,
            json!([
                "NOTICE",
                "Only text notes, profiles, contacts, mute lists, bookmarks and subscriptions are supported"
            ]),
        )?,
    }
    let _ = ws.close(None);
    Ok(())
}

pub struct Server {
    pub endpoint: String,
    addr: SocketAddr,
    log: Arc<Log>,
    handle: Option<JoinHandle<()>>,
}

impl Server {
    pub fn open(root: &Path, owners: Vec<PublicKey>) -> Result<Self> {
        std::fs::create_dir_all(root)?;
        let path = root.join("events.json");
        let events: Vec<Event> = if path.try_exists()? {
            serde_json::from_reader(std::fs::File::open(&path)?)?
        } else {
            vec![]
        };
        for event in &events {
            event.verify()?;
            if !owners.contains(&event.pubkey) || event.kind != Kind::TextNote {
                return Err("unknown local profile".into());
            }
        }
        if events.len() > CAPACITY {
            return Err("inbox overflow".into());
        }
        let lists = LISTS
            .iter()
            .map(|(kind, file)| Latest::open(&root.join(file), &owners, *kind).map(Mutex::new))
            .collect::<Result<Vec<_>>>()?;
        let listener = TcpListener::bind(("127.0.0.1", 0))?;
        let addr = listener.local_addr()?;
        let cap = format!("/{}", Keys::generate().public_key().to_hex());
        let endpoint = format!("ws://{addr}{cap}");
        let log = Arc::new(Log {
            events: Mutex::new(events),
            lists,
            path,
            owners,
            mode: Mutex::new(Mode::Online),
            stop: AtomicBool::new(false),
        });
        let shared = log.clone();
        let handle = thread::Builder::new()
            .name("fieldnotes-local".into())
            .spawn(move || {
                let mut workers: Vec<JoinHandle<()>> = vec![];
                while let Ok((stream, _)) = listener.accept() {
                    if shared.stop.load(Ordering::Acquire) {
                        break;
                    }
                    workers.retain(|w| !w.is_finished());
                    if workers.len() >= 16 {
                        continue;
                    }
                    let state = shared.clone();
                    let secret = cap.clone();
                    workers.push(thread::spawn(move || {
                        let _ = serve(stream, &secret, &state);
                    }));
                }
                for worker in workers {
                    let _ = worker.join();
                }
            })?;
        Ok(Self {
            endpoint,
            addr,
            log,
            handle: Some(handle),
        })
    }

    pub fn set_mode(&self, mode: Mode) -> Result<()> {
        *self.log.mode.lock().map_err(|_| "relay unavailable")? = mode;
        Ok(())
    }

    pub fn mode(&self) -> Mode {
        self.log.mode()
    }

    pub fn publish(&self, event: &Event) -> Result<()> {
        publish_signed(&self.endpoint, event)
    }
}

/// Write an already signed event to a loopback relay. Never accepts an
/// actor, chooses a signer, or contacts an external host.
pub fn publish_signed(endpoint: &str, event: &Event) -> Result<()> {
    let mut ws = connect(endpoint)?;
    write(&mut ws, json!(["EVENT", event]))?;
    let ack = read(&mut ws)?;
    if ack[0] != "OK" || ack[1] != event.id.to_hex() || ack[2] != true {
        return Err("relay rejected the event".into());
    }
    Ok(())
}

impl Drop for Server {
    fn drop(&mut self) {
        self.log.stop.store(true, Ordering::Release);
        let _ = TcpStream::connect_timeout(&self.addr, TIMEOUT);
        if let Some(handle) = self.handle.take() {
            let _ = handle.join();
        }
    }
}

fn connect(endpoint: &str) -> Result<Ws> {
    let (port, _) = endpoint
        .strip_prefix("ws://127.0.0.1:")
        .and_then(|s| s.split_once('/'))
        .ok_or("not loopback")?;
    let stream =
        TcpStream::connect_timeout(&SocketAddr::from(([127, 0, 0, 1], port.parse()?)), TIMEOUT)?;
    socket_setup(&stream)?;
    Ok(tungstenite::client(endpoint, stream)?.0)
}

fn event(frame: &Value, profiles: bool) -> Result<Event> {
    let e: Event = serde_json::from_value(frame[2].clone())?;
    e.verify()?;
    if e.kind != Kind::TextNote && !(profiles && LISTS.iter().any(|(kind, _)| *kind == e.kind)) {
        return Err("unexpected kind".into());
    }
    Ok(e)
}

/// Independent reader. No access to pending operations, identities or relay storage.
pub fn receive(endpoint: &str) -> Result<Vec<Event>> {
    history(endpoint, false)
}

pub(super) fn history(endpoint: &str, profiles: bool) -> Result<Vec<Event>> {
    let mut ws = connect(endpoint)?;
    let sub = "fieldnotes-inbox";
    let kinds = if profiles { kinds() } else { vec![1] };
    write(&mut ws, json!(["REQ",sub,{"kinds":kinds}]))?;
    let limit = CAPACITY
        + if profiles {
            LISTS.len() * PEOPLE.len()
        } else {
            0
        };
    let mut events = Vec::new();
    loop {
        let msg = read(&mut ws)?;
        if msg[1] != sub {
            return Err("subscription mismatch".into());
        }
        match msg[0].as_str() {
            Some("EOSE") => break,
            Some("EVENT") if events.len() < limit => events.push(event(&msg, profiles)?),
            _ => return Err("unexpected relay frame".into()),
        }
    }
    write(&mut ws, json!(["CLOSE", sub]))?;
    events.reverse();
    Ok(events)
}

pub(super) fn subscribe(
    endpoint: &str,
    stop: &AtomicBool,
    mut callback: impl FnMut(&str, Vec<Event>) -> Result<()>,
) -> Result<()> {
    let mut ws = connect(endpoint)?;
    let sub = "fieldnotes-live";
    write(&mut ws, json!(["REQ",sub,{"kinds":kinds()}]))?;
    let mut history = Some(Vec::new());
    while !stop.load(Ordering::Acquire) {
        let Some(frame) = poll(&mut ws)? else {
            continue;
        };
        if frame[1] != sub {
            return Err("invalid subscription".into());
        }
        match frame[0].as_str() {
            Some("EOSE") => {
                let mut events = history.take().ok_or("duplicate EOSE")?;
                events.reverse();
                callback("online", events)?;
                ws.get_mut().set_read_timeout(Some(TICK))?;
            }
            Some("CLOSED") => {
                let auth = frame[2]
                    .as_str()
                    .unwrap_or("")
                    .starts_with("auth-required:");
                callback(if auth { "auth" } else { "denied" }, vec![])?;
                return Ok(());
            }
            Some("EVENT") => {
                let event = event(&frame, true)?;
                if let Some(batch) = &mut history {
                    if batch.len() >= CAPACITY + LISTS.len() * PEOPLE.len() {
                        return Err("history overflow".into());
                    }
                    batch.push(event);
                } else {
                    callback("live", vec![event])?;
                }
            }
            _ => return Err("unsupported frame".into()),
        }
    }
    write(&mut ws, json!(["CLOSE", sub]))
}
