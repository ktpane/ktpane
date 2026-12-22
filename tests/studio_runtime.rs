//! Exercises the private host without Tauri, using precisely the application modules.
#[path = "../examples/workbench/studio_harness.rs"]
mod harness;
#[path = "../examples/workbench/studio_provider.rs"]
mod provider;
#[path = "../examples/workbench/studio_store.rs"]
mod store;

use serde_json::json;
use std::path::Path;

fn accept(root: &Path, session: &str, index: usize, text: &str, model: &str) -> String {
    let id = format!("{index:032x}");
    let refs = if text.starts_with("@Shared") {
        json!([{"source":"file","start":0,"id":"Shared/Notes.kt","text":"@Shared/Notes.kt"}])
    } else {
        json!([])
    };
    let request=serde_json::from_value(json!({"messageId":id,"workspace":"Notes","session":session,
        "revision":1,"model":model,"permission":"view","text":text,"selection":[0,0],"references":refs})).unwrap();
    assert_eq!(store::accept(root, request, false), Ok((index, false)));
    id
}

#[test]
#[ignore = "Requires the installed macOS DeepSeek Harness. No online provider."]
fn studio_desktop_sdk() {
    let base = tempfile::tempdir().unwrap();
    let root = base.path().canonicalize().unwrap();
    let a = accept(
        &root,
        "notes",
        1,
        "@Shared/Notes.kt 你好 👩🏽‍💻",
        "deepseek-pro",
    );
    let b = accept(&root, "docs", 2, "/compact", "deepseek-flash High");
    assert!(harness::start(&root, 1, &b, |_| panic!()).is_err());
    std::thread::scope(|scope| {
        let first = scope.spawn(|| harness::start(&root, 1, &a, |_| {}).unwrap());
        let second = scope.spawn(|| harness::start(&root, 2, &b, |_| {}).unwrap());
        let one = first.join().unwrap();
        let two = second.join().unwrap();
        eprintln!("A: {:?}\nB: {:?}", one, two);
        assert_eq!(one.stage, "completed");
        assert_eq!(one.model, "deepseek-v4-pro");
        assert_eq!(one.events[0].seq, 0);
        assert!(
            one.events
                .windows(2)
                .all(|pair| pair[1].seq == pair[0].seq + 1)
        );
        assert!(one.running && one.idle && one.matched && one.requests == 1);
        assert!(
            one.answer.contains("你好 👩🏽‍💻")
                && one.answer.contains("Shared note")
                && !one.answer.contains("App note")
        );
        assert_eq!(two.stage, "completed");
        assert!(two.early >= 2 && two.requests == 0);
        assert!(
            two.events
                .iter()
                .take(two.early)
                .any(|event| event.kind == "command/done")
        );
    });
    let c = accept(&root, "notes", 3, "第二问", "deepseek-flash");
    let second = harness::start(&root, 3, &c, |_| {}).unwrap();
    eprintln!("A2: {:?}", second);
    assert_eq!(second.stage, "completed");
    assert!(second.resumed && second.history > 1 && second.matched);
    let all = harness::runs(&root).unwrap();
    assert_eq!(all.len(), 3);
    assert!(all[0].answer.contains("Shared note"));
    let replay = harness::start(&root, 1, &a, |_| panic!("duplicate dispatch")).unwrap();
    assert_eq!(replay.remote_id, all[0].remote_id);
    let log = root.join(format!("runs/{c}.json"));
    let mut v: serde_json::Value = serde_json::from_slice(&std::fs::read(&log).unwrap()).unwrap();
    v["stage"] = json!("accepted");
    std::fs::write(&log, serde_json::to_vec(&v).unwrap()).unwrap();
    assert_eq!(harness::runs(&root).unwrap()[2].stage, "unknown");
    assert_eq!(
        harness::start(&root, 3, &c, |_| panic!("unexpected redispatch"))
            .unwrap()
            .stage,
        "unknown"
    );
}

#[cfg(unix)]
#[test]
fn rejects_broken_peers_and_never_reissues_uncertain_runs() {
    use std::{fs, os::unix::fs::PermissionsExt, time::Duration};
    let script = r#"#!/bin/sh
read -r line
printf '{"jsonrpc":"2.0","id":1,"result":{"serverInfo":{"name":"deepseek-harness-sdk-runtime","version":"0.0.1"}}}\n'
read -r line
printf '{"jsonrpc":"2.0","id":2,"result":{"cwd":"%s"}}\n' "$PWD"
read -r line
printf '{"jsonrpc":"2.0","id":3,"result":{"messageId":"peer-id"}}\n'
read -r line
"#;
    let event = |seq: i32, session: &str, kind: &str| {
        format!(
            "printf '%s\\n' '{}'\n",
            json!({"jsonrpc":"2.0","method":"session.event","params":{"sessionId":session,
            "event":{"seq":seq,"type":kind,"data":{}}}})
        )
    };
    let first = event(0, "studio-notes", "turn/start");
    let cases = [
        ("version", script.replace("0.0.1", "0.0.5"), "failed"),
        ("workspace", script.replace("$PWD", "/"), "failed"),
        ("timeout", format!("{script}exec sleep 5\n"), "unknown"),
        ("disconnected", script.to_string(), "unknown"),
        (
            "reverse-request",
            format!(
                "{script}printf '%s\\n' '{{\"jsonrpc\":\"2.0\",\"id\":78,\"method\":\"approval/request\"}}'\n"
            ),
            "unknown",
        ),
        (
            "gap",
            format!("{script}{}", event(1, "studio-notes", "turn/start")),
            "unknown",
        ),
        (
            "gap",
            format!(
                "{script}{first}{first}{}",
                event(2, "studio-notes", "step/start")
            ),
            "unknown",
        ),
        (
            "wrong-session",
            format!("{script}{}", event(0, "studio-docs", "turn/start")),
            "unknown",
        ),
        (
            "out-of-order",
            format!("{script}{first}{}", event(0, "studio-notes", "step/start")),
            "unknown",
        ),
    ];
    for (issue, body, stage) in cases {
        let base = tempfile::tempdir().unwrap();
        let root = base.path().canonicalize().unwrap();
        let peer = root.join("peer");
        fs::write(&peer, body).unwrap();
        fs::set_permissions(&peer, fs::Permissions::from_mode(0o700)).unwrap();
        let id = accept(&root, "notes", 1, "hi", "deepseek-flash");
        let deadline = if issue == "timeout" {
            Duration::from_millis(500)
        } else {
            Duration::from_secs(2)
        };
        let run = harness::execute(&root, 1, &id, &peer, deadline, |_| {}).unwrap();
        assert_eq!(run.issue, issue);
        assert_eq!(run.stage, stage);
        if issue == "gap" {
            assert_eq!(run.gap, Some(run.events.len() as u64));
        }
        let duplicate = harness::execute(&root, 1, &id, &peer, deadline, |_| {
            panic!("duplicate dispatch")
        })
        .unwrap();
        assert_eq!(duplicate.revision, run.revision);
        fs::write(root.join(format!("runs/{id}.json")), b"{").unwrap();
        assert!(harness::runs(&root).is_err());
        assert!(harness::execute(&root, 1, &id, &peer, deadline, |_| panic!()).is_err());
    }
}

#[test]
#[ignore = "50 isolated macOS dsh reconnects. No online provider."]
fn studio_resume_stress() {
    use std::{process::Command, time::Instant};
    let base = tempfile::tempdir().unwrap();
    let root = base.path().canonicalize().unwrap();
    let mut elapsed = Vec::new();
    let mut cursors = [None; 2];
    let mut commands = std::collections::HashSet::new();
    let mut seen = 0;
    for n in 0..52 {
        let session = if n % 2 == 0 { "notes" } else { "docs" };
        let id = accept(&root, session, n + 1, "/compact", "deepseek-flash");
        let before = Instant::now();
        let result = harness::start(&root, n + 1, &id, |_| {}).unwrap();
        assert_eq!(result.stage, "completed", "{n} {:?}", result);
        assert_eq!(result.session, session);
        assert_eq!(result.requests, 0);
        assert_eq!(result.previous_seq, cursors[n % 2]);
        assert_eq!(result.resumed, n >= 2);
        assert!(result.early >= 2);
        assert!(commands.insert(result.remote_id));
        if result.resumed {
            elapsed.push(before.elapsed().as_millis());
        }
        cursors[n % 2] = result.events.last().map(|event| event.seq);
        seen += result.events.len();
        // The wrapper uses exec, so any unreaped dsh would still be a direct child.
        let listing = Command::new("/bin/ps")
            .args(["-axo", "ppid=,comm="])
            .output()
            .unwrap();
        assert!(listing.status.success());
        for line in String::from_utf8_lossy(&listing.stdout).lines() {
            if line.split_whitespace().next() == Some(&std::process::id().to_string()) {
                assert!(!line.contains("DeepSeek Harness") && !line.contains("/dsh"));
            }
        }
    }
    assert_eq!(harness::runs(&root).unwrap().len(), 52);
    elapsed.sort();
    eprintln!(
        "2 firsts, 50 resumes · events {seen} · duration ms median {} P95 {} max {} · 0 surviving children",
        elapsed[24], elapsed[47], elapsed[49]
    );
}

#[cfg(unix)]
#[test]
fn shutdown_while_awaiting_a_reply() {
    // Limit the process-global shutdown signal to this one harness.
    if std::env::var_os("KTPANE_ISOLATED_SHUTDOWN").is_none() {
        let status = std::process::Command::new(std::env::current_exe().unwrap())
            .env("KTPANE_ISOLATED_SHUTDOWN", "1")
            .args(["--exact", "shutdown_while_awaiting_a_reply"])
            .status()
            .unwrap();
        assert!(status.success());
        return;
    }
    use std::{
        fs,
        os::unix::fs::PermissionsExt,
        time::{Duration, Instant},
    };
    let base = tempfile::tempdir().unwrap();
    let root = base.path().canonicalize().unwrap();
    let id = accept(&root, "notes", 1, "hello", "deepseek-flash");
    let peer = root.join("peer");
    fs::write(
        &peer,
        "#!/bin/sh\nread -r line\necho $$ > owner\nexec sleep 10\n",
    )
    .unwrap();
    fs::set_permissions(&peer, fs::Permissions::from_mode(0o700)).unwrap();
    let before = Instant::now();
    std::thread::scope(|scope| {
        let task = scope.spawn(|| {
            harness::execute(&root, 1, &id, &peer, Duration::from_secs(8), |_| {}).unwrap()
        });
        let marker = root.join("sdk/studio-notes/Notes/owner");
        while !marker.exists() && before.elapsed() < Duration::from_secs(3) {
            std::thread::sleep(Duration::from_millis(20));
        }
        assert!(marker.exists());
        harness::shutdown();
        let run = task.join().unwrap();
        assert_eq!(run.issue, "disconnected");
        assert_eq!(run.stage, "failed");
        assert!(before.elapsed() < Duration::from_secs(5));
    });
}
