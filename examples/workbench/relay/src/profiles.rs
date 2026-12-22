//! NIP-01 replaceable kind 0 events. Each local relay keeps at most one
//! signed record per known pubkey, outside the append-only note log.
use super::replaceable::Latest;
use super::{Result, PEOPLE};
use nostr::prelude::{
    Event, EventBuilder, EventId, FinalizeEvent, Keys, Kind, PublicKey, Timestamp, Url,
};
use serde::{Deserialize, Serialize};

const MAX_CONTENT: usize = 8192;

#[derive(Serialize, Deserialize)]
struct Metadata {
    #[serde(default)]
    picture: String,
    #[serde(default)]
    about: String,
}

impl Metadata {
    fn validate(&self) -> Result<()> {
        if self.picture.len() > 2048 || self.about.len() > 4096 {
            return Err("profile too large".into());
        }
        // Rust never fetches the picture. The image origin allowlist and
        // application CSP still apply when the user elects to display it.
        if !self.picture.is_empty() {
            let url = Url::parse(&self.picture)?;
            let (scheme, rest) = self.picture.split_once("://").ok_or("invalid picture")?;
            let authority = rest.split(['/', '?', '#']).next().unwrap_or_default();
            if !scheme.eq_ignore_ascii_case("https")
                || authority.is_empty()
                || authority.contains('@')
                || !url.username().is_empty()
                || url.password().is_some()
                || url.host_str().is_none_or(|host| host.contains('*'))
                || self
                    .picture
                    .chars()
                    .any(|ch| ch == '\\' || ch.is_whitespace() || ch.is_control())
            {
                return Err("invalid picture".into());
            }
        }
        Ok(())
    }
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(super) struct Profile {
    actor: &'static str,
    pubkey: PublicKey,
    pub id: EventId,
    created_at: Timestamp,
    #[serde(flatten)]
    metadata: Metadata,
}

// Call only after Event::verify at the socket or storage boundary. Never
// accept the actor from a name or any other field in the metadata JSON.
pub(super) fn project(event: &Event, owners: &[PublicKey]) -> Result<Profile> {
    if event.kind != Kind::Metadata
        || event.content.len() > MAX_CONTENT
        || !event.content.trim_start().starts_with('{')
    {
        return Err("invalid profile event".into());
    }
    let author = owners
        .iter()
        .position(|key| *key == event.pubkey)
        .ok_or("unknown author")?;
    let metadata: Metadata = serde_json::from_str(&event.content)?;
    metadata.validate()?;
    Ok(Profile {
        actor: PEOPLE[author].0,
        pubkey: event.pubkey,
        id: event.id,
        created_at: event.created_at,
        metadata,
    })
}

impl Latest {
    pub fn sign(&self, signer: &Keys, picture: String, about: String) -> Result<Event> {
        let metadata = Metadata { picture, about };
        metadata.validate()?;
        let content = serde_json::to_string(&metadata)?;
        if content.len() > MAX_CONTENT {
            return Err("profile too large".into());
        }
        if let Some(previous) = self.get(signer.public_key()) {
            if previous.content == content {
                // An identical retry can fill in a previously offline relay.
                return Ok(previous.clone());
            }
        }
        Ok(EventBuilder::new(Kind::Metadata, content)
            .custom_created_at(self.next_time(signer.public_key())?)
            .finalize(signer)?)
    }

    pub fn rows(&self, owners: &[PublicKey]) -> Result<Vec<Profile>> {
        self.events().map(|event| project(event, owners)).collect()
    }
}
