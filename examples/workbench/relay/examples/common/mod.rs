//! Test producers only, compiled into the two isolated command-line examples.
//! The Tauri command cannot ask another alias to sign a profile.
use fieldnotes_relay::{publish_signed, Result, Workbench, PEOPLE};
use nostr::prelude::{EventBuilder, FinalizeEvent, Keys, Kind, Timestamp};
use serde::Deserialize;
use serde_json::{json, Value};
use std::fs::File;
use std::path::Path;

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Fixture {
    actor: String,
    picture: String,
    about: String,
}

fn publish(dir: &Path, host: &mut Workbench, payload: &str) -> Result<()> {
    let fixture: Fixture = serde_json::from_str(payload)?;
    let actor = PEOPLE
        .iter()
        .position(|p| p.0 == fixture.actor)
        .ok_or("unknown alias")?;
    let secrets: Vec<String> = serde_json::from_reader(File::open(dir.join("local-only.json"))?)?;
    let signer = Keys::parse(secrets.get(actor).ok_or("missing identity")?)?;
    let snapshot: Value = serde_json::from_str(&host.dispatch(r#"{"action":"read"}"#)?)?;
    let previous = snapshot["profiles"]
        .as_array()
        .ok_or("missing profiles")?
        .iter()
        .find(|profile| profile["pubkey"] == signer.public_key().to_hex())
        .and_then(|profile| profile["createdAt"].as_u64())
        .unwrap_or_default();
    let content = json!({"picture":fixture.picture,"about":fixture.about});
    let event = EventBuilder::new(Kind::Metadata, content.to_string())
        .custom_created_at(Timestamp::now().max(Timestamp::from_secs(previous.saturating_add(1))))
        .finalize(&signer)?;
    let endpoints: Vec<String> = serde_json::from_reader(File::open(dir.join("readers.json"))?)?;
    for endpoint in endpoints {
        publish_signed(&endpoint, &event)?;
    }
    Ok(())
}

pub fn fixture_profile(dir: &Path, host: &mut Workbench, payload: &str) -> &'static str {
    if publish(dir, host, payload).is_ok() {
        "ok"
    } else {
        "error"
    }
}

/// A plain note, an implicit p-tag mention, or a control with a distinct author.
pub fn fixture_note(dir: &Path, payload: &str) -> Result<()> {
    let (actor, mention, body): (String, Option<String>, String) = serde_json::from_str(payload)?;
    let secrets: Vec<String> = serde_json::from_reader(File::open(dir.join("local-only.json"))?)?;
    let identity = |name: &str| -> Result<Keys> {
        let index = PEOPLE
            .iter()
            .position(|p| p.0 == name)
            .ok_or("unknown alias")?;
        Ok(Keys::parse(secrets.get(index).ok_or("missing identity")?)?)
    };
    let mut note = EventBuilder::new(Kind::TextNote, body);
    if let Some(name) = mention {
        note = note.tag(nostr::prelude::Tag::public_key(
            identity(&name)?.public_key(),
        ));
    }
    let event = note.finalize(&identity(&actor)?)?;
    let endpoints: Vec<String> = serde_json::from_reader(File::open(dir.join("readers.json"))?)?;
    for endpoint in endpoints {
        publish_signed(&endpoint, &event)?;
    }
    Ok(())
}

/// Only this test runner can emit arbitrary tag variants as the other local author.
pub fn fixture_warning(dir: &Path, payload: &str) -> Result<()> {
    use nostr::prelude::Tag;
    let (label, body): (String, String) = serde_json::from_str(payload)?;
    let secrets: Vec<String> = serde_json::from_reader(File::open(dir.join("local-only.json"))?)?;
    let author = PEOPLE
        .iter()
        .position(|p| p.0 == "yu")
        .ok_or("missing alias")?;
    let signer = Keys::parse(secrets.get(author).ok_or("missing alias")?)?;
    let tag = match label.as_str() {
        "spoiler" => Tag::parse(["content-warning", "Spoiler"])?,
        "mixed" => Tag::parse(["t", "NsFw"])?,
        _ => return Err("unknown fixture".into()),
    };
    let event = EventBuilder::new(Kind::TextNote, body)
        .tag(tag)
        .finalize(&signer)?;
    let endpoints: Vec<String> = serde_json::from_reader(File::open(dir.join("readers.json"))?)?;
    for endpoint in endpoints {
        publish_signed(&endpoint, &event)?;
    }
    Ok(())
}
