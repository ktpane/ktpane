//! Independent read-only observer. Reads the socket address, never the
//! database, the editor, the host IPC, or signing material. No external URLs.
use fieldnotes_relay::{receive, Result};
use std::{fs::File, path::PathBuf};

fn main() -> Result<()> {
    let path = PathBuf::from(
        std::env::args_os()
            .nth(1)
            .ok_or("expected a reader.json path")?,
    );
    let url: String = serde_json::from_reader(File::open(path)?)?;
    let events = receive(&url)?;
    println!("{} verified signed events", events.len());
    for e in events {
        let mut root = None;
        let mut reply = None;
        let mut mentions = vec![];
        for tag in e.tags.iter().map(|t| t.as_slice()) {
            match tag {
                [k, v, _, mark, ..] if k == "e" && mark == "root" => root = Some(v),
                [k, v, _, mark, ..] if k == "e" && mark == "reply" => reply = Some(v),
                [k, _, v] if k == "fieldnotes-ref" => mentions.push(v),
                _ => {}
            }
        }
        println!(
            "{}",
            serde_json::json!({"id":e.id,"author":e.pubkey,"root":root,"reply":reply,
            "mentioned":mentions,"wire_bytes":e.content.len()})
        );
    }
    Ok(())
}
