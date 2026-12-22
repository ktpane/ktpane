//! Fieldnotes has two isolated roles. The publisher signs with disposable
//! local identities. The inbox reconstructs the UI from verified wire events.
mod bookmarks;
mod delivery;
mod follows;
mod live;
mod mutes;
mod profiles;
mod replaceable;
mod transport;
pub use live::Watch;
use std::collections::HashSet;
use std::sync::{Arc, Mutex};
pub use transport::Mode;

use nostr::prelude::{Event, EventBuilder, FinalizeEvent, Keys, Kind, PublicKey, Tag, ToBech32};
use serde::{Deserialize, Serialize};
use serde_json::json;
use std::error::Error;
use std::fs::{self, File};
use std::path::Path;
pub use transport::{publish_signed, receive};

pub type Result<T> = std::result::Result<T, Box<dyn Error + Send + Sync>>;

/// Stable alias table for the isolated workbench and its example producers.
pub const PEOPLE: [(&str, &str); 8] = [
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
    #[serde(default)]
    root: String,
    #[serde(default)]
    parent: String,
    #[serde(default = "all_relays")]
    targets: usize,
    body: String,
    operation: String,
    revision: u64,
    #[serde(default)]
    sensitive: bool,
    mentions: Vec<Mention>,
}

#[derive(Deserialize)]
#[serde(tag = "action", rename_all = "lowercase", deny_unknown_fields)]
enum Request {
    Read,
    Reply(Reply),
    Publish(Reply),
    Mute {
        actor: String,
        target: String,
        visibility: mutes::Visibility,
        previous: Option<nostr::prelude::EventId>,
    },
    MuteWord {
        actor: String,
        word: String,
        private: bool,
        add: bool,
        previous: Option<nostr::prelude::EventId>,
    },
    Follow {
        actor: String,
        target: String,
        following: bool,
        previous: Option<nostr::prelude::EventId>,
    },
    Bookmark {
        actor: String,
        id: nostr::prelude::EventId,
        saved: bool,
        previous: Option<nostr::prelude::EventId>,
    },
    Profile {
        actor: String,
        picture: String,
        about: String,
    },
    Retry {
        actor: String,
        id: String,
    },
    Switch {
        actor: String,
    },
    Network {
        source: usize,
        mode: Mode,
    },
    Sample {
        count: usize,
    },
}

#[derive(Serialize)]
struct Row {
    id: String,
    root: String,
    ordinal: usize,
    timestamp: u64,
    author: &'static str,
    parent: Option<String>,
    participants: Vec<&'static str>,
    // Word filters compare the signed content, never a translated display name.
    raw: Option<String>,
    sensitive: bool,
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
        if dir.join("events.json").try_exists()?
            || transport::LISTS
                .iter()
                .any(|(_, name)| dir.join(name).try_exists().unwrap_or(true))
        {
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
        root: relative(event, "root").unwrap_or_else(|| event.id.to_hex()),
        ordinal: 0,
        timestamp: event.created_at.as_secs(),
        participants: owners.iter().enumerate().filter_map(|(i,key)| {
            event.tags.iter().any(|t| matches!(t.as_slice(),[name,value,..] if name=="p" && value==&key.to_hex()))
                .then_some(PEOPLE[i].0)
        }).collect(),
        author,
        sensitive: event.tags.iter().any(|tag| match tag.as_slice() {
            [name, ..] if name == "content-warning" => true,
            [name, value, ..] if name == "t" => value.eq_ignore_ascii_case("nsfw"),
            _ => false,
        }),
        raw: (!mentions.is_empty()).then(|| event.content.clone()),
        body: String::from_utf16(&units)?,
        mentions,
        parent: relative(event, "reply").or_else(|| relative(event, "root")),
    })
}

fn all_relays() -> usize {
    4
}

pub struct Workbench {
    _lock: File,
    servers: Vec<transport::Server>,
    index: Arc<Mutex<live::Index>>,
    queue: delivery::Queue,
    actor: Option<String>,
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
        Self::seed(&server, &identities)?;
        let existing = receive(&server.endpoint)?;
        let mut servers = vec![server];
        for n in 1..all_relays() {
            let folder = dir.join(format!("relay-{n}"));
            let first = !folder.join("events.json").try_exists()?;
            let next = transport::Server::open(&folder, owners.clone())?;
            if first {
                // Relay A retains alpha.2's inbox. Share the original discussion
                // on first creation, then each relay evolves independently.
                for e in existing.iter().take(3) {
                    next.publish(e)?;
                }
            }
            servers.push(next);
        }
        let app = Self {
            _lock: lock,
            queue: delivery::Queue::open(dir, &owners, servers.len())?,
            index: Arc::new(Mutex::new(live::Index::open(dir, &existing)?)),
            servers,
            owners,
            identities,
            actor: None,
        };
        atomic_write(&dir.join("reader.json"), &app.servers[0].endpoint)?;
        let readers: Vec<_> = app.servers.iter().map(|s| &s.endpoint).collect();
        atomic_write(&dir.join("readers.json"), &readers)?;
        Ok(app)
    }

    fn seed(server: &transport::Server, identities: &[Keys]) -> Result<()> {
        let mut log = receive(&server.endpoint)?;
        if log.is_empty() {
            let root = EventBuilder::new(
                Kind::TextNote,
                "今晚在湖边等最后一抹蓝色。拍暮色时，你们会等到灯亮吗？",
            )
            .finalize(&identities[7])?;
            server.publish(&root)?;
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
                .finalize(&identities[actor])?;
            server.publish(&event)?;
        }
        Ok(())
    }

    pub fn watch(&self, send: impl Fn(String) -> bool + Send + Sync + 'static) -> Result<Watch> {
        Watch::open(
            &self.servers,
            self.index.clone(),
            self.owners.clone(),
            self.active_author()
                .map(|i| (i, self.identities[i].clone())),
            send,
        )
    }

    fn active_author(&self) -> Option<usize> {
        self.actor.as_deref().and_then(|actor| user(actor).ok())
    }

    fn can_sign(&self, actor: &str) -> Result<usize> {
        if !matches!(actor, "weekend" | "yu")
            || self.actor.as_deref().is_some_and(|active| active != actor)
        {
            return Err("inactive or non-signing identity".into());
        }
        user(actor)
    }

    fn prepare(&self, r: &Reply, events: &[Event], root_post: bool) -> Result<Event> {
        if !(1..=self.servers.len()).contains(&r.targets)
            || r.operation.len() != 32
            || !r.operation.bytes().all(|b| b.is_ascii_hexdigit())
        {
            return Err("invalid submission".into());
        }
        let signer = &self.identities[self.can_sign(&r.actor)?];
        let (body, tags) = encode(r, &self.owners)?;
        let mut builder = EventBuilder::new(Kind::TextNote, body);
        if root_post {
            if !r.root.is_empty() || !r.parent.is_empty() {
                return Err("root post cannot have parent".into());
            }
            builder = builder.tags(tags);
        } else {
            let root = events
                .iter()
                .find(|e| e.id.to_hex() == r.root && relative(e, "root").is_none())
                .ok_or("invalid root")?;
            let parent = events
                .iter()
                .find(|e| e.id.to_hex() == r.parent)
                .ok_or("missing parent")?;
            if parent.id != root.id && relative(parent, "root").as_deref() != Some(&r.root) {
                return Err("wrong thread".into());
            }

            builder = builder.tag(event_ref(root, "root")?);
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
            builder = builder.tags(tags.into_iter().filter(|tag| tag.as_slice()[0] != "p"));
        }
        if r.sensitive {
            builder = builder.tag(Tag::parse(["content-warning", "NSFW"])?);
        }
        builder = builder.tag(Tag::parse([
            "fieldnotes-op",
            &r.operation,
            &r.revision.to_string(),
        ])?);
        // Receipt lost after the relay persisted the event. Resume by the same
        // operation key, checking the whole signed payload before accepting.
        if let Some(prior) = self.queue.stored().chain(events.iter()).find(|e| {
            e.pubkey == signer.public_key()
                && e.tags.iter().any(
                    |t| matches!(t.as_slice(),[k,v,..] if k=="fieldnotes-op" && v==&r.operation),
                )
        }) {
            if prior.content != builder.content || prior.tags != builder.tags {
                return Err("operation conflict".into());
            }
            return Ok(prior.clone());
        }
        Ok(builder.finalize(signer)?)
    }

    fn read_all(&self) -> replaceable::Snapshot {
        let mut ids = HashSet::new();
        let events = self
            .servers
            .iter()
            .filter_map(|server| transport::history(&server.endpoint, true).ok())
            .flatten()
            .filter(|event| ids.insert(event.id))
            .collect();
        replaceable::split(events)
    }

    fn sample(&self, count: usize) -> Result<String> {
        // Explicit user-triggered local producer. Return no rows or content
        // over IPC so the new posts can only appear via a real subscription.
        if ![1, 12, 100].contains(&count) {
            return Err("invalid batch size".into());
        }
        let notes = [
            "傍晚的河畔，水面正好映出第一盏路灯。🌆",
            "把相机收进包里，留几分钟听听风。",
            "今天试了新镜头，拍下了桥上的骑车人。🚲",
            "如果你也在附近，试试从旧码头向西走。",
        ];
        let nonce = Keys::generate().public_key().to_hex();
        let mut sent = 0;
        for i in 0..count {
            let actor = i % if count == 12 { 2 } else { 4 };
            let event = EventBuilder::new(Kind::TextNote, notes[actor])
                .tag(Tag::parse(["fieldnotes-sample", &nonce, &i.to_string()])?)
                .finalize(&self.identities[actor])?;
            let mut accepted = false;
            for server in self.servers.iter().take(2) {
                if server.publish(&event).is_ok() {
                    accepted = true;
                }
            }
            if accepted {
                sent += 1;
            }
        }
        Ok(json!({"sent":sent}).to_string())
    }

    fn update_mutes(
        &self,
        actor: &str,
        change: mutes::Change,
        previous: Option<nostr::prelude::EventId>,
    ) -> Result<nostr::prelude::EventId> {
        if self.actor.as_deref() != Some(actor) {
            return Err("mute writer not selected".into());
        }
        let signer = &self.identities[self.can_sign(actor)?];
        let event = self.read_all().mutes.edit_mutes(signer, change, previous)?;
        mutes::validate(&event, &self.owners)?;
        for server in &self.servers {
            let _ = server.publish(&event);
        }
        Ok(event.id)
    }

    pub fn dispatch(&mut self, payload: &str) -> Result<String> {
        if payload.len() > 128 * 1024 {
            return Err("large request".into());
        }
        let request: Request = serde_json::from_str(payload)?;
        let mut received = None;
        let mut revision = None;
        let mut delivery = None;
        let mut published = None;
        let mut profile_id = None;
        let mut follow_id = None;
        let mut bookmark_id = None;
        let mut mute_id = None;
        let root_post = matches!(request, Request::Publish(_));
        match request {
            Request::Sample { count } => return self.sample(count),
            Request::Switch { actor } => {
                if !matches!(actor.as_str(), "weekend" | "yu" | "guest" | "readonly") {
                    return Err("bad account".into());
                }
                self.actor = Some(actor);
            }
            Request::Network { source, mode } => {
                self.servers
                    .get(source)
                    .ok_or("unknown relay")?
                    .set_mode(mode)?;
            }
            Request::Retry { actor, id } => {
                let owner = self.owners[self.can_sign(&actor)?];
                delivery = Some(self.queue.retry(&id, owner, &self.servers)?);
            }
            Request::Mute {
                actor,
                target,
                visibility,
                previous,
            } => {
                mute_id = Some(self.update_mutes(
                    &actor,
                    mutes::Change::Author(self.owners[user(&target)?], visibility),
                    previous,
                )?);
            }
            Request::MuteWord {
                actor,
                word,
                private,
                add,
                previous,
            } => {
                mute_id = Some(self.update_mutes(
                    &actor,
                    mutes::Change::Word {
                        value: word,
                        private,
                        add,
                    },
                    previous,
                )?);
            }
            Request::Follow {
                actor,
                target,
                following,
                previous,
            } => {
                if self.actor.as_deref() != Some(&actor) {
                    return Err("follow writer not selected".into());
                }
                let signer = &self.identities[self.can_sign(&actor)?];
                let event = self.read_all().follows.edit_follows(
                    signer,
                    self.owners[user(&target)?],
                    following,
                    previous,
                )?;
                follows::validate(&event, &self.owners)?;
                for server in &self.servers {
                    let _ = server.publish(&event);
                }
                follow_id = Some(event.id);
            }
            Request::Bookmark {
                actor,
                id,
                saved,
                previous,
            } => {
                if self.actor.as_deref() != Some(&actor) {
                    return Err("bookmark writer not selected".into());
                }
                let signer = &self.identities[self.can_sign(&actor)?];
                let snapshot = self.read_all();
                let note = snapshot
                    .notes
                    .iter()
                    .find(|note| note.id == id)
                    .ok_or("unknown bookmark target")?;
                let event = snapshot
                    .bookmarks
                    .edit_bookmarks(signer, note, saved, previous)?;
                bookmarks::validate(&event, &self.owners)?;
                for server in &self.servers {
                    let _ = server.publish(&event);
                }
                bookmark_id = Some(event.id);
            }
            Request::Profile {
                actor,
                picture,
                about,
            } => {
                // The legacy note protocol may sign before its first switch.
                // Profile changes must always name an explicitly active writer.
                if self.actor.as_deref() != Some(&actor) {
                    return Err("profile writer not selected".into());
                }
                let signer = &self.identities[self.can_sign(&actor)?];
                let event = self.read_all().profiles.sign(signer, picture, about)?;
                for server in &self.servers {
                    // A receipt may be lost after persistence. Confirm against
                    // the winning signed event on the independent reader below.
                    let _ = server.publish(&event);
                }
                profile_id = Some(event.id);
            }
            Request::Reply(r) | Request::Publish(r) => {
                let event = self.prepare(&r, &self.read_all().notes, root_post)?;
                revision = Some(r.revision);
                delivery = Some(self.queue.submit(event.clone(), r.targets, &self.servers)?);
                published = Some((event.id, r));
            }
            Request::Read => {}
        }
        let replaceable::Snapshot {
            notes: events,
            profiles: metadata,
            bookmarks: lists,
            follows,
            mutes,
        } = self.read_all();
        let mutes = mutes.mutes(
            self.active_author().map(|i| (i, &self.identities[i])),
            &self.owners,
        )?;
        if let Some(id) = mute_id {
            if !mutes.as_ref().is_some_and(|m| m.id == id) {
                return Err("mute not received".into());
            }
            received = Some(id.to_hex());
        }
        let follows = follows.follows(self.active_author(), &self.owners);
        if let Some(id) = follow_id {
            if !follows.as_ref().is_some_and(|f| f.id == id) {
                return Err("follow change not received".into());
            }
            received = Some(id.to_hex());
        }
        let bookmarks = lists.bookmarks(self.active_author(), &self.owners);
        if let Some(id) = bookmark_id {
            if !bookmarks.as_ref().is_some_and(|b| b.id == id) {
                return Err("bookmark not received".into());
            }
            received = Some(id.to_hex());
        }
        let profiles = metadata.rows(&self.owners)?;
        if let Some(id) = profile_id {
            if !profiles.iter().any(|profile| profile.id == id) {
                return Err("profile not received".into());
            }
            received = Some(id.to_hex());
        }
        if let Some((id, r)) = published {
            if let Some(stored) = events.iter().find(|e| e.id == id) {
                let row = project(stored, &self.owners)?;
                if row.author != r.actor
                    || row.parent.as_deref().unwrap_or("") != r.parent
                    || relative(stored, "root").as_deref().unwrap_or("") != r.root
                    || row.body != r.body
                    || row.sensitive != r.sensitive
                    || row.mentions != r.mentions
                {
                    return Err("inbox mismatch".into());
                }
                if delivery
                    .as_ref()
                    .is_some_and(|item| item["confirmed"] == true)
                {
                    received = Some(id.to_hex());
                }
            }
        }
        let rows = self
            .index
            .lock()
            .map_err(|_| "invalid index")?
            .rows(&events, &self.owners)?;
        let modes: Vec<_> = self.servers.iter().map(|server| server.mode()).collect();
        let active = self
            .actor
            .as_deref()
            .and_then(|actor| user(actor).ok())
            .map(|idx| self.owners[idx]);
        Ok(
            json!({"rows":rows,"profiles":profiles,"follows":follows,"bookmarks":bookmarks,"mutes":mutes,"received":received,"revision":revision,
           "modes":modes,"delivery":delivery,"pending":self.queue.pending(active)})
            .to_string(),
        )
    }
}
