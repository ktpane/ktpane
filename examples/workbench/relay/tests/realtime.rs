use fieldnotes_relay::{receive, Result, Workbench};
use serde_json::{json, Value};
use std::collections::HashSet;
use std::path::Path;
use std::sync::mpsc::{self, Receiver};
use std::time::{Duration, Instant};

fn api(host: &mut Workbench, data: Value) -> Result<Value> {
    Ok(serde_json::from_str(&host.dispatch(&data.to_string())?)?)
}
fn switch(host: &mut Workbench, actor: &str) -> Result<Value> {
    api(host, json!({"action":"switch","actor":actor}))
}
fn network(host: &mut Workbench, source: usize, mode: &str) -> Result<Value> {
    api(
        host,
        json!({"action":"network","source":source,"mode":mode}),
    )
}
fn readers(dir: &Path) -> Result<Vec<String>> {
    Ok(serde_json::from_slice(&std::fs::read(
        dir.join("readers.json"),
    )?)?)
}
fn reply(rows: &Value, op: &str, targets: usize) -> Value {
    json!({"action":"reply","actor":"weekend","operation":op.repeat(32),"revision":1,
        "body":"夜色很好 👩🏽‍💻","root":rows[0]["id"],"parent":rows[2]["id"],"mentions":[],"targets":targets})
}

#[test]
fn queued_identity_and_thresholds() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut app = Workbench::open(dir.path())?;
    let first = switch(&mut app, "weekend")?;
    let three = reply(&first["rows"], "a", 3);
    let four = reply(&first["rows"], "b", 4);
    for user in ["guest", "readonly", "yu"] {
        switch(&mut app, user)?;
        assert!(api(&mut app, three.clone()).is_err());
    }
    switch(&mut app, "weekend")?;
    for (i, mode) in [(1, "readonly"), (2, "denied"), (3, "offline")] {
        network(&mut app, i, mode)?;
    }
    let ok = api(&mut app, three)?;
    assert!(ok["received"].is_string());
    assert_eq!(ok["delivery"]["ack"], json!([true, false, false]));
    let partial = api(&mut app, four.clone())?;
    assert!(partial["received"].is_null());
    assert_eq!(
        partial["delivery"]["ack"],
        json!([true, false, false, false])
    );
    assert_eq!(partial["delivery"]["required"], 2);
    let pending = partial["delivery"]["id"].clone();
    let retry = json!({"action":"retry","actor":"weekend","id":pending});
    assert_eq!(partial["pending"][0]["id"], pending);
    assert_eq!(switch(&mut app, "yu")?["pending"], json!([]));
    assert!(api(&mut app, retry.clone()).is_err());
    drop(app);
    let mut app = Workbench::open(dir.path())?;
    assert_eq!(switch(&mut app, "weekend")?["pending"][0]["id"], pending);
    let done = api(&mut app, retry)?;
    assert_eq!(done["delivery"]["confirmed"], true);
    assert_eq!(done["pending"], json!([]));
    let reopened = api(&mut app, four)?;
    assert_eq!(reopened["received"], pending);
    let ordinal = partial["rows"][4]["ordinal"].as_u64().unwrap();
    assert_eq!(reopened["rows"][4]["ordinal"], ordinal);
    for url in readers(dir.path())? {
        let events = receive(&url)?;
        assert_eq!(
            events.iter().filter(|e| pending == e.id.to_hex()).count(),
            1
        );
    }
    Ok(())
}

#[test]
fn lost_receipts_and_new_posts() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut app = Workbench::open(dir.path())?;
    switch(&mut app, "weekend")?;
    for i in 0..4 {
        network(&mut app, i, "lost")?;
    }
    let request = json!({"action":"publish","actor":"weekend","operation":"a".repeat(32),
        "revision":5,"body":"第二条讨论 👀","mentions":[]});
    let pending = api(&mut app, request.clone())?;
    assert!(pending["received"].is_null());
    assert_eq!(
        pending["delivery"]["ack"],
        json!([false, false, false, false])
    );
    assert_eq!(pending["rows"].as_array().unwrap().len(), 4);
    let id = pending["delivery"]["id"].clone();
    drop(app);
    let mut app = Workbench::open(dir.path())?;
    let out = api(&mut app, request)?;
    assert_eq!(out["received"], id);
    assert_eq!(out["rows"][3]["root"], id);
    let response = api(
        &mut app,
        json!({"action":"reply","actor":"yu","root":id,"parent":id,
        "operation":"b".repeat(32),"revision":1,"body":"跟帖","mentions":[]}),
    )?;
    assert_eq!(response["rows"][4]["root"], id);
    assert_eq!(response["rows"][4]["parent"], id);
    for url in readers(dir.path())? {
        assert_eq!(receive(&url)?.len(), 5);
    }
    Ok(())
}

fn until(rx: &Receiver<String>, mut condition: impl FnMut(&Value) -> bool) -> Result<()> {
    let start = Instant::now();
    loop {
        let raw = rx.recv_timeout(Duration::from_secs(15).saturating_sub(start.elapsed()))?;
        let frame = serde_json::from_str(&raw)?;
        if condition(&frame) {
            return Ok(());
        }
    }
}

#[test]
fn after_eose_reconnect_and_release() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut app = Workbench::open(dir.path())?;
    let (tx, rx) = mpsc::channel();
    let reader = app.watch(move |m| tx.send(m).is_ok())?;
    let mut connected = HashSet::new();
    until(&rx, |m| {
        assert_eq!(m["state"], "online");
        assert_eq!(m["rows"].as_array().unwrap().len(), 3);
        connected.insert(m["source"].as_u64().unwrap());
        connected.len() == 4
    })?;
    for (count, people) in [(12, 2), (100, 4)] {
        let ack = api(&mut app, json!({"action":"sample","count":count}))?;
        assert_eq!(ack, json!({"sent":count}));
        let mut ids = [HashSet::new(), HashSet::new()];
        let mut authors = HashSet::new();
        let mut dates = HashSet::new();
        until(&rx, |m| {
            assert_eq!(m["state"], "live");
            let row = &m["rows"][0];
            let idx = m["source"].as_u64().unwrap() as usize;
            authors.insert(row["author"].to_string());
            dates.insert(row["timestamp"].as_u64().unwrap());
            ids[idx].insert((row["id"].to_string(), row["ordinal"].as_u64().unwrap()));
            ids[0].len() == count && ids[1].len() == count
        })?;
        assert_eq!(ids[0], ids[1]);
        assert_eq!(authors.len(), people);
        assert!(dates.len() < count);
    }
    for mode in ["offline", "auth", "denied"] {
        network(&mut app, 0, mode)?;
        until(&rx, |m| m["source"] == 0 && m["state"] == mode)?;
    }
    api(&mut app, json!({"action":"sample","count":1}))?;
    until(&rx, |m| m["source"] == 1 && m["state"] == "live")?;
    network(&mut app, 0, "online")?;
    until(&rx, |m| {
        m["source"] == 0 && m["state"] == "online" && m["rows"].as_array().unwrap().len() == 115
    })?;
    drop(reader);
    assert!(matches!(
        rx.try_recv(),
        Err(mpsc::TryRecvError::Disconnected)
    ));
    let all = api(&mut app, json!({"action":"read"}))?;
    assert_eq!(all["rows"].as_array().unwrap().len(), 116);
    Ok(())
}

#[test]
#[ignore = "Long-running real socket lifetime regression"]
fn repeated_subscriptions() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let mut app = Workbench::open(dir.path())?;
    let mut releases = 0;
    let mut reconnects = 0;
    for iteration in 0..100 {
        if iteration % 2 == 0 {
            network(&mut app, 0, "offline")?;
        }
        let (tx, rx) = mpsc::channel();
        let reader = app.watch(move |m| tx.send(m).is_ok())?;
        let mut ready = HashSet::new();
        until(&rx, |frame| {
            let source = frame["source"].as_u64().unwrap();
            let state = if iteration % 2 == 0 && source == 0 {
                "offline"
            } else {
                "online"
            };
            if frame["state"] == state {
                ready.insert(source);
            }
            ready.len() == 4
        })?;
        if iteration % 2 == 0 {
            network(&mut app, 0, "online")?;
            until(&rx, |frame| {
                frame["source"] == 0
                    && frame["state"] == "online"
                    && frame["rows"].as_array().unwrap().len() == 3
            })?;
            reconnects += 1;
        }
        drop(reader);
        while rx.try_recv().is_ok() {}
        assert!(matches!(
            rx.try_recv(),
            Err(mpsc::TryRecvError::Disconnected)
        ));
        releases += 1;
    }
    assert_eq!((releases, reconnects), (100, 50));
    println!("readers released={releases}; reconnected={reconnects}");
    Ok(())
}
