//! Signed kind 10000. Only the selected writer sees the decrypted author and word tags.
//! Preserve unrelated tags when changing a single membership.
use super::{replaceable::Latest, Result, PEOPLE};
use nostr::{nips::nip44, prelude::*};
use serde::{Deserialize, Serialize};

#[derive(Clone, Copy, Deserialize, PartialEq)]
#[serde(rename_all = "lowercase")]
pub(super) enum Visibility {
    Public,
    Private,
    Remove,
}

pub(super) enum Change {
    Author(PublicKey, Visibility),
    Word {
        value: String,
        private: bool,
        add: bool,
    },
}

fn word(tag: &Tag) -> Option<String> {
    match tag.as_slice() {
        [name, value, ..] if name == "word" && !value.is_empty() => Some(value.to_lowercase()),
        _ => None,
    }
}

fn words(tags: &[Tag]) -> Vec<String> {
    let mut seen = std::collections::HashSet::new();
    tags.iter()
        .filter_map(word)
        .filter(|w| seen.insert(w.clone()))
        .collect()
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(super) struct Mutes {
    actor: &'static str,
    pub id: EventId,
    created_at: Timestamp,
    #[serde(rename = "publicActors")]
    public: Vec<&'static str>,
    #[serde(rename = "privateActors")]
    private: Vec<&'static str>,
    public_words: Vec<String>,
    private_words: Vec<String>,
}

fn target(tag: &Tag) -> Result<Option<PublicKey>> {
    match tag.as_slice() {
        [name, value, ..] if name == "p" => Ok(Some(PublicKey::from_hex(value)?)),
        [name] if name == "p" => Err("missing mute target".into()),
        _ => Ok(None),
    }
}

pub(super) fn validate(event: &Event, owners: &[PublicKey]) -> Result<()> {
    if event.kind != Kind::MuteList
        || !owners.contains(&event.pubkey)
        || event.tags.len() > 512
        || serde_json::to_vec(event)?.len() > 112 * 1024
    {
        return Err("invalid mute list".into());
    }
    for t in event.tags.iter() {
        target(t)?;
    }
    Ok(())
}

fn private_tags(event: &Event, signer: &Keys) -> Result<Vec<Tag>> {
    if event.pubkey != signer.public_key() {
        return Err("wrong list owner".into());
    }
    if event.content.is_empty() {
        return Ok(Vec::new());
    }
    let raw = nip44::decrypt(signer.secret_key(), &event.pubkey, &event.content)?;
    let tags: Vec<Tag> = serde_json::from_str(&raw)?;
    if tags.len() > 512 {
        return Err("too many private tags".into());
    }
    for tag in &tags {
        target(tag)?;
    }
    Ok(tags)
}

impl Latest {
    pub fn mutes(
        &self,
        actor: Option<(usize, &Keys)>,
        owners: &[PublicKey],
    ) -> Result<Option<Mutes>> {
        let Some((index, signer)) = actor else {
            return Ok(None);
        };
        let Some(event) = self.get(owners[index]) else {
            return Ok(None);
        };
        let aliases = |tags: &[Tag]| -> Result<Vec<&'static str>> {
            let mut items = Vec::new();
            for tag in tags {
                if let Some(key) = target(tag)? {
                    if let Some(i) = owners.iter().position(|k| *k == key) {
                        if i != index && !items.contains(&PEOPLE[i].0) {
                            items.push(PEOPLE[i].0);
                        }
                    }
                }
            }
            Ok(items)
        };
        let public: Vec<_> = event.tags.iter().cloned().collect();
        let private = private_tags(event, signer)?;
        Ok(Some(Mutes {
            actor: PEOPLE[index].0,
            id: event.id,
            created_at: event.created_at,
            public: aliases(&public)?,
            private: aliases(&private)?,
            public_words: words(&public),
            private_words: words(&private),
        }))
    }

    pub fn edit_mutes(
        &self,
        signer: &Keys,
        change: Change,
        expected: Option<EventId>,
    ) -> Result<Event> {
        let owner = signer.public_key();
        let old = self.get(owner);
        if old.map(|e| e.id) != expected {
            return Err("stale mute revision".into());
        }
        let mut public: Vec<_> = old
            .map(|e| e.tags.iter().cloned().collect())
            .unwrap_or_default();
        let mut private = old
            .map(|e| private_tags(e, signer))
            .transpose()?
            .unwrap_or_default();
        match change {
            Change::Author(key, mode) => {
                if key == owner {
                    return Err("cannot mute yourself".into());
                }
                let matches = |tag: &Tag| matches!(target(tag), Ok(Some(k)) if k == key);
                if public.iter().any(matches) == (mode == Visibility::Public)
                    && private.iter().any(matches) == (mode == Visibility::Private)
                {
                    return old.cloned().ok_or_else(|| "empty mute list".into());
                }
                public.retain(|t| !matches(t));
                private.retain(|t| !matches(t));
                match mode {
                    Visibility::Public => public.push(Tag::public_key(key)),
                    Visibility::Private => private.push(Tag::public_key(key)),
                    Visibility::Remove => {}
                }
            }
            Change::Word {
                value,
                private: hidden,
                add,
            } => {
                let normalized = value.trim().to_lowercase();
                if normalized.is_empty() || normalized.contains(['\r', '\n']) {
                    return Err("expected a single nonempty word or phrase".into());
                }
                let list = if hidden { &mut private } else { &mut public };
                let matches = |tag: &Tag| word(tag).as_deref() == Some(normalized.as_str());
                if list.iter().any(matches) == add {
                    return old.cloned().ok_or_else(|| "missing mute list".into());
                }
                if add {
                    list.push(Tag::parse(["word", normalized.as_str()])?);
                } else {
                    list.retain(|tag| !matches(tag));
                }
            }
        }
        if private.len() > 512 {
            return Err("too many private tags".into());
        }
        let content = if private.is_empty() {
            String::new()
        } else {
            nip44::encrypt(
                signer.secret_key(),
                &owner,
                serde_json::to_vec(&private)?,
                nip44::Version::V2,
            )?
        };
        Ok(EventBuilder::new(Kind::MuteList, content)
            .tags(public)
            .custom_created_at(self.next_time(owner)?)
            .finalize(signer)?)
    }
}
