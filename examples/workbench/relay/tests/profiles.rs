#[path = "../examples/common/mod.rs"]
mod common;

use fieldnotes_relay::{publish_signed, receive, Result, Workbench};
use nostr::prelude::{Event, EventBuilder, FinalizeEvent, Keys, Kind, Timestamp};
use serde_json::{json, Value};
use std::collections::HashSet;
use std::fs;
use std::path::Path;
use std::sync::mpsc;
use std::time::Duration;
use tungstenite::Message;

fn api(host: &mut Workbench, payload: Value) -> Result<Value> {
    Ok(serde_json::from_str(&host.dispatch(&payload.to_string())?)?)
}

fn readers(dir: &Path) -> Result<Vec<String>> {
    let urls: Vec<String> = serde_json::from_slice(&fs::read(dir.join("readers.json"))?)?;
    assert_eq!(urls.len(), 4);
    assert!(urls.iter().all(|url| url.starts_with("ws://127.0.0.1:")));
    Ok(urls)
}

// Independent NIP-01 consumer. No access to the host's decoded profile data.
fn wire(url: &str, filter: Value) -> Result<Vec<Event>> {
    let (mut socket, _) = tungstenite::connect(url)?;
    socket.send(Message::text(
        json!(["REQ", "observer", filter]).to_string(),
    ))?;
    let mut profiles = Vec::new();
    loop {
        let response: Value = serde_json::from_str(socket.read()?.to_text()?)?;
        assert_eq!(response[1], "observer");
        if response[0] == "EOSE" {
            break;
        }
        assert_eq!(response[0], "EVENT");
        let event: Event = serde_json::from_value(response[2].clone())?;
        event.verify()?;
        assert_eq!(event.kind, Kind::Metadata);
        profiles.push(event);
    }
    socket.send(Message::text(r#"["CLOSE","observer"]"#))?;
    Ok(profiles)
}

#[test]
fn profile_is_live_and_replaceable_without_changing_notes() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut app = Workbench::open(dir.path())?;
    let initial = api(&mut app, json!({"action":"switch","actor":"weekend"}))?;
    assert_eq!(initial["profiles"], json!([]));
    let order = fs::read(dir.path().join("order.json"))?;
    let (tx, rx) = mpsc::channel();
    let watch = app.watch(move |frame| tx.send(frame).is_ok())?;
    let observe = |state: &str, profiles: &Value| -> Result<()> {
        let mut sources = HashSet::new();
        for _ in 0..4 {
            let frame: Value = serde_json::from_str(&rx.recv_timeout(Duration::from_secs(6))?)?;
            assert_eq!(frame["state"], state);
            assert_eq!(frame["profiles"], *profiles);
            if state == "live" {
                assert_eq!(frame["rows"], json!([]));
            }
            assert!(sources.insert(frame["source"].as_u64().unwrap()));
        }
        Ok(())
    };
    observe("online", &json!([]))?;
    let edit = json!({"action":"profile","actor":"weekend","picture":"https://example.invalid/me.png","about":"周末\n旅行 🌆"});
    let saved = api(&mut app, edit.clone())?;
    assert_eq!(saved["profiles"].as_array().unwrap().len(), 1);
    let p = &saved["profiles"][0];
    assert_eq!(p["actor"], "weekend");
    assert_eq!(p["picture"], edit["picture"]);
    assert_eq!(p["about"], edit["about"]);
    assert_eq!(p["id"], saved["received"]);
    assert_eq!(p["pubkey"].as_str().unwrap().len(), 64);
    observe("live", &saved["profiles"])?;
    assert_eq!(api(&mut app, edit)?["received"], saved["received"]);
    for url in readers(dir.path())? {
        let events = wire(&url, json!({"kinds":[0]}))?;
        assert_eq!(events.len(), 1);
        assert_eq!(events[0].id.to_hex(), saved["received"]);
        assert_eq!(events[0].pubkey.to_hex(), p["pubkey"]);
        assert_eq!(
            serde_json::from_str::<Value>(&events[0].content)?["picture"],
            p["picture"]
        );
        assert_eq!(receive(&url)?.len(), 3);
    }
    let cleared = api(
        &mut app,
        json!({"action":"profile","actor":"weekend","picture":"","about":""}),
    )?;
    assert_ne!(saved["received"], cleared["received"]);
    assert!(
        cleared["profiles"][0]["createdAt"].as_u64().unwrap() > p["createdAt"].as_u64().unwrap()
    );
    observe("live", &cleared["profiles"])?;
    assert_eq!(cleared["rows"], initial["rows"]);
    assert_eq!(cleared["pending"], json!([]));
    assert_eq!(cleared["delivery"], Value::Null);
    assert_eq!(fs::read(dir.path().join("order.json"))?, order);
    assert!(!dir.path().join("queue.json").exists());
    drop(watch);
    drop(app);
    let mut app = Workbench::open(dir.path())?;
    let reopened = api(&mut app, json!({"action":"switch","actor":"yu"}))?;
    assert_eq!(reopened["profiles"], cleared["profiles"]);
    assert_eq!(reopened["profiles"][0]["picture"], "");
    assert_eq!(reopened["profiles"][0]["about"], "");
    for url in readers(dir.path())? {
        let events = wire(&url, json!({"kinds":[0]}))?;
        assert_eq!(events.len(), 1);
        assert_eq!(events[0].id.to_hex(), cleared["received"]);
    }
    let post = api(
        &mut app,
        json!({"action":"publish","actor":"yu","body":"新的帖子",
        "operation":"a".repeat(32),"revision":1,"mentions":[]}),
    )?;
    assert_eq!(post["rows"][3]["ordinal"], 3);
    Ok(())
}

#[test]
fn same_name_different_pubkeys_and_filtered_history() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut app = Workbench::open(dir.path())?;
    for actor in ["xiaoman", "mika"] {
        let data = json!({"actor":actor,"picture":format!("https://example.invalid/{actor}.png"),"about":actor});
        assert_eq!(
            common::fixture_profile(dir.path(), &mut app, &data.to_string()),
            "ok"
        );
        let mut forbidden = data;
        forbidden["action"] = json!("profile");
        assert!(api(&mut app, forbidden).is_err());
    }
    let read = api(&mut app, json!({"action":"read"}))?;
    let profiles = read["profiles"].as_array().unwrap();
    assert_eq!(profiles.len(), 2);
    assert_ne!(profiles[0]["pubkey"], profiles[1]["pubkey"]);
    for url in readers(dir.path())? {
        let posts = receive(&url)?;
        for (i, actor) in [(1, "xiaoman"), (2, "mika")] {
            let profile = profiles.iter().find(|p| p["actor"] == actor).unwrap();
            assert_eq!(profile["pubkey"], posts[i].pubkey.to_hex());
            assert_eq!(profile["about"], actor);
            assert_eq!(
                profile["picture"],
                format!("https://example.invalid/{actor}.png")
            );
            let selected = wire(&url, json!({"kinds":[0],"authors":[posts[i].pubkey]}))?;
            assert_eq!(selected.len(), 1);
            assert_eq!(selected[0].pubkey, posts[i].pubkey);
            assert_eq!(selected[0].id.to_hex(), profile["id"]);
        }
    }
    Ok(())
}

#[test]
fn reject_invalid_profiles_and_inactive_signers() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut app = Workbench::open(dir.path())?;
    let valid = json!({"action":"profile","actor":"weekend","picture":"","about":"简介"});
    for actor in ["weekend", "yu"] {
        let mut before_switch = valid.clone();
        before_switch["actor"] = json!(actor);
        assert!(api(&mut app, before_switch).is_err());
    }
    for actor in ["yu", "guest", "readonly"] {
        api(&mut app, json!({"action":"switch","actor":actor}))?;
        assert!(api(&mut app, valid.clone()).is_err());
        if actor != "yu" {
            let mut inactive = valid.clone();
            inactive["actor"] = json!(actor);
            assert!(api(&mut app, inactive).is_err());
        }
    }
    api(&mut app, json!({"action":"switch","actor":"weekend"}))?;
    for picture in [
        "http://example.invalid",
        "//example.invalid",
        "https:example.invalid",
        "javascript:void(0)",
        "data:,hello",
        "https://u:p@example.invalid",
        "https://*.invalid",
        "https:///example.invalid",
        "https://example.invalid/a b",
        "https://example.invalid/\\a",
        "https://example.invalid/\nx",
        &format!("https://example.invalid/{}", "x".repeat(2048)),
    ] {
        let mut bad = valid.clone();
        bad["picture"] = json!(picture);
        assert!(api(&mut app, bad).is_err(), "{picture}");
    }
    let mut bad = valid.clone();
    bad["about"] = json!("满".repeat(1366));
    assert!(api(&mut app, bad).is_err());
    assert!(app
        .dispatch(r#"{"action":"fixture-profile","actor":"mika","picture":"","about":""}"#)
        .is_err());
    for source in 0..4 {
        api(
            &mut app,
            json!({"action":"network","source":source,"mode":"readonly"}),
        )?;
    }
    assert!(api(&mut app, valid.clone()).is_err());
    assert_eq!(
        api(&mut app, json!({"action":"read"}))?["profiles"],
        json!([])
    );
    api(
        &mut app,
        json!({"action":"network","source":2,"mode":"lost"}),
    )?;
    let saved = api(&mut app, valid)?;
    assert!(saved["received"].is_string());
    let url = &readers(dir.path())?[2];
    assert_eq!(
        wire(url, json!({"kinds":[0]}))?[0].id.to_hex(),
        saved["received"]
    );
    Ok(())
}

#[test]
fn signed_metadata_order_and_storage_verification() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut app = Workbench::open(dir.path())?;
    let urls = readers(dir.path())?;
    let keys: Vec<String> = serde_json::from_slice(&fs::read(dir.path().join("local-only.json"))?)?;
    let signer = Keys::parse(&keys[1])?;
    let sign = |content: &str, time| {
        EventBuilder::new(Kind::Metadata, content)
            .custom_created_at(Timestamp::from_secs(time))
            .finalize(&signer)
    };
    let a = sign(r#"{"name":"mika","about":"a"}"#, 7)?;
    let b = sign(r#"{"name":"mika","about":"b"}"#, 7)?;
    let (winner, other) = if a.id < b.id { (a, b) } else { (b, a) };
    let mut tampered = winner.clone();
    tampered.sig = other.sig;
    let foreign = EventBuilder::new(Kind::Metadata, "{}").finalize(&Keys::generate())?;
    for rejected in [
        tampered.clone(),
        foreign,
        sign("[]", 8)?,
        sign("not json", 8)?,
        sign(r#"{"picture":"file:///wrong"}"#, 8)?,
        sign(&json!({"about":"x".repeat(4097)}).to_string(), 8)?,
        sign(&json!({"unused":"x".repeat(8193)}).to_string(), 8)?,
    ] {
        assert!(publish_signed(&urls[0], &rejected).is_err());
    }
    publish_signed(&urls[0], &other)?;
    publish_signed(&urls[1], &winner)?;
    let read = api(&mut app, json!({"action":"read"}))?;
    assert_eq!(read["profiles"].as_array().unwrap().len(), 1);
    assert_eq!(read["profiles"][0]["actor"], "xiaoman");
    assert_eq!(read["profiles"][0]["id"], winner.id.to_hex());
    publish_signed(&urls[0], &winner)?;
    publish_signed(&urls[0], &winner)?;
    assert!(publish_signed(&urls[0], &other).is_err());
    assert!(publish_signed(&urls[0], &sign("{}", 6)?).is_err());
    let latest = sign(r#"{"about":"新资料"}"#, 8)?;
    publish_signed(&urls[3], &latest)?;
    drop(app);
    let mut app = Workbench::open(dir.path())?;
    let read = api(&mut app, json!({"action":"read"}))?;
    assert_eq!(read["profiles"][0]["id"], latest.id.to_hex());
    assert_eq!(read["profiles"][0]["about"], "新资料");
    drop(app);
    fs::write(
        dir.path().join("profiles.json"),
        serde_json::to_vec(&[tampered])?,
    )?;
    assert!(Workbench::open(dir.path()).is_err());
    Ok(())
}

#[test]
fn warnings_are_signed_and_not_inherited_or_inferred_from_text() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut host = Workbench::open(dir.path())?;
    common::fixture_warning(dir.path(), r#"["spoiler","Garden"]"#)?;
    common::fixture_warning(dir.path(), r#"["mixed","Rain"]"#)?;
    let mut request = json!({"action":"publish","actor":"weekend","body":"Cloud",
        "sensitive":true,"mentions":[],"operation":"1".repeat(32),"revision":1});
    let result = api(&mut host, request.clone())?;
    let id = result["received"].as_str().unwrap();
    assert_eq!(result["delivery"]["ack"], json!([true, true, true, true]));
    for url in readers(dir.path())? {
        let event = receive(&url)?
            .into_iter()
            .find(|e| e.id.to_hex() == id)
            .unwrap();
        event.verify()?;
        assert!(event
            .tags
            .iter()
            .any(|t| t.as_slice() == ["content-warning", "NSFW"]));
    }
    request["sensitive"] = json!(false);
    assert!(api(&mut host, request).is_err());
    api(
        &mut host,
        json!({"action":"reply","actor":"weekend","body":"NSFW",
        "root":id,"parent":id,"mentions":[],"operation":"2".repeat(32),"revision":2}),
    )?;
    drop(host);
    let mut reopened = Workbench::open(dir.path())?;
    let data = api(&mut reopened, json!({"action":"read"}))?;
    let rows = data["rows"].as_array().unwrap();
    for (body, flag) in [
        ("Garden", true),
        ("Rain", true),
        ("Cloud", true),
        ("NSFW", false),
    ] {
        let row = rows.iter().find(|row| row["body"] == body).unwrap();
        assert_eq!(row["sensitive"], flag);
    }
    Ok(())
}

#[test]
fn signed_participants_do_not_depend_on_names_or_display_mentions() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut host = Workbench::open(dir.path())?;
    common::fixture_note(dir.path(), r#"["mika","xiaoman","Wind"]"#)?;
    common::fixture_note(dir.path(), r#"["mika",null,"@小满"]"#)?;
    let data = api(&mut host, json!({"action":"read"}))?;
    let rows = data["rows"].as_array().unwrap();
    let find = |body: &str| rows.iter().find(|r| r["body"] == body).unwrap();
    assert_eq!(find("Wind")["participants"], json!(["xiaoman"]));
    assert_eq!(find("Wind")["mentions"], json!([]));
    assert_eq!(find("@小满")["participants"], json!([]));
    Ok(())
}
