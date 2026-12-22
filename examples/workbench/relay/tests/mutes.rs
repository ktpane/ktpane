use fieldnotes_relay::{publish_signed, Result, Workbench};
use nostr::{nips::nip44, prelude::*};
use serde_json::{json, Value};
use std::{fs, sync::mpsc, time::Duration};
use tungstenite::Message;

fn api(host: &mut Workbench, body: Value) -> Result<Value> {
    Ok(serde_json::from_str(&host.dispatch(&body.to_string())?)?)
}
fn switch(host: &mut Workbench, actor: &str) -> Result<Value> {
    api(host, json!({"action":"switch","actor":actor}))
}
fn edit(host: &mut Workbench, target: &str, mode: &str, previous: &Value) -> Result<Value> {
    api(
        host,
        json!({"action":"mute","actor":"weekend","target":target,"visibility":mode,"previous":previous}),
    )
}
fn verify(url: &str, owner: &Keys, id: &Value) -> Result<Event> {
    let (mut ws, _) = tungstenite::connect(url)?;
    ws.send(Message::text(
        json!(["REQ","test",{"kinds":[10000],"authors":[owner.public_key()]}]).to_string(),
    ))?;
    let msg: Value = serde_json::from_str(ws.read()?.to_text()?)?;
    assert_eq!(msg[0], "EVENT");
    let event: Event = serde_json::from_value(msg[2].clone())?;
    event.verify()?;
    assert_eq!(event.kind, Kind::MuteList);
    assert_eq!(event.pubkey, owner.public_key());
    assert_eq!(event.id.to_hex(), *id);
    assert_eq!(ws.read()?.to_text()?, r#"["EOSE","test"]"#);
    Ok(event)
}
#[test]
fn private_public_restart_and_live() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut host = Workbench::open(dir.path())?;
    let servers: Vec<String> = serde_json::from_slice(&fs::read(dir.path().join("readers.json"))?)?;
    let secrets: Vec<String> =
        serde_json::from_slice(&fs::read(dir.path().join("local-only.json"))?)?;
    let key = Keys::parse(&secrets[6])?;
    let target = Keys::parse(&secrets[1])?.public_key().to_hex();
    let before = switch(&mut host, "weekend")?;
    assert_eq!(before["rows"][1]["participants"], json!(["yu"]));
    assert!(edit(&mut host, "weekend", "private", &Value::Null).is_err());
    let (tx, rx) = mpsc::channel();
    let watch = host.watch(move |s| tx.send(serde_json::from_str::<Value>(&s).unwrap()).is_ok())?;
    for _ in 0..4 {
        assert_eq!(rx.recv_timeout(Duration::from_secs(4))?["state"], "online");
    }
    let first = edit(&mut host, "xiaoman", "private", &Value::Null)?;
    for _ in 0..4 {
        let msg = rx.recv_timeout(Duration::from_secs(4))?;
        assert_eq!(msg["mutes"], first["mutes"]);
        assert_eq!(msg["rows"], json!([]));
    }
    drop(watch);
    assert_eq!(first["mutes"]["privateActors"], json!(["xiaoman"]));
    assert!(edit(&mut host, "mika", "public", &Value::Null).is_err());
    for url in &servers {
        let e = verify(url, &key, &first["received"])?;
        assert!(e.tags.is_empty() && !e.content.contains(&target));
        let raw = nip44::decrypt(key.secret_key(), &key.public_key(), &e.content)?;
        assert_eq!(serde_json::from_str::<Value>(&raw)?, json!([["p", target]]));
    }
    for name in ["guest", "readonly", "yu"] {
        assert!(switch(&mut host, name)?["mutes"].is_null());
        assert!(edit(&mut host, "xiaoman", "remove", &first["received"]).is_err());
    }
    drop(host);
    let mut host = Workbench::open(dir.path())?;
    let servers: Vec<String> = serde_json::from_slice(&fs::read(dir.path().join("readers.json"))?)?;
    let after = switch(&mut host, "weekend")?;
    assert_eq!(before["rows"], after["rows"]);
    assert_eq!(first["mutes"], after["mutes"]);
    let next = edit(&mut host, "xiaoman", "public", &first["received"])?;
    for url in &servers {
        let e = verify(url, &key, &next["received"])?;
        assert_eq!(json!(e.tags), json!([["p", target]]));
        assert!(e.content.is_empty());
    }
    let both = edit(&mut host, "mika", "private", &next["received"])?;
    assert_eq!(both["mutes"]["privateActors"], json!(["mika"]));
    assert_eq!(both["mutes"]["publicActors"], json!(["xiaoman"]));
    let last = edit(&mut host, "xiaoman", "remove", &both["received"])?;
    assert_eq!(last["mutes"]["privateActors"], json!(["mika"]));
    assert_eq!(last["mutes"]["publicActors"], json!([]));
    Ok(())
}
#[test]
fn reject_all_preserve_words_and_never_overwrite_unreadable_content() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut host = Workbench::open(dir.path())?;
    let urls: Vec<String> = serde_json::from_slice(&fs::read(dir.path().join("readers.json"))?)?;
    let secrets: Vec<String> =
        serde_json::from_slice(&fs::read(dir.path().join("local-only.json"))?)?;
    let key = Keys::parse(&secrets[6])?;
    let words = r#"[["word","quiet"]]"#;
    let content = nip44::encrypt(
        key.secret_key(),
        &key.public_key(),
        words,
        nip44::Version::V2,
    )?;
    let original = EventBuilder::new(Kind::MuteList, content)
        .tag(Tag::parse(["word", "pause"])?)
        .finalize(&key)?;
    publish_signed(&urls[0], &original)?;
    let before = switch(&mut host, "weekend")?;
    for source in 0..4 {
        api(
            &mut host,
            json!({"action":"network","source":source,"mode":"readonly"}),
        )?;
    }
    let version = &before["mutes"]["id"];
    assert!(version.is_string());
    assert!(edit(&mut host, "yu", "public", version).is_err());
    assert_eq!(switch(&mut host, "weekend")?["mutes"], before["mutes"]);
    api(
        &mut host,
        json!({"action":"network","source":0,"mode":"lost"}),
    )?;
    let next = edit(&mut host, "yu", "public", version)?;
    let e = verify(&urls[0], &key, &next["received"])?;
    assert_eq!(json!(e.tags)[0], json!(["word", "pause"]));
    assert_eq!(
        nip44::decrypt(key.secret_key(), &key.public_key(), e.content)?,
        words
    );
    api(
        &mut host,
        json!({"action":"network","source":0,"mode":"online"}),
    )?;
    let broken = EventBuilder::new(Kind::MuteList, "unreadable")
        .custom_created_at(Timestamp::from_secs(e.created_at.as_secs() + 1))
        .finalize(&key)?;
    publish_signed(&urls[0], &broken)?;
    assert!(switch(&mut host, "weekend").is_err());
    assert!(edit(&mut host, "mika", "public", &json!(broken.id)).is_err());
    verify(&urls[0], &key, &json!(broken.id))?;
    Ok(())
}

#[test]
fn word_groups_are_independent_and_preserve_people() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut host = Workbench::open(dir.path())?;
    let servers: Vec<String> = serde_json::from_slice(&fs::read(dir.path().join("readers.json"))?)?;
    let secrets: Vec<String> =
        serde_json::from_slice(&fs::read(dir.path().join("local-only.json"))?)?;
    let key = Keys::parse(&secrets[6])?;
    let target = Keys::parse(&secrets[7])?.public_key().to_hex();
    let change = |host: &mut Workbench, word: &str, private: bool, add: bool, prev: &Value| {
        api(
            host,
            json!({"action":"muteword","actor":"weekend","word":word,"private":private,"add":add,"previous":prev}),
        )
    };
    switch(&mut host, "weekend")?;
    assert!(change(&mut host, "  ", true, true, &Value::Null).is_err());
    assert!(change(&mut host, "x\ny", true, true, &Value::Null).is_err());
    let first = change(&mut host, "  InK ", true, true, &Value::Null)?;
    assert_eq!(first["mutes"]["privateWords"], json!(["ink"]));
    let same = change(&mut host, "INK", true, true, &first["received"])?;
    assert_eq!(same["received"], first["received"]);
    let author = edit(&mut host, "yu", "private", &first["received"])?;
    assert!(change(&mut host, "Ink", false, true, &first["received"]).is_err());
    let both = change(&mut host, "Ink", false, true, &author["received"])?;
    let phrase = change(&mut host, "  台北，雨天  ", true, true, &both["received"])?;
    for url in &servers {
        let e = verify(url, &key, &phrase["received"])?;
        assert_eq!(json!(e.tags), json!([["word", "ink"]]));
        let raw = nip44::decrypt(key.secret_key(), &key.public_key(), &e.content)?;
        assert_eq!(
            serde_json::from_str::<Value>(&raw)?,
            json!([["word", "ink"], ["p", target], ["word", "台北，雨天"]])
        );
    }
    let left = change(&mut host, "ink", true, false, &phrase["received"])?;
    assert_eq!(left["mutes"]["publicWords"], json!(["ink"]));
    assert_eq!(left["mutes"]["privateWords"], json!(["台北，雨天"]));
    assert_eq!(left["mutes"]["privateActors"], json!(["yu"]));
    assert!(switch(&mut host, "guest")?["mutes"].is_null());
    assert!(change(&mut host, "ink", false, false, &left["received"]).is_err());
    drop(host);
    let mut host = Workbench::open(dir.path())?;
    assert_eq!(switch(&mut host, "weekend")?["mutes"], left["mutes"]);
    let clear = change(&mut host, "Ink", false, false, &left["received"])?;
    assert_eq!(clear["mutes"]["publicWords"], json!([]));
    assert_eq!(clear["mutes"]["privateWords"], json!(["台北，雨天"]));
    Ok(())
}
