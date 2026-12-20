//! A loopback-only, one-thread NIP-01 subset for local text observations. A REQ
//! is a snapshot, followed by EOSE. There is no remote discovery or live fan-out.
use nostr::prelude::{Event, Keys, Kind, PublicKey};
use serde_json::{json, Value};
use std::net::{SocketAddr, TcpListener, TcpStream};
use std::path::Path;
use std::sync::{
    atomic::{AtomicBool, Ordering},
    Arc,
};
use std::thread::{self, JoinHandle};
use std::time::Duration;
use tungstenite::handshake::server::{ErrorResponse, Request, Response};
use tungstenite::{protocol::WebSocketConfig, Message, WebSocket};

use super::{atomic_write, Result};

const TIMEOUT: Duration = Duration::from_secs(4);
const CAPACITY: usize = 512;

type Ws = WebSocket<TcpStream>;

fn socket_setup(stream: &TcpStream) -> Result<()> {
    stream.set_read_timeout(Some(TIMEOUT))?;
    stream.set_write_timeout(Some(TIMEOUT))?;
    stream.set_nodelay(true)?;
    Ok(())
}

fn read(ws: &mut Ws) -> Result<Value> {
    let msg = ws.read()?;
    Ok(serde_json::from_str(msg.to_text()?)?)
}

fn write(ws: &mut Ws, msg: Value) -> Result<()> {
    ws.send(Message::Text(msg.to_string().into()))?;
    Ok(())
}

fn store(
    events: &mut Vec<Event>,
    event: Event,
    path: &Path,
    owners: &[PublicKey],
) -> Result<&'static str> {
    event.verify()?;
    if event.kind != Kind::TextNote
        || !owners.contains(&event.pubkey)
        || event.content.len() > 32_768
    {
        return Err("invalid: local text notes only".into());
    }
    if events.iter().any(|e| e.id == event.id) {
        return Ok("duplicate: already stored");
    }
    if events.len() >= CAPACITY {
        return Err("restricted: local inbox full".into());
    }
    events.push(event);
    if let Err(e) = atomic_write(path, events) {
        events.pop();
        return Err(e);
    }
    Ok("")
}

fn serve(
    stream: TcpStream,
    secret: &str,
    events: &mut Vec<Event>,
    path: &Path,
    owners: &[PublicKey],
) -> Result<()> {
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
            let saved = store(events, event, path, owners);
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
        Some("REQ") if frame[1].is_string() && frame[2] == json!({"kinds":[1]}) => {
            for event in events.iter().rev() {
                write(&mut ws, json!(["EVENT", frame[1], event]))?;
            }
            write(&mut ws, json!(["EOSE", frame[1]]))?;
            if read(&mut ws)? != json!(["CLOSE", frame[1]]) {
                return Err("missing close".into());
            }
        }
        _ => write(
            &mut ws,
            json!([
                "NOTICE",
                "Only text notes and snapshot subscriptions are supported"
            ]),
        )?,
    }
    let _ = ws.close(None);
    Ok(())
}

pub struct Server {
    pub endpoint: String,
    addr: SocketAddr,
    stop: Arc<AtomicBool>,
    handle: Option<JoinHandle<()>>,
}

impl Server {
    pub fn open(root: &Path, owners: Vec<PublicKey>) -> Result<Self> {
        let path = root.join("events.json");
        let mut events: Vec<Event> = if path.try_exists()? {
            serde_json::from_reader(std::fs::File::open(&path)?)?
        } else {
            vec![]
        };
        for event in &events {
            event.verify()?;
            if !owners.contains(&event.pubkey) {
                return Err("unknown local profile".into());
            }
        }
        let listener = TcpListener::bind(("127.0.0.1", 0))?;
        let addr = listener.local_addr()?;
        // The path is a fresh per-process capability. Reject ambient browser access.
        let cap = format!("/{}", Keys::generate().public_key().to_hex());
        let endpoint = format!("ws://{addr}{cap}");
        let stop = Arc::new(AtomicBool::new(false));
        let shutdown = stop.clone();
        let handle = thread::Builder::new()
            .name("fieldnotes-local".into())
            .spawn(move || {
                while let Ok((stream, _)) = listener.accept() {
                    if shutdown.load(Ordering::Acquire) {
                        break;
                    }
                    let _ = serve(stream, &cap, &mut events, &path, &owners);
                }
            })?;
        Ok(Self {
            endpoint,
            addr,
            stop,
            handle: Some(handle),
        })
    }

    pub fn publish(&self, event: &Event) -> Result<()> {
        let mut ws = connect(&self.endpoint)?;
        write(&mut ws, json!(["EVENT", event]))?;
        let ack = read(&mut ws)?;
        if ack[0] != "OK" || ack[1] != event.id.to_hex() || ack[2] != true {
            return Err("relay rejected the event".into());
        }
        Ok(())
    }
}

impl Drop for Server {
    fn drop(&mut self) {
        self.stop.store(true, Ordering::Release);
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
    // No redirect-following or domain resolution.
    Ok(tungstenite::client(endpoint, stream)?.0)
}

/// Always use a new reader socket. It knows nothing about the writer's draft,
/// pending operations, profile secrets or relay's on-disk log.
pub fn receive(endpoint: &str) -> Result<Vec<Event>> {
    let mut ws = connect(endpoint)?;
    let sub = "fieldnotes-inbox";
    write(&mut ws, json!(["REQ",sub,{"kinds":[1]}]))?;
    let mut events = Vec::new();
    loop {
        let msg = read(&mut ws)?;
        if msg[1] != sub {
            return Err("subscription mismatch".into());
        }
        match msg[0].as_str() {
            Some("EOSE") => break,
            Some("EVENT") if events.len() < CAPACITY => {
                let event: Event = serde_json::from_value(msg[2].clone())?;
                event.verify()?;
                if event.kind != Kind::TextNote {
                    return Err("unexpected kind".into());
                }
                events.push(event);
            }
            _ => return Err("unexpected relay frame".into()),
        }
    }
    write(&mut ws, json!(["CLOSE", sub]))?;
    events.reverse();
    Ok(events)
}
