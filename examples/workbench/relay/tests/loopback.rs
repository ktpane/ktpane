use fieldnotes_relay::{Result, Workbench};
use nostr::prelude::{Event, ToBech32};
use serde_json::{json, Value};
use std::fs;
use std::process::Command;

// A separate OS process receives only the loopback endpoint. It never calls
// the UI decoder and never sees the sender's profile, requests or fixtures.
fn independent_inbox() -> Result<()> {
    let endpoint = std::env::var("FIELDNOTES_TEST_SOCKET")?;
    let (mut ws, _) = tungstenite::connect(endpoint)?;
    ws.send(tungstenite::Message::text(
        r#"["REQ","second",{"kinds":[1]}]"#,
    ))?;
    let mut rows = vec![];
    loop {
        let frame: Value = serde_json::from_str(ws.read()?.to_text()?)?;
        assert_eq!(frame[1], "second");
        if frame[0] == "EOSE" {
            break;
        }
        assert_eq!(frame[0], "EVENT");
        let event: Event = serde_json::from_value(frame[2].clone())?;
        event.verify()?;
        rows.push(event);
    }
    ws.send(tungstenite::Message::text(r#"["CLOSE","second"]"#))?;
    assert_eq!(rows.len(), 4);
    let [msg, second, first, root] = rows.as_slice() else {
        unreachable!()
    };
    assert_eq!(msg.id.to_hex(), std::env::var("FIELDNOTES_RECEIPT")?);
    assert_ne!(msg.pubkey, root.pubkey);
    assert_ne!(first.pubkey, second.pubkey);
    assert_eq!(
        msg.content,
        format!("👩🏽‍💻 你好 nostr:{}\n明天见", second.pubkey.to_bech32()?)
    );
    let tags: Vec<_> = msg.tags.iter().map(|t| t.as_slice()).collect();
    let marked = |id: String, marker: &str| {
        tags.iter()
            .any(|t| t[0] == "e" && t[1] == id && t[3] == marker)
    };
    let mentioned = |key: String| tags.iter().any(|t| t[0] == "p" && t[1] == key);
    assert!(marked(root.id.to_hex(), "root") && marked(second.id.to_hex(), "reply"));
    assert!(!marked(first.id.to_hex(), "reply"));
    assert!(mentioned(second.pubkey.to_hex()) && !mentioned(first.pubkey.to_hex()));
    println!("4 verified events · parent #2 · mention #2 · body exact");
    Ok(())
}

#[test]
fn socket_reply() -> Result<()> {
    if std::env::var_os("FIELDNOTES_TEST_SOCKET").is_some() {
        return independent_inbox();
    }
    let root = tempfile::tempdir()?;
    let mut host = Workbench::open(root.path())?;
    assert!(Workbench::open(root.path()).is_err());
    let stream: Value = serde_json::from_str(&host.dispatch(r#"{"action":"read"}"#)?)?;
    let rows = &stream["rows"];
    assert_eq!(rows[0]["author"], "yu");
    assert_eq!(rows[1]["author"], "xiaoman");
    assert_eq!(rows[2]["author"], "mika");
    assert_eq!(rows[1]["parent"], rows[0]["id"]);
    assert_eq!(rows[2]["parent"], rows[0]["id"]);
    let request = json!({
        "action":"reply","actor":"weekend","root":rows[0]["id"],"parent":rows[2]["id"],
        "body":"👩🏽‍💻 你好 @小满\n明天见","operation":"abcde000000000000000000000000000","revision":3,
        "mentions":[{"id":"mika","start":"👩🏽‍💻 你好 ".encode_utf16().count()}]
    });
    for (key, value) in [
        ("actor", "lin"),
        ("root", "invalid"),
        ("parent", "missing"),
        ("endpoint", "wss://invalid.invalid"),
    ] {
        let mut bad = request.clone();
        bad[key] = json!(value);
        assert!(host.dispatch(&bad.to_string()).is_err(), "{key}");
    }
    let mut bad = request.clone();
    bad["mentions"][0]["start"] = json!(1);
    assert!(host.dispatch(&bad.to_string()).is_err());
    let wire = request.to_string();
    let first: Value = serde_json::from_str(&host.dispatch(&wire)?)?;
    assert_eq!(first["rows"][3]["body"], request["body"]);
    assert_eq!(first["rows"][3]["mentions"], request["mentions"]);
    assert_eq!(first["rows"][3]["parent"], request["parent"]);
    assert_eq!(first["revision"], request["revision"]);
    let receipt = first["received"].as_str().unwrap();
    assert_eq!(receipt.len(), 64);
    drop(host);
    let mut next = Workbench::open(root.path())?;
    let reopened: Value = serde_json::from_str(&next.dispatch(r#"{"action":"read"}"#)?)?;
    assert_eq!(reopened["rows"], first["rows"]);
    let retry: Value = serde_json::from_str(&next.dispatch(&wire)?)?;
    assert_eq!(retry, first);
    let mut conflict = request.clone();
    conflict["parent"] = rows[1]["id"].clone();
    assert!(next.dispatch(&conflict.to_string()).is_err());
    let endpoint: String = serde_json::from_slice(&fs::read(root.path().join("reader.json"))?)?;
    assert!(endpoint.starts_with("ws://127.0.0.1:"));
    let status = Command::new(std::env::current_exe()?)
        .args(["--exact", "socket_reply", "--nocapture"])
        .env("FIELDNOTES_TEST_SOCKET", &endpoint)
        .env("FIELDNOTES_RECEIPT", receipt)
        .status()?;
    assert!(status.success());
    drop(next);
    assert!(fieldnotes_relay::receive(&endpoint).is_err());
    Ok(())
}

#[test]
fn two_actors_and_ordered_mentions() -> Result<()> {
    let root = tempfile::tempdir()?;
    let mut host = Workbench::open(root.path())?;
    let stream: Value = serde_json::from_str(&host.dispatch(r#"{"action":"read"}"#)?)?;
    let rows = &stream["rows"];
    // The parent itself is @xiaoman. A @mika mention must survive this case
    // too, so the parent's p tag alone cannot satisfy the assertion.
    let mut request = json!({
        "action":"reply","actor":"yu","root":rows[0]["id"],"parent":rows[1]["id"],
        "body":"@小满 @小满 @小满","operation":"abcde000000000000000000000000000","revision":42,
        "mentions":[{"id":"mika","start":0},{"id":"xiaoman","start":4}]
    });
    for (i, actor) in ["yu", "weekend"].into_iter().enumerate() {
        request["actor"] = json!(actor);
        let wire = request.to_string();
        let sent: Value = serde_json::from_str(&host.dispatch(&wire)?)?;
        assert_eq!(sent["rows"].as_array().unwrap().len(), 4 + i);
        let msg = &sent["rows"][3 + i];
        assert_eq!(msg["parent"], rows[1]["id"]);
        assert_eq!(msg["author"], actor);
        assert_eq!(msg["mentions"], request["mentions"]);
        assert_eq!(msg["body"], request["body"]);
        assert_eq!(sent, serde_json::from_str::<Value>(&host.dispatch(&wire)?)?);
    }
    let endpoint: String = serde_json::from_slice(&fs::read(root.path().join("reader.json"))?)?;
    let events = fieldnotes_relay::receive(&endpoint)?;
    assert_eq!(events.len(), 5);
    assert_eq!(events[0].pubkey, events[3].pubkey);
    assert_ne!(events[3].pubkey, events[4].pubkey);
    let body = format!(
        "nostr:{} nostr:{} @小满",
        events[2].pubkey.to_bech32()?,
        events[1].pubkey.to_bech32()?
    );
    assert_eq!(events[3].content, body);
    assert_eq!(events[4].content, body);
    request["parent"] = json!(events[4].id);
    request["actor"] = json!("yu");
    request["operation"] = json!("abcde000000000000000000000000001");
    request["body"] = json!("深层回复");
    request["mentions"] = json!([]);
    host.dispatch(&request.to_string())?;
    let events = fieldnotes_relay::receive(&endpoint)?;
    let audience: Vec<_> = events[5]
        .tags
        .iter()
        .map(|t| t.as_slice())
        .filter(|t| t[0] == "p")
        .map(|t| t[1].clone())
        .collect();
    assert_eq!(audience.len(), 4);
    for i in [0, 1, 2, 4] {
        assert!(audience.contains(&events[i].pubkey.to_hex()));
    }
    Ok(())
}

#[test]
fn isolation() -> Result<()> {
    use nostr::prelude::{EventBuilder, FinalizeEvent, Keys, Kind};
    use tungstenite::client::IntoClientRequest;
    let root = tempfile::tempdir()?;
    let _host = Workbench::open(root.path())?;
    let endpoint: String = serde_json::from_slice(&fs::read(root.path().join("reader.json"))?)?;
    let mut foreign = endpoint.as_str().into_client_request()?;
    foreign
        .headers_mut()
        .insert("Origin", "http://127.0.0.1".parse()?);
    assert!(tungstenite::connect(foreign).is_err());
    assert!(fieldnotes_relay::receive("wss://invalid.invalid").is_err());
    let (mut client, _) = tungstenite::connect(&endpoint)?;
    let event = EventBuilder::new(Kind::TextNote, "untrusted").finalize(&Keys::generate())?;
    client.send(tungstenite::Message::text(
        json!(["EVENT", event]).to_string(),
    ))?;
    let response: Value = serde_json::from_str(client.read()?.to_text()?)?;
    assert_eq!(response[0], "OK");
    assert_eq!(response[1], event.id.to_hex());
    assert_eq!(response[2], false);
    assert_eq!(fieldnotes_relay::receive(&endpoint)?.len(), 3);
    Ok(())
}
