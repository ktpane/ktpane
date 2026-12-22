//! Deterministic Messages peer for the desktop workbench. Never forwards a request.
//! The answer is derived from what dsh delivered, not the Studio inbox.
use serde_json::{Value, json};
use std::{
    io::{BufRead, BufReader, Read, Write},
    net::{TcpListener, TcpStream},
    sync::{
        Arc, Mutex,
        atomic::{AtomicBool, Ordering},
    },
    thread,
    time::Duration,
};

#[derive(Clone, Default)]
pub struct Delivery {
    pub requests: usize,
    pub model: String,
    pub matched: bool,
    pub history: usize,
}

pub struct Peer {
    pub endpoint: String,
    pub token: String,
    delivered: Arc<Mutex<Delivery>>,
    stop: Arc<AtomicBool>,
    worker: Option<thread::JoinHandle<()>>,
}

impl Drop for Peer {
    fn drop(&mut self) {
        self.stop.store(true, Ordering::Release);
        if let Some(worker) = self.worker.take() {
            let _ = worker.join();
        }
    }
}

impl Peer {
    pub fn listen(session: String, expected: String) -> Result<Self, &'static str> {
        let listener = TcpListener::bind(("127.0.0.1", 0)).map_err(|_| "loopback")?;
        listener.set_nonblocking(true).map_err(|_| "loopback")?;
        let endpoint = format!("http://{}", listener.local_addr().map_err(|_| "loopback")?);
        // The temporary filename contains a random suffix, never a user credential.
        let nonce = tempfile::Builder::new()
            .prefix("fixture-")
            .rand_bytes(32)
            .tempfile()
            .map_err(|_| "loopback")?;
        let token = nonce
            .path()
            .file_name()
            .unwrap()
            .to_string_lossy()
            .into_owned();
        let delivered = Arc::new(Mutex::new(Delivery::default()));
        let stop = Arc::new(AtomicBool::new(false));
        let (halt, evidence, key) = (stop.clone(), delivered.clone(), token.clone());
        let worker = thread::spawn(move || {
            while !halt.load(Ordering::Acquire) {
                match listener.accept() {
                    Ok((socket, _)) => {
                        let _ = respond(socket, &session, &key, &expected, &evidence);
                    }
                    Err(e) if e.kind() == std::io::ErrorKind::WouldBlock => {
                        thread::sleep(Duration::from_millis(8))
                    }
                    Err(_) => break,
                }
            }
        });
        Ok(Self {
            endpoint,
            token,
            delivered,
            stop,
            worker: Some(worker),
        })
    }

    pub fn evidence(&self) -> Delivery {
        self.delivered.lock().unwrap().clone()
    }
}

fn respond(
    mut socket: TcpStream,
    session: &str,
    key: &str,
    expected: &str,
    evidence: &Mutex<Delivery>,
) -> std::io::Result<()> {
    // Darwin may inherit O_NONBLOCK from the listener. The bounded header/body
    // reader needs blocking reads or a split TCP write can abort a valid request.
    socket.set_nonblocking(false)?;
    socket.set_read_timeout(Some(Duration::from_secs(1)))?;
    socket.set_write_timeout(Some(Duration::from_secs(1)))?;
    let mut reader = BufReader::new(&socket);
    let mut row = String::new();
    let mut length = 0;
    let mut authed = false;
    let mut owner = false;
    let mut compact = false;
    let mut headers = (&mut reader).take(16 * 1024);
    headers.read_line(&mut row)?;
    if row.trim() != "POST /v1/messages HTTP/1.1" {
        return Ok(());
    }
    loop {
        row.clear();
        if headers.read_line(&mut row)? == 0 {
            return Ok(());
        }
        if row == "\r\n" {
            break;
        }
        if let Some((name, value)) = row.trim().split_once(':') {
            let value = value.trim();
            match name.to_ascii_lowercase().as_str() {
                "content-length" => length = value.parse::<usize>().unwrap_or(0),
                "x-api-key" => authed = value == key,
                "x-deepseek-harness-session-id" => owner = value == session,
                "x-deepseek-harness-compact" => compact = true,
                _ => (),
            }
        }
    }
    if !(authed && owner && (1..=4 * 1024 * 1024).contains(&length)) {
        return Ok(());
    }
    let mut body = vec![0; length];
    reader.read_exact(&mut body)?;
    let payload: Value = serde_json::from_slice(&body)?;
    let Some(messages) = payload["messages"].as_array() else {
        return Ok(());
    };
    let texts = messages
        .last()
        .and_then(|m| m["content"].as_array())
        .map(|parts| {
            parts
                .iter()
                .filter_map(|row| row["text"].as_str())
                .collect::<Vec<_>>()
        })
        .unwrap_or_default();
    let matched = texts.iter().find(|s| s.trim() == expected.trim()).copied();
    let model = payload["model"].as_str().unwrap_or_default();
    {
        let mut info = evidence.lock().unwrap();
        info.requests += 1;
        info.matched = matched.is_some();
        info.model = model.to_owned();
        info.history = messages.len();
    }
    let response = if compact {
        "Studio compact · 本机回环提供方已收到上下文压缩请求。".to_owned()
    } else if let Some(text) = matched {
        let snippet: String = text.chars().take(2000).collect();
        let clipped = if snippet.len() < text.len() {
            "\n…"
        } else {
            ""
        };
        format!(
            "**本机回环已收到**  ·  {} 字节\n\n```text\n{}{}\n```",
            text.len(),
            snippet.replace("```", "``\u{200b}`"),
            clipped
        )
    } else {
        "收到的内容与请求快照不符。".to_string()
    };
    write!(
        socket,
        "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n"
    )?;
    for event in [
        json!({"type":"message_start","message":{"id":"studio-local","model":model,"usage":{"input_tokens":8,"output_tokens":0}}}),
        json!({"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}),
        json!({"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":response}}),
        json!({"type":"content_block_stop","index":0}),
        json!({"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":4}}),
        json!({"type":"message_stop"}),
    ] {
        write!(
            socket,
            "event: {}\ndata: {event}\n\n",
            event["type"].as_str().unwrap()
        )?;
    }
    socket.flush()
}
