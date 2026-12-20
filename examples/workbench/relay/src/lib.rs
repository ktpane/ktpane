//! Fieldnotes has two isolated roles. The publisher signs with disposable
//! local identities. The inbox reconstructs the UI from verified wire events.
mod transport;

use nostr::prelude::{Event, EventBuilder, FinalizeEvent, Keys, Kind, PublicKey, Tag, ToBech32};
use serde::{Deserialize, Serialize};
use serde_json::json;
use std::error::Error;
use std::fs::{self, File};
use std::path::Path;
pub use transport::receive;

pub type Result<T> = std::result::Result<T, Box<dyn Error + Send + Sync>>;

const PEOPLE: [(&str, &str); 8] = [
    ("lin", "林澈"),
    ("xiaoman", "小满"),
    ("nan", "阿南"),
    ("summer", "夏予"),
    ("mika", "小满"),
    ("yefeng", "野风"),
    ("weekend", "周末"),
    ("yu", "迟雨"),
];

fn atomic_write<T: Serialize>(path: &Path, value: &T) -> Result<()> {
    let mut tmp = tempfile::NamedTempFile::new_in(path.parent().ok_or("missing directory")?)?;
    serde_json::to_writer(&mut tmp, value)?;
    tmp.as_file().sync_all()?;
    tmp.persist(path)?;
    Ok(())
}

#[derive(Deserialize, Serialize, PartialEq, Debug)]
#[serde(deny_unknown_fields)]
struct Mention {
    id: String,
    start: usize,
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Reply {
    actor: String,
    root: String,
    parent: String,
    body: String,
    operation: String,
    revision: u64,
    mentions: Vec<Mention>,
}

#[derive(Deserialize)]
#[serde(tag = "action", rename_all = "lowercase", deny_unknown_fields)]
enum Request {
    Read,
    Reply(Reply),
}

#[derive(Serialize)]
struct Row {
    id: String,
    author: &'static str,
    parent: Option<String>,
    body: String,
    mentions: Vec<Mention>,
}

fn user(handle: &str) -> Result<usize> {
    PEOPLE
        .iter()
        .position(|p| p.0 == handle)
        .ok_or_else(|| "unknown local identity".into())
}

fn relative(event: &Event, marker: &str) -> Option<String> {
    event
        .tags
        .iter()
        .map(|tag| tag.as_slice())
        .find(|t| t.len() >= 4 && t[0] == "e" && t[3] == marker)
        .map(|t| t[1].clone())
}

fn test_identity(dir: &Path) -> Result<Vec<Keys>> {
    // These throwaway aliases are confined to this workbench profile. They
    // never use a personal signer, and are never sent across Tauri IPC.
    let path = dir.join("local-only.json");
    if !path.try_exists()? {
        if dir.join("events.json").try_exists()? {
            return Err("missing profile".into());
        }
        let generated: Vec<String> = PEOPLE
            .iter()
            .map(|_| Keys::generate().secret_key().to_secret_hex())
            .collect();
        atomic_write(&path, &generated)?;
    }
    let stored: Vec<String> = serde_json::from_reader(File::open(path)?)?;
    if stored.len() != PEOPLE.len() {
        return Err("incomplete profile".into());
    }
    stored.into_iter().map(|s| Ok(Keys::parse(&s)?)).collect()
}

fn event_ref(event: &Event, role: &str) -> Result<Tag> {
    Ok(Tag::parse([
        "e",
        &event.id.to_hex(),
        "",
        role,
        &event.pubkey.to_hex(),
    ])?)
}

fn mention_uri(key: PublicKey) -> Result<String> {
    Ok(format!("nostr:{}", key.to_bech32()?))
}

// TextFieldState offsets are UTF-16 code units. Reject surrogate splits and
// stale or overlapping ranges. Only explicit editor entities become p tags.
fn encode(reply: &Reply, owners: &[PublicKey]) -> Result<(String, Vec<Tag>)> {
    if reply.body.trim().is_empty() || reply.body.len() > 16_384 || reply.mentions.len() > 64 {
        return Err("invalid text or entity count".into());
    }
    let mut units = reply.body.encode_utf16().collect::<Vec<_>>();
    let mut next = units.len();
    let mut tags = vec![];
    for m in reply.mentions.iter().rev() {
        let index = user(&m.id)?;
        let target = owners[index];
        let label = format!("@{}", PEOPLE[index].1)
            .encode_utf16()
            .collect::<Vec<_>>();
        let end = m
            .start
            .checked_add(label.len())
            .ok_or("bad mention offset")?;
        if end > next || units[m.start..end] != label {
            return Err("stale mention".into());
        }
        units.splice(m.start..end, mention_uri(target)?.encode_utf16());
        // UTF-16 start in the display document lets us preserve literal text
        // that happens to look like another Nostr URI.
        tags.push(Tag::parse([
            "fieldnotes-ref",
            &m.start.to_string(),
            &target.to_hex(),
        ])?);
        tags.push(Tag::parse(["p", &target.to_hex()])?);
        next = m.start;
    }
    tags.reverse();
    Ok((String::from_utf16(&units)?, tags))
}

fn project(event: &Event, owners: &[PublicKey]) -> Result<Row> {
    let index = |key: PublicKey| {
        owners
            .iter()
            .position(|k| *k == key)
            .ok_or("unknown author")
    };
    let author = PEOPLE[index(event.pubkey)?].0;
    let mut units = event.content.encode_utf16().collect::<Vec<_>>();
    let mut mentions = vec![];
    for t in event
        .tags
        .iter()
        .map(|tag| tag.as_slice())
        .filter(|t| t[0] == "fieldnotes-ref")
    {
        if t.len() != 3 {
            return Err("bad reference".into());
        }
        let key = PublicKey::parse(&t[2])?;
        let (id, name) = PEOPLE[index(key)?];
        let start: usize = t[1].parse()?;
        let token = mention_uri(key)?.encode_utf16().collect::<Vec<_>>();
        let end = start.checked_add(token.len()).ok_or("bad mention offset")?;
        if units.get(start..end) != Some(token.as_slice())
            || !event
                .tags
                .iter()
                .any(|tag| matches!(tag.as_slice(),[p,pk,..] if p=="p" && pk==&t[2]))
        {
            return Err("missing or incorrect mention".into());
        }
        units.splice(start..end, format!("@{name}").encode_utf16());
        mentions.push(Mention {
            id: id.to_owned(),
            start,
        });
    }
    Ok(Row {
        id: event.id.to_hex(),
        author,
        body: String::from_utf16(&units)?,
        mentions,
        parent: relative(event, "reply").or_else(|| relative(event, "root")),
    })
}

pub struct Workbench {
    _lock: File,
    server: transport::Server,
    owners: Vec<PublicKey>,
    identities: Vec<Keys>,
}

impl Workbench {
    pub fn open(dir: &Path) -> Result<Self> {
        fs::create_dir_all(dir)?;
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            fs::set_permissions(dir, fs::Permissions::from_mode(0o700))?;
        }
        let lock = File::options()
            .read(true)
            .write(true)
            .create(true)
            .truncate(false)
            .open(dir.join("owner.lock"))?;
        lock.try_lock()?;
        let identities = test_identity(dir)?;
        let owners: Vec<PublicKey> = identities.iter().map(|k| k.public_key()).collect();
        let server = transport::Server::open(dir, owners.clone())?;
        let app = Self {
            _lock: lock,
            server,
            owners,
            identities,
        };
        app.seed()?;
        atomic_write(&dir.join("reader.json"), &app.server.endpoint)?;
        Ok(app)
    }

    fn seed(&self) -> Result<()> {
        let mut log = receive(&self.server.endpoint)?;
        if log.is_empty() {
            let root = EventBuilder::new(
                Kind::TextNote,
                "今晚在湖边等最后一抹蓝色。拍暮色时，你们会等到灯亮吗？",
            )
            .finalize(&self.identities[7])?;
            self.server.publish(&root)?;
            log.push(root);
        }
        let parents = [
            (1, "我会早一点到。夕阳刚落下，水面还有金色。"),
            (4, "我更喜欢岸边的灯刚亮起来的那几分钟。🌙"),
        ];
        for (actor, body) in parents.into_iter().skip(log.len() - 1) {
            let event = EventBuilder::new(Kind::TextNote, body)
                .tag(event_ref(&log[0], "root")?)
                .tag(Tag::public_key(log[0].pubkey))
                .finalize(&self.identities[actor])?;
            self.server.publish(&event)?;
        }
        Ok(())
    }

    fn submit(&self, r: &Reply, events: &[Event]) -> Result<String> {
        if !matches!(r.actor.as_str(), "weekend" | "yu")
            || r.operation.len() != 32
            || !r.operation.bytes().all(|b| b.is_ascii_hexdigit())
        {
            return Err("invalid submission".into());
        }
        let signer = &self.identities[user(&r.actor)?];
        let root = events
            .first()
            .filter(|e| e.id.to_hex() == r.root)
            .ok_or("invalid root")?;
        let parent = events
            .iter()
            .find(|e| e.id.to_hex() == r.parent)
            .ok_or("missing parent")?;
        if parent.id != root.id && relative(parent, "root").as_deref() != Some(&r.root) {
            return Err("wrong thread".into());
        }
        let (body, tags) = encode(r, &self.owners)?;
        let mut builder = EventBuilder::new(Kind::TextNote, body).tag(event_ref(root, "root")?);
        if parent.id != root.id {
            builder = builder.tag(event_ref(parent, "reply")?);
        }
        // Preserve the parent audience at arbitrary depth. A participant may
        // be both explicitly mentioned and already part of this discussion.
        let mut audience = vec![];
        let participants = [root.pubkey, parent.pubkey].map(Tag::public_key);
        for tag in participants
            .into_iter()
            .chain(parent.tags.iter().cloned())
            .chain(tags.iter().cloned())
        {
            if let [p, key, ..] = tag.as_slice() {
                if p == "p" && !audience.contains(key) {
                    audience.push(key.clone());
                    builder = builder.tag(tag);
                }
            }
        }
        builder = builder
            .tags(tags.into_iter().filter(|tag| tag.as_slice()[0] != "p"))
            .tag(Tag::parse([
                "fieldnotes-op",
                &r.operation,
                &r.revision.to_string(),
            ])?);
        // Receipt lost after the relay persisted the event. Resume by the same
        // operation key, checking the whole signed payload before accepting.
        if let Some(prior) = events.iter().find(|e| {
            e.pubkey == signer.public_key()
                && e.tags.iter().any(
                    |t| matches!(t.as_slice(),[k,v,..] if k=="fieldnotes-op" && v==&r.operation),
                )
        }) {
            if prior.content != builder.content || prior.tags != builder.tags {
                return Err("operation conflict".into());
            }
            return Ok(prior.id.to_hex());
        }
        let event = builder.finalize(signer)?;
        self.server.publish(&event)?;
        Ok(event.id.to_hex())
    }

    pub fn dispatch(&mut self, payload: &str) -> Result<String> {
        if payload.len() > 128 * 1024 {
            return Err("large request".into());
        }
        let request: Request = serde_json::from_str(payload)?;
        let mut events = receive(&self.server.endpoint)?;
        let mut received = None;
        let mut revision = None;
        if let Request::Reply(r) = request {
            let id = self.submit(&r, &events)?;
            events = receive(&self.server.endpoint)?;
            let stored = events
                .iter()
                .find(|e| e.id.to_hex() == id)
                .ok_or("missing receipt")?;
            let row = project(stored, &self.owners)?;
            if row.author != r.actor
                || row.parent.as_deref() != Some(r.parent.as_str())
                || relative(stored, "root").as_deref() != Some(r.root.as_str())
                || row.body != r.body
                || row.mentions != r.mentions
            {
                return Err("inbox mismatch".into());
            }
            received = Some(id);
            revision = Some(r.revision);
        }
        let rows = events
            .iter()
            .map(|e| project(e, &self.owners))
            .collect::<Result<Vec<Row>>>()?;
        Ok(json!({"rows":rows,"received":received,"revision":revision}).to_string())
    }
}
