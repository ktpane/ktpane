//! One winning event per (kind, author), outside the append-only timeline.
use super::{atomic_write, bookmarks, follows, mutes, profiles, Result};
use nostr::prelude::{
    Event, EventBuilder, EventId, FinalizeEvent, Keys, Kind, PublicKey, Tag, Timestamp,
};
use std::collections::HashMap;
use std::path::Path;

fn validate(event: &Event, owners: &[PublicKey]) -> Result<()> {
    match event.kind {
        Kind::Metadata => {
            profiles::project(event, owners)?;
        }
        Kind::ContactList => follows::validate(event, owners)?,
        Kind::MuteList => mutes::validate(event, owners)?,
        Kind::Bookmarks => {
            bookmarks::validate(event, owners)?;
        }
        _ => return Err("unsupported replacement".into()),
    }
    Ok(())
}

fn newer(event: &Event, previous: &Event) -> bool {
    event.created_at > previous.created_at
        || (event.created_at == previous.created_at && event.id < previous.id)
}

#[derive(Default)]
pub(super) struct Latest(Vec<Event>);

impl Latest {
    pub fn open(path: &Path, owners: &[PublicKey], kind: Kind) -> Result<Self> {
        if !path.try_exists()? {
            return Ok(Self::default());
        }
        let stored: Vec<Event> = serde_json::from_reader(std::fs::File::open(path)?)?;
        if stored.len() > owners.len() {
            return Err("replacement overflow".into());
        }
        let mut profiles = Self::default();
        for event in stored {
            event.verify()?;
            if event.kind != kind {
                return Err("unexpected stored kind".into());
            }
            validate(&event, owners)?;
            if profiles.get(event.pubkey).is_some() {
                return Err("duplicate replacement".into());
            }
            profiles.0.push(event);
        }
        Ok(profiles)
    }

    pub fn next_time(&self, key: PublicKey) -> Result<Timestamp> {
        let now = Timestamp::now();
        let Some(old) = self.get(key) else {
            return Ok(now);
        };
        let next = old
            .created_at
            .as_secs()
            .checked_add(1)
            .ok_or("replacement clock overflow")?;
        Ok(now.max(Timestamp::from_secs(next)))
    }

    // Keep unrelated tags, relay hints and opaque content, including during a retry.
    pub fn edit_member(
        &self,
        signer: &Keys,
        kind: Kind,
        add: Tag,
        contains: impl Fn(&Tag) -> bool,
        enabled: bool,
        expected: Option<EventId>,
    ) -> Result<Event> {
        let old = self.get(signer.public_key());
        let mut tags: Vec<Tag> = old
            .map(|e| e.tags.iter().cloned().collect())
            .unwrap_or_default();
        if tags.iter().any(&contains) == enabled {
            return old.cloned().ok_or_else(|| "empty list".into());
        }
        if old.map(|e| e.id) != expected {
            return Err("stale list revision".into());
        }
        if enabled {
            tags.push(add)
        } else {
            tags.retain(|t| !contains(t))
        }
        let content = old.map(|e| e.content.clone()).unwrap_or_default();
        Ok(EventBuilder::new(kind, content)
            .tags(tags)
            .custom_created_at(self.next_time(signer.public_key())?)
            .finalize(signer)?)
    }

    pub fn events(&self) -> impl Iterator<Item = &Event> {
        self.0.iter()
    }

    pub fn get(&self, key: PublicKey) -> Option<&Event> {
        self.0.iter().find(|e| e.pubkey == key)
    }

    pub fn store(
        &mut self,
        path: &Path,
        event: Event,
        owners: &[PublicKey],
    ) -> Result<&'static str> {
        validate(&event, owners)?;
        if let Some(previous) = self.get(event.pubkey) {
            if event.id == previous.id {
                return Ok("duplicate: already stored");
            }
            if !newer(&event, previous) {
                return Err("invalid: superseded event".into());
            }
        }
        // Install the new snapshot only after the atomic replacement succeeded.
        let mut next = self.0.clone();
        next.retain(|e| e.pubkey != event.pubkey);
        next.push(event);
        atomic_write(path, &next)?;
        self.0 = next;
        Ok("")
    }

    pub fn changes(&self, seen: &mut HashMap<PublicKey, EventId>, batch: &mut Vec<Event>) {
        for event in &self.0 {
            if seen.insert(event.pubkey, event.id) != Some(event.id) {
                batch.push(event.clone());
            }
        }
    }
}

#[derive(Default)]
pub(super) struct Snapshot {
    pub notes: Vec<Event>,
    pub profiles: Latest,
    pub bookmarks: Latest,
    pub mutes: Latest,
    pub follows: Latest,
}

pub(super) fn split(events: Vec<Event>) -> Snapshot {
    let mut snapshot = Snapshot::default();
    for event in events {
        let list = match event.kind {
            Kind::TextNote => {
                snapshot.notes.push(event);
                continue;
            }
            Kind::Metadata => &mut snapshot.profiles,
            Kind::Bookmarks => &mut snapshot.bookmarks,
            Kind::ContactList => &mut snapshot.follows,
            Kind::MuteList => &mut snapshot.mutes,
            _ => continue,
        };
        if let Some(previous) = list.0.iter_mut().find(|e| e.pubkey == event.pubkey) {
            if newer(&event, previous) {
                *previous = event;
            }
        } else {
            list.0.push(event);
        }
    }
    snapshot
}
