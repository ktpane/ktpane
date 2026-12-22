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

fn edit(
    host: &mut Workbench,
    actor: &str,
    id: &Value,
    saved: bool,
    previous: &Value,
) -> Result<Value> {
    api(
        host,
        json!({"action":"bookmark","actor":actor,"id":id,"saved":saved,"previous":previous}),
    )
}

fn read(endpoint: &str, key: &str) -> Result<Event> {
    let (mut ws, _) = tungstenite::connect(endpoint)?;
    ws.send(Message::text(
        json!(["REQ","verify",{"kinds":[10003],"authors":[key]}]).to_string(),
    ))?;
    let msg: Value = serde_json::from_str(ws.read()?.to_text()?)?;
    assert_eq!(msg[0], "EVENT");
    let event: Event = serde_json::from_value(msg[2].clone())?;
    event.verify()?;
    assert_eq!(event.kind, Kind::Bookmarks);
    assert_eq!(event.pubkey.to_hex(), key);
    assert_eq!(ws.read()?.to_text()?, r#"["EOSE","verify"]"#);
    ws.send(Message::text(r#"["CLOSE","verify"]"#))?;
    Ok(event)
}

#[test]
fn signed_lists_survive_reconnect_and_account_changes() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut host = Workbench::open(dir.path())?;
    let servers: Vec<String> = serde_json::from_slice(&fs::read(dir.path().join("readers.json"))?)?;
    let data = select(&mut host, "weekend")?;
    let (a, b) = (&data["rows"][0]["id"], &data["rows"][1]["id"]);
    let (tx, rx) = mpsc::channel();
    let watch = host.watch(move |line| {
        tx.send(serde_json::from_str::<Value>(&line).unwrap())
            .is_ok()
    })?;
    for _ in 0..4 {
        assert_eq!(rx.recv_timeout(Duration::from_secs(5))?["state"], "online");
    }
    let first = edit(&mut host, "weekend", a, true, &Value::Null)?;
    assert_eq!(first["bookmarks"]["ids"], json!([a]));
    let id = &first["received"];
    assert!(id.is_string());
    for _ in 0..4 {
        let live = rx.recv_timeout(Duration::from_secs(5))?;
        assert_eq!(live["state"], "live");
        assert_eq!(live["rows"], json!([]));
        assert_eq!(live["bookmarks"]["id"], *id);
    }
    drop(watch);
    assert_eq!(
        edit(&mut host, "weekend", a, true, &Value::Null)?["received"],
        *id
    );
    assert!(edit(&mut host, "weekend", b, true, &Value::Null).is_err());
    assert!(edit(&mut host, "yu", b, true, &Value::Null).is_err());
    let second = edit(&mut host, "weekend", b, true, id)?;
    assert_eq!(second["bookmarks"]["ids"], json!([b, a]));
    let events: Vec<Event> = serde_json::from_slice(&fs::read(dir.path().join("bookmarks.json"))?)?;
    let list = &events[0];
    assert_eq!(events.len(), 1);
    for endpoint in &servers {
        let event = read(endpoint, &list.pubkey.to_hex())?;
        assert_eq!(event.id, list.id);
        assert_eq!(event.tags.len(), 2);
        assert_eq!(event.tags.iter().next().unwrap().as_slice()[1], *a);
    }
    for actor in ["guest", "readonly", "yu"] {
        assert!(select(&mut host, actor)?["bookmarks"].is_null());
        assert!(edit(&mut host, "weekend", a, false, &second["received"]).is_err());
    }
    edit(&mut host, "yu", a, true, &Value::Null)?;
    drop(host);
    let mut host = Workbench::open(dir.path())?;
    let rows = select(&mut host, "weekend")?;
    assert_eq!(rows["bookmarks"], second["bookmarks"]);
    assert_eq!(rows["rows"], data["rows"]);
    let left = edit(&mut host, "weekend", b, false, &second["received"])?;
    assert_eq!(left["bookmarks"]["ids"], json!([a]));
    let empty = edit(&mut host, "weekend", a, false, &left["received"])?;
    assert_eq!(empty["bookmarks"]["ids"], json!([]));
    assert!(empty["received"].is_string());
    assert_eq!(select(&mut host, "yu")?["bookmarks"]["ids"], json!([a]));
    Ok(())
}

#[test]
fn preserves_address_tags_and_rejects_failed_writes() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut host = Workbench::open(dir.path())?;
    let servers: Vec<String> = serde_json::from_slice(&fs::read(dir.path().join("readers.json"))?)?;
    let secrets: Vec<String> =
        serde_json::from_slice(&fs::read(dir.path().join("local-only.json"))?)?;
    let key = Keys::parse(&secrets[6])?;
    let address = format!("30023:{}:book", key.public_key().to_hex());
    let before = EventBuilder::new(Kind::Bookmarks, "opaque")
        .tag(Tag::parse(["a", &address])?)
        .finalize(&key)?;
    publish_signed(&servers[0], &before)?;
    let state = select(&mut host, "weekend")?;
    let note = &state["rows"][0]["id"];
    for source in 0..4 {
        api(
            &mut host,
            json!({"action":"network","source":source,"mode":"readonly"}),
        )?;
    }
    assert!(edit(&mut host, "weekend", note, true, &state["bookmarks"]["id"]).is_err());
    api(
        &mut host,
        json!({"action":"network","source":0,"mode":"online"}),
    )?;
    let updated = edit(&mut host, "weekend", note, true, &state["bookmarks"]["id"])?;
    assert_eq!(updated["bookmarks"]["ids"], json!([note]));
    let latest = read(&servers[0], &key.public_key().to_hex())?;
    assert_eq!(latest.content, "opaque");
    assert_eq!(latest.tags.iter().next(), before.tags.iter().next());
    let stale = EventBuilder::new(Kind::Bookmarks, "old")
        .custom_created_at(Timestamp::from_secs(1))
        .finalize(&key)?;
    assert!(publish_signed(&servers[0], &stale).is_err());
    assert_eq!(read(&servers[0], &key.public_key().to_hex())?.id, latest.id);
    Ok(())
}
