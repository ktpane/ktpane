//! Kind 10003. Membership is keyed by signed event IDs, never a list index.
use super::{replaceable::Latest, Result, PEOPLE};
use nostr::prelude::{Event, EventId, Keys, Kind, PublicKey, Tag, Timestamp};
use serde::Serialize;
use std::collections::HashSet;

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(super) struct Bookmarks {
    actor: &'static str,
    pub id: EventId,
    created_at: Timestamp,
    ids: Vec<EventId>,
}

pub(super) fn validate(event: &Event, owners: &[PublicKey]) -> Result<()> {
    if event.kind != Kind::Bookmarks
        || !owners.contains(&event.pubkey)
        || event.tags.len() > 512
        || serde_json::to_vec(event)?.len() > 112 * 1024
    {
        return Err("invalid bookmark list".into());
    }
    for tag in event.tags.iter() {
        if tag.as_slice()[0] == "e" {
            EventId::parse(tag.as_slice().get(1).ok_or("missing event id")?)?;
        }
    }
    Ok(())
}

fn target(tag: &Tag) -> Option<&str> {
    match tag.as_slice() {
        [name, id, ..] if name == "e" => Some(id),
        _ => None,
    }
}

impl Latest {
    pub fn bookmarks(&self, actor: Option<usize>, owners: &[PublicKey]) -> Option<Bookmarks> {
        let index = actor?;
        let event = self.get(owners[index])?;
        let mut ids: Vec<_> = event
            .tags
            .iter()
            .filter_map(target)
            .filter_map(|id| EventId::parse(id).ok())
            .collect();
        ids.reverse();
        let mut seen = HashSet::new();
        ids.retain(|id| seen.insert(*id));
        Some(Bookmarks {
            actor: PEOPLE[index].0,
            id: event.id,
            created_at: event.created_at,
            ids,
        })
    }

    pub fn edit_bookmarks(
        &self,
        signer: &Keys,
        note: &Event,
        saved: bool,
        expected: Option<EventId>,
    ) -> Result<Event> {
        let id = note.id.to_hex();
        self.edit_member(
            signer,
            Kind::Bookmarks,
            Tag::parse(["e", &id, "", &note.pubkey.to_hex()])?,
            |tag| target(tag) == Some(id.as_str()),
            saved,
            expected,
        )
    }
}
