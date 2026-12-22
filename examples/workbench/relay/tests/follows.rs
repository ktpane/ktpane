use fieldnotes_relay::{publish_signed, Result, Workbench};
use nostr::prelude::{Event, EventBuilder, FinalizeEvent, Keys, Kind, Tag, Timestamp};
use serde_json::{json, Value};
use std::fs;
use std::sync::mpsc;
use std::time::Duration;
use tungstenite::Message;

fn api(host: &mut Workbench, request: Value) -> Result<Value> {
    Ok(serde_json::from_str(&host.dispatch(&request.to_string())?)?)
}

fn select(host: &mut Workbench, actor: &str) -> Result<Value> {
    api(host, json!({"action":"switch","actor":actor}))
}

fn edit(host: &mut Workbench, target: &str, following: bool, previous: &Value) -> Result<Value> {
    api(
        host,
        json!({"action":"follow","actor":"weekend","target":target,"following":following,"previous":previous}),
    )
}

fn received(endpoint: &str, author: &str) -> Result<Event> {
    let (mut ws, _) = tungstenite::connect(endpoint)?;
    ws.send(Message::text(
        json!(["REQ","contacts",{"kinds":[3],"authors":[author]}]).to_string(),
    ))?;
    let frame: Value = serde_json::from_str(ws.read()?.to_text()?)?;
    assert_eq!(frame[0], "EVENT");
    let event: Event = serde_json::from_value(frame[2].clone())?;
    event.verify()?;
    assert_eq!(event.kind, Kind::ContactList);
    assert_eq!(author, event.pubkey.to_hex());
    assert_eq!(ws.read()?.to_text()?, r#"["EOSE","contacts"]"#);
    Ok(event)
}

#[test]
fn namesakes_live_restart_and_stale_edits() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut host = Workbench::open(dir.path())?;
    let servers: Vec<String> = serde_json::from_slice(&fs::read(dir.path().join("readers.json"))?)?;
    let data = select(&mut host, "weekend")?;
    let (tx, rx) = mpsc::channel();
    let watch = host.watch(move |line| {
        tx.send(serde_json::from_str::<Value>(&line).unwrap())
            .is_ok()
    })?;
    for _ in 0..4 {
        assert_eq!(rx.recv_timeout(Duration::from_secs(5))?["state"], "online");
    }
    for target in ["weekend", "小满", "unknown"] {
        assert!(edit(&mut host, target, true, &Value::Null).is_err());
    }
    let first = edit(&mut host, "mika", true, &Value::Null)?;
    let id = &first["received"];
    assert!(id.is_string());
    for _ in 0..4 {
        let update = rx.recv_timeout(Duration::from_secs(5))?;
        assert_eq!(update["state"], "live");
        assert_eq!(update["rows"], json!([]));
        assert_eq!(update["follows"]["id"], *id);
        assert_eq!(update["follows"]["ids"], json!(["mika"]));
    }
    drop(watch);
    assert_eq!(
        edit(&mut host, "mika", true, &Value::Null)?["received"],
        *id
    );
    assert!(edit(&mut host, "xiaoman", true, &Value::Null).is_err());
    let both = edit(&mut host, "xiaoman", true, id)?;
    assert_eq!(both["follows"]["ids"], json!(["mika", "xiaoman"]));
    assert!(edit(&mut host, "mika", false, id).is_err());
    let events: Vec<Event> = serde_json::from_slice(&fs::read(dir.path().join("events.json"))?)?;
    let lists: Vec<Event> = serde_json::from_slice(&fs::read(dir.path().join("follows.json"))?)?;
    for server in servers {
        let list = received(&server, &lists[0].pubkey.to_hex())?;
        assert_eq!(list.id.to_hex(), both["received"]);
        assert_eq!(
            list.tags
                .iter()
                .map(|tag| tag.as_slice()[1].clone())
                .collect::<Vec<_>>(),
            [events[2].pubkey.to_hex(), events[1].pubkey.to_hex()]
        );
    }
    for actor in ["guest", "readonly", "yu"] {
        assert!(select(&mut host, actor)?["follows"].is_null());
        assert!(edit(&mut host, "mika", false, &both["received"]).is_err());
    }
    drop(host);
    let mut host = Workbench::open(dir.path())?;
    let state = select(&mut host, "weekend")?;
    assert_eq!(state["rows"], data["rows"]);
    assert_eq!(state["follows"], both["follows"]);
    let left = edit(&mut host, "mika", false, &both["received"])?;
    assert_eq!(left["follows"]["ids"], json!(["xiaoman"]));
    assert_eq!(
        edit(&mut host, "xiaoman", false, &left["received"])?["follows"]["ids"],
        json!([])
    );
    Ok(())
}

#[test]
fn preserve_opaque_data_and_remove_all_matching_hints() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut host = Workbench::open(dir.path())?;
    let servers: Vec<String> = serde_json::from_slice(&fs::read(dir.path().join("readers.json"))?)?;
    let secrets: Vec<String> =
        serde_json::from_slice(&fs::read(dir.path().join("local-only.json"))?)?;
    let key = Keys::parse(&secrets[6])?;
    let other = Keys::generate().public_key().to_hex();
    let hint = Tag::parse(["p", &other, "wss://example.invalid", "unlisted"])?;
    let named = Keys::parse(&secrets[4])?.public_key().to_hex();
    let custom = Tag::parse(["t", "sample"])?;
    let old = EventBuilder::new(Kind::ContactList, "opaque")
        .tags([
            hint.clone(),
            Tag::parse(["p", &named])?,
            custom.clone(),
            Tag::parse(["p", &named, "", "old"])?,
        ])
        .custom_created_at(Timestamp::from_secs(1))
        .finalize(&key)?;
    publish_signed(&servers[0], &old)?;
    let got = select(&mut host, "weekend")?;
    assert_eq!(got["follows"]["ids"], json!(["mika"]));
    let cleared = edit(&mut host, "mika", false, &got["follows"]["id"])?;
    assert_eq!(cleared["follows"]["ids"], json!([]));
    let latest = received(&servers[0], &key.public_key().to_hex())?;
    assert_eq!(latest.content, "opaque");
    assert_eq!(
        latest.tags.iter().cloned().collect::<Vec<_>>(),
        [hint, custom]
    );
    assert!(publish_signed(&servers[0], &old).is_err());
    Ok(())
}
