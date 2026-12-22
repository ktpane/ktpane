//! Kind 3 is a public list of keys. Aliases are only used at the local UI boundary.
use super::{replaceable::Latest, Result, PEOPLE};
use nostr::prelude::{Event, EventId, Keys, Kind, PublicKey, Tag, Timestamp};
use serde::Serialize;
use std::collections::HashSet;

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(super) struct Follows {
    actor: &'static str,
    pub id: EventId,
    created_at: Timestamp,
    ids: Vec<&'static str>,
}

fn target(tag: &Tag) -> Result<Option<PublicKey>> {
    let fields = tag.as_slice();
    if fields[0] != "p" {
        return Ok(None);
    }
    Ok(Some(PublicKey::from_hex(
        fields.get(1).ok_or("missing author")?,
    )?))
}

pub(super) fn validate(event: &Event, owners: &[PublicKey]) -> Result<()> {
    if event.kind != Kind::ContactList
        || !owners.contains(&event.pubkey)
        || event.tags.len() > 512
        || serde_json::to_vec(event)?.len() > 112 * 1024
    {
        return Err("invalid contact list".into());
    }
    for tag in event.tags.iter() {
        target(tag)?;
    }
    Ok(())
}

impl Latest {
    pub fn follows(&self, actor: Option<usize>, owners: &[PublicKey]) -> Option<Follows> {
        let index = actor?;
        let event = self.get(owners[index])?;
        let mut seen = HashSet::new();
        let ids = event
            .tags
            .iter()
            .filter_map(|tag| target(tag).ok().flatten())
            .filter(|key| seen.insert(*key))
            .filter_map(|key| owners.iter().position(|owner| *owner == key))
            .map(|i| PEOPLE[i].0)
            .collect();
        Some(Follows {
            actor: PEOPLE[index].0,
            id: event.id,
            created_at: event.created_at,
            ids,
        })
    }

    pub fn edit_follows(
        &self,
        signer: &Keys,
        author: PublicKey,
        following: bool,
        expected: Option<EventId>,
    ) -> Result<Event> {
        if author == signer.public_key() {
            return Err("cannot follow self".into());
        }
        self.edit_member(
            signer,
            Kind::ContactList,
            Tag::public_key(author),
            |tag| target(tag).ok().flatten() == Some(author),
            following,
            expected,
        )
    }
}
