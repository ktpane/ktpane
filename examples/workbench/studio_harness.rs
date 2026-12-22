//! Private adapter for the installed dsh SDK. Every run has a journal entry
//! before dispatch. Reopening the app or reusing a message never dispatches it.
use super::{provider::Peer, store};
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use std::{
    collections::BTreeMap,
    fs::{File, TryLockError},
    io::{BufRead, BufReader, Read, Write},
    path::{Path, PathBuf},
    process::{Child, Command, Stdio},
    sync::{Arc, Mutex, mpsc},
    thread,
    time::{Duration, Instant},
};

type Result<T> = std::result::Result<T, &'static str>;
const BINARY: &str = "/Applications/DeepSeek Harness.app/Contents/Resources/runtime/cli/bin/dsh";
const LIMIT: u64 = 8 * 1024 * 1024;
const TIMEOUT: Duration = Duration::from_secs(30);

#[derive(Clone, Debug, Deserialize, Serialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct Run {
    pub sequence: usize,
    pub message_id: String,
    pub session: String,
    pub revision: u32,
    pub stage: String,
    pub issue: String,
    pub remote_id: String,
    pub model: String,
    pub policy: String,
    pub requests: usize,
    pub history: usize,
    pub matched: bool,
    pub resumed: bool,
    pub running: bool,
    pub idle: bool,
    pub early: usize,
    pub events: Vec<Event>,
    pub gap: Option<u64>,
    #[serde(default)]
    pub previous_seq: Option<u64>,
    pub answer: String,
}

#[derive(Clone, Debug, Deserialize, Serialize)]
pub struct Event {
    pub seq: u64,
    pub kind: String,
}

impl Run {
    fn new(row: &store::Receipt) -> Self {
        Self {
            sequence: row.sequence,
            message_id: row.request.message_id.clone(),
            session: row.request.session.clone(),
            revision: 0,
            stage: "starting".into(),
            issue: String::new(),
            remote_id: String::new(),
            model: String::new(),
            policy: String::new(),
            requests: 0,
            history: 0,
            matched: false,
            resumed: false,
            running: false,
            idle: false,
            early: 0,
            events: vec![],
            gap: None,
            previous_seq: None,
            answer: String::new(),
        }
    }
    fn terminal(&self) -> bool {
        matches!(self.stage.as_str(), "completed" | "failed" | "unknown")
    }
    fn publish(&mut self, path: &Path, notify: &impl Fn(&Run)) -> Result<()> {
        self.revision += 1;
        let raw = serde_json::to_vec(self).map_err(|_| "storage")?;
        if raw.len() as u64 > LIMIT {
            return Err("full");
        }
        store::write_atomic(path, &raw, self.revision == 1)?;
        notify(self);
        Ok(())
    }
    fn interrupt(&mut self) {
        if !self.terminal() {
            self.stage = "unknown".into();
            self.issue = "interrupted".into();
            self.revision += 1;
        }
    }
}

fn load(row: &store::Receipt, path: &Path) -> Result<Option<Run>> {
    if !path.try_exists().map_err(|_| "storage")? {
        return Ok(None);
    }
    let run: Run =
        serde_json::from_slice(&store::bounded_read(path, LIMIT)?).map_err(|_| "corrupt")?;
    if run.message_id != row.request.message_id
        || run.sequence != row.sequence
        || run.session != row.request.session
        || run.events.len() > 2048
        || run.revision == 0
        || run.revision > 10000
        || !run.events.windows(2).all(|v| v[0].seq < v[1].seq)
    {
        return Err("corrupt");
    }
    Ok(Some(run))
}

fn log_path(dir: &Path, row: &store::Receipt) -> PathBuf {
    dir.join(format!("{}.json", row.request.message_id))
}

fn lock_file(dir: &Path, session: &str) -> Result<File> {
    File::options()
        .create(true)
        .read(true)
        .write(true)
        .truncate(false)
        .open(dir.join(format!("{session}.lock")))
        .map_err(|_| "storage")
}

pub fn runs(root: &Path) -> Result<Vec<Run>> {
    let mut runs = vec![];
    let dir = store::directory(root.join("runs"))?;
    let mut bytes = 0;
    for row in store::inbox(root)? {
        let path = log_path(&dir, &row);
        if let Ok(meta) = path.metadata() {
            bytes += meta.len();
            if bytes > LIMIT * 4 {
                return Err("full");
            }
        }
        if let Some(mut run) = load(&row, &path)? {
            if !run.terminal() {
                // A process that died cannot update its final status. Take a
                // second snapshot under the lock before declaring it unknown.
                let lock = lock_file(&dir, &run.session)?;
                match lock.try_lock() {
                    Ok(()) => {
                        run = load(&row, &path)?.ok_or("corrupt")?;
                        run.interrupt();
                    }
                    Err(TryLockError::WouldBlock) => (),
                    Err(_) => return Err("storage"),
                }
            }
            runs.push(run);
        }
    }
    Ok(runs)
}

pub fn start(root: &Path, sequence: usize, message_id: &str, notify: impl Fn(&Run)) -> Result<Run> {
    execute(
        root,
        sequence,
        message_id,
        Path::new(BINARY),
        TIMEOUT,
        notify,
    )
}

pub(super) fn execute(
    root: &Path,
    sequence: usize,
    message_id: &str,
    binary: &Path,
    timeout: Duration,
    notify: impl Fn(&Run),
) -> Result<Run> {
    let receipts = store::inbox(root)?;
    let row = receipts
        .iter()
        .find(|row| row.sequence == sequence && row.request.message_id == message_id)
        .ok_or("invalid")?;
    let dir = store::directory(root.join("runs"))?;
    let path = log_path(&dir, row);
    let lock = lock_file(&dir, &row.request.session)?;
    // One active writer per session, independent of other sessions.
    lock.try_lock().map_err(|_| "busy")?;
    if let Some(mut run) = load(row, &path)? {
        run.interrupt();
        return Ok(run);
    }
    let mut state = Run::new(row);
    for prev in receipts
        .iter()
        .rev()
        .filter(|r| r.request.session == state.session)
    {
        if let Some(run) = load(prev, &log_path(&dir, prev))? {
            if run.sequence > sequence {
                return Err("out-of-order");
            }
            if run.stage != "failed" {
                state.resumed = true;
                state.policy = run.policy;
                state.previous_seq = run.events.last().map(|e| e.seq);
                break;
            }
        }
    }
    state.publish(&path, &notify)?;
    let result = transact(&mut state, row, root, binary, timeout, &|state| {
        state.publish(&path, &notify)
    });
    match result {
        Ok(()) => state.stage = "completed".into(),
        Err(issue) => {
            // A protocol timeout or disconnection after dispatch is not a refusal.
            state.stage = if state.stage == "starting" {
                "failed"
            } else {
                "unknown"
            }
            .into();
            state.issue = issue.into();
        }
    }
    state.publish(&path, &notify)?;
    Ok(state)
}

type Managed = Arc<Mutex<Child>>;
static CHILDREN: Mutex<BTreeMap<u32, Managed>> = Mutex::new(BTreeMap::new());
static EXITING: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);

fn reap(child: &Managed) {
    if let Ok(mut child) = child.lock() {
        if !matches!(child.try_wait(), Ok(Some(_))) {
            let _ = child.kill();
            let _ = child.wait();
        }
    }
}

pub fn shutdown() {
    EXITING.store(true, std::sync::atomic::Ordering::Release);
    if let Ok(mut children) = CHILDREN.lock() {
        for child in std::mem::take(&mut *children).into_values() {
            reap(&child);
        }
    }
}

struct Sdk {
    input: mpsc::SyncSender<Value>,
    frames: mpsc::Receiver<Value>,
    child: Managed,
    pid: u32,
    deadline: Instant,
    request: u32,
}

impl Drop for Sdk {
    fn drop(&mut self) {
        reap(&self.child);
        if let Ok(mut all) = CHILDREN.lock() {
            all.remove(&self.pid);
        }
    }
}

impl Sdk {
    fn spawn(
        binary: &Path,
        dir: &Path,
        cwd: &Path,
        peer: &Peer,
        timeout: Duration,
    ) -> Result<Self> {
        let home = store::directory(dir.join("home"))?;
        let temp = store::directory(dir.join("tmp"))?;
        let dsh = store::directory(home.join("dsh"))?;
        let mut all = CHILDREN.lock().map_err(|_| "shutdown")?;
        if EXITING.load(std::sync::atomic::Ordering::Acquire) {
            return Err("shutdown");
        }
        // No PATH lookup, no inherited provider settings, no profile or proxy from the user.
        let mut process = Command::new(binary)
            .args(["--profile", "sdk"])
            .env_clear()
            .env("HOME", home)
            .env("DSH_HOME", dsh)
            .env("TMPDIR", temp)
            .env("PATH", "/usr/bin:/bin")
            .env("DEEPSEEK_BASE_URL", &peer.endpoint)
            .env("DEEPSEEK_API_KEY", &peer.token)
            .current_dir(cwd)
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::null())
            .spawn()
            .map_err(|_| "unavailable")?;
        let pid = process.id();
        let mut stdin = process.stdin.take().ok_or("pipe")?;
        let output = process.stdout.take().ok_or("pipe")?;
        let child = Arc::new(Mutex::new(process));
        all.insert(pid, child.clone());
        drop(all);
        // Writing a large prompt to a hung SDK must also observe the deadline.
        let (input, requests) = mpsc::sync_channel::<Value>(1);
        thread::spawn(move || {
            for frame in requests {
                if writeln!(stdin, "{frame}").is_err() {
                    break;
                }
            }
        });
        let (tx, frames) = mpsc::sync_channel(32);
        thread::spawn(move || {
            let mut reader = BufReader::new(output);
            loop {
                let mut line = Vec::new();
                let result = (&mut reader).take(LIMIT).read_until(b'\n', &mut line);
                if result.is_err() || line.last() != Some(&b'\n') {
                    break;
                }
                let Ok(frame) = serde_json::from_slice(&line) else {
                    break;
                };
                if tx.send(frame).is_err() {
                    break;
                }
            }
        });
        Ok(Self {
            input,
            frames,
            child,
            pid,
            deadline: Instant::now() + timeout,
            request: 0,
        })
    }

    fn call(
        &mut self,
        method: &str,
        params: Value,
        mut notify: impl FnMut(&Value) -> Result<()>,
    ) -> Result<Value> {
        self.request += 1;
        let mut frame = json!({"jsonrpc":"2.0","id":self.request,"method":method});
        if !params.is_null() {
            frame["params"] = params;
        }
        self.input.try_send(frame).map_err(|_| "disconnected")?;
        loop {
            let remaining = self
                .deadline
                .checked_duration_since(Instant::now())
                .ok_or("timeout")?;
            let msg = self.frames.recv_timeout(remaining).map_err(|e| match e {
                mpsc::RecvTimeoutError::Timeout => "timeout",
                _ => "disconnected",
            })?;
            if msg["jsonrpc"] != "2.0" {
                return Err("protocol");
            }
            if msg.get("method").is_some() {
                // No reverse approval or tool execution path exists in this fixture.
                if msg.get("id").is_some() {
                    return Err("reverse-request");
                }
                notify(&msg)?;
                continue;
            }
            if msg["id"] != self.request {
                return Err("protocol");
            }
            if msg.get("error").is_some() {
                return Err("rpc");
            }
            return msg.get("result").cloned().ok_or("protocol");
        }
    }

    fn finish(&mut self) -> Result<()> {
        self.call("shutdown", Value::Null, |_| Ok(()))?;
        while Instant::now() < self.deadline {
            if let Some(exit) = self
                .child
                .lock()
                .map_err(|_| "shutdown")?
                .try_wait()
                .map_err(|_| "shutdown")?
            {
                return if exit.success() {
                    Ok(())
                } else {
                    Err("shutdown")
                };
            }
            thread::sleep(Duration::from_millis(10));
        }
        Err("timeout")
    }
}

#[derive(Default)]
struct Observed {
    command_started: String,
    command_done: String,
    command_completed: String,
    turn_complete: bool,
}

fn string(value: &Value) -> Result<&str> {
    value.as_str().filter(|v| !v.is_empty()).ok_or("protocol")
}

impl Observed {
    fn accept(&mut self, msg: &Value, id: &str, run: &mut Run) -> Result<bool> {
        let p = &msg["params"];
        if p["sessionId"] != id {
            return Err("wrong-session");
        }
        match string(&msg["method"])? {
            "session.status" => match string(&p["status"])? {
                "running" => run.running = true,
                "idle" => run.idle = true,
                _ => return Err("status"),
            },
            "session.query.completed" => {
                if p["finishReason"] != "completed" {
                    return Err("command");
                }
                self.command_completed = string(&p["commandId"])?.into();
            }
            "session.event" => {
                let event = &p["event"];
                let seq = event["seq"].as_u64().ok_or("protocol")?;
                let kind = string(&event["type"])?;
                if let Some(previous) = run.events.last() {
                    if seq <= previous.seq {
                        if run.events.iter().any(|e| e.seq == seq && e.kind == kind) {
                            return Ok(false);
                        }
                        return Err("out-of-order");
                    }
                    if seq != previous.seq + 1 {
                        run.gap = Some(previous.seq + 1);
                        return Err("gap");
                    }
                } else if run.previous_seq.is_some_and(|last| seq <= last) {
                    return Err("out-of-order");
                } else if seq != 0 && !run.resumed {
                    run.gap = Some(0);
                    return Err("gap");
                }
                if run.events.len() >= 2048 || kind.len() > 128 || seq > i32::MAX as u64 {
                    return Err("overflow");
                }
                run.events.push(Event {
                    seq,
                    kind: kind.into(),
                });
                let data = &event["data"];
                match kind {
                    "sandbox/mode" => run.policy = string(&data["mode"])?.into(),
                    "command/run" => self.command_started = string(&data["commandId"])?.into(),
                    "command/done" => {
                        if data["kind"] != "success" {
                            return Err("command");
                        }
                        self.command_done = string(&data["commandId"])?.into();
                        run.answer = string(&data["text"])?.into();
                    }
                    "assistant/message" => {
                        for block in data["message"]["content"].as_array().ok_or("protocol")? {
                            if block["type"] == "text" {
                                run.answer.push_str(string(&block["text"])?);
                            }
                        }
                    }
                    "turn/end" => self.turn_complete = data["reason"]["kind"] == "completed",
                    _ => return Ok(seq == 0),
                }
            }
            _ => return Err("unexpected-event"),
        }
        Ok(true)
    }
}

fn transact(
    run: &mut Run,
    row: &store::Receipt,
    root: &Path,
    binary: &Path,
    timeout: Duration,
    publish: &impl Fn(&mut Run) -> Result<()>,
) -> Result<()> {
    let session = format!("studio-{}", row.request.session);
    let dir = store::directory(store::directory(root.join("sdk"))?.join(&session))?
        .canonicalize()
        .map_err(|_| "storage")?;
    let cwd = store::directory(dir.join("Notes"))?
        .canonicalize()
        .map_err(|_| "storage")?;
    let mut prompt = row.request.text.clone();
    for file in &row.files {
        prompt.push_str(&format!("\n\n[{}]\n{}", file.id, file.content));
    }
    let command = prompt.trim() == "/compact";
    let peer = Peer::listen(session.clone(), prompt.clone())?;
    let mut sdk = Sdk::spawn(binary, &dir, &cwd, &peer, timeout)?;
    let model = if row.request.model == "deepseek-pro" {
        "deepseek-v4-pro"
    } else {
        "deepseek-v4-flash"
    };
    let mut settings = json!({"cwd":cwd,"provider":"deepseek-official","model":model,
        "approvalRequests":true,"capabilities":{"userQuestions":true}});
    if row.request.model.ends_with(" High") {
        settings["reasoningEffort"] = json!("high");
    }
    let hello = sdk.call("initialize", settings, |_| Err("protocol"))?;
    if hello["serverInfo"]["name"] != "deepseek-harness-sdk-runtime"
        || hello["serverInfo"]["version"] != "0.0.1"
    {
        return Err("version");
    }
    let args = json!({"sessionId":session});
    let mut seen = Observed::default();
    if run.resumed {
        sdk.call("session/resume", args.clone(), |msg| {
            seen.accept(msg, &session, run).map(drop)
        })?;
    }
    let actual = sdk.call("session/working-directory/get", args.clone(), |msg| {
        seen.accept(msg, &session, run).map(drop)
    })?;
    if actual["cwd"] != json!(cwd) {
        return Err("workspace");
    }
    run.stage = "dispatching".into();
    publish(run)?;
    let result = (|| {
        // Only /compact is routed as a native command. All other input is literal text.
        let method = if command {
            "session/query"
        } else {
            "session/prompt"
        };
        let response = sdk.call(
            method,
            json!({"sessionId":session,"contentBlocks":[{"type":"text","text":prompt}]}),
            |msg| {
                if seen.accept(msg, &session, run)? {
                    publish(run)?;
                }
                Ok(())
            },
        )?;
        run.early = run.events.len();
        run.remote_id = string(if command {
            &response["execution"]["commandId"]
        } else {
            &response["messageId"]
        })?
        .into();
        run.stage = "accepted".into();
        publish(run)?;
        sdk.call("session/wait", args, |msg| {
            if seen.accept(msg, &session, run)? {
                publish(run)?;
            }
            Ok(())
        })?;
        if command {
            if seen.command_started != run.remote_id
                || seen.command_done != run.remote_id
                || seen.command_completed != run.remote_id
            {
                return Err("command");
            }
        } else if !run.running || !run.idle || !seen.turn_complete || run.answer.is_empty() {
            return Err("incomplete");
        }
        sdk.finish()
    })();
    let delivered = peer.evidence();
    run.requests = delivered.requests;
    run.matched = delivered.matched;
    run.history = delivered.history;
    run.model = delivered.model;
    result?;
    if !command && (!run.matched || run.requests != 1) {
        return Err("mismatch");
    }
    Ok(())
}
