//! The mapping assigns presentation numbers once, even if another source
//! delivers a parent later. The canonical key is always the signed event ID.
use super::{atomic_write, project, replaceable, transport, Result, Row};
use nostr::prelude::{Event, Keys, PublicKey};
use serde_json::json;
use std::collections::HashMap;
use std::fs::File;
use std::path::{Path, PathBuf};
use std::sync::{
    atomic::{AtomicBool, Ordering},
    Arc, Mutex,
};
use std::thread::{self, JoinHandle};
use std::time::Duration;

pub(super) struct Index {
    path: PathBuf,
    ordinals: HashMap<String, usize>,
}

impl Index {
    pub fn open(dir: &Path, existing: &[Event]) -> Result<Self> {
        let path = dir.join("order.json");
        let ordinals: HashMap<String, usize> = if path.try_exists()? {
            serde_json::from_reader(File::open(&path)?)?
        } else {
            // Alpha.2 drafts used the position in relay A's append-only file.
            existing
                .iter()
                .enumerate()
                .map(|(i, e)| (e.id.to_hex(), i))
                .collect()
        };
        let mut positions: Vec<_> = ordinals.values().copied().collect();
        positions.sort_unstable();
        if !positions.into_iter().eq(0..ordinals.len()) {
            return Err("invalid event order".into());
        }
        atomic_write(&path, &ordinals)?;
        Ok(Self { path, ordinals })
    }

    pub fn rows(&mut self, events: &[Event], owners: &[PublicKey]) -> Result<Vec<Row>> {
        let mut rows = events
            .iter()
            .map(|e| project(e, owners))
            .collect::<Result<Vec<_>>>()?;
        let previous = self.ordinals.len();
        for row in &mut rows {
            let pos = self.ordinals.len();
            row.ordinal = *self.ordinals.entry(row.id.clone()).or_insert(pos);
        }
        if previous != self.ordinals.len() {
            if let Err(e) = atomic_write(&self.path, &self.ordinals) {
                self.ordinals.retain(|_, pos| *pos < previous);
                return Err(e);
            }
        }
        rows.sort_by_key(|row| row.ordinal);
        Ok(rows)
    }
}

#[derive(Default)]
pub struct Watch {
    stop: Arc<AtomicBool>,
    handles: Vec<JoinHandle<()>>,
}

impl Watch {
    pub(super) fn open(
        servers: &[transport::Server],
        index: Arc<Mutex<Index>>,
        owners: Vec<PublicKey>,
        actor: Option<(usize, Keys)>,
        send: impl Fn(String) -> bool + Send + Sync + 'static,
    ) -> Result<Self> {
        let mut watch = Self::default();
        let send = Arc::new(send);
        for (id, server) in servers.iter().enumerate() {
            let endpoint = server.endpoint.clone();
            let stop = watch.stop.clone();
            let send = send.clone();
            let index = index.clone();
            let owners = owners.clone();
            let actor = actor.clone();
            let worker = thread::Builder::new()
                .name(format!("relay-reader-{id}"))
                .spawn(move || {
                    let mut status = String::new();
                    let mut emit = |state: &str, events: Vec<Event>| -> Result<()> {
                        if stop.load(Ordering::Acquire) || (state == status && events.is_empty()) {
                            return Ok(());
                        }
                        let snapshot = replaceable::split(events);
                        let author = actor.as_ref().map(|(i, _)| *i);
                        let follows = snapshot.follows.follows(author, &owners);
                        let bookmarks = snapshot.bookmarks.bookmarks(author, &owners);
                        let mutes=snapshot.mutes.mutes(actor.as_ref().map(|(i,k)|(*i,k)), &owners)?;
                        let profiles = snapshot.profiles.rows(&owners)?;
                        let rows = index.lock().map_err(|_| "index")?.rows(&snapshot.notes, &owners)?;
                        if !send(
                            json!({"source":id,"state":state,"rows":rows,"profiles":profiles,"follows":follows,"bookmarks":bookmarks,"mutes":mutes})
                                .to_string(),
                        ) {
                            stop.store(true, Ordering::Release);
                        }
                        status = state.into();
                        Ok(())
                    };
                    while !stop.load(Ordering::Acquire) {
                        if transport::subscribe(&endpoint, &stop, &mut emit).is_err() {
                            let _ = emit("offline", vec![]);
                        }
                        for _ in 0..10 {
                            if stop.load(Ordering::Acquire) {
                                break;
                            }
                            thread::sleep(Duration::from_millis(80));
                        }
                    }
                })?;
            watch.handles.push(worker);
        }
        Ok(watch)
    }
}
impl Drop for Watch {
    fn drop(&mut self) {
        self.stop.store(true, Ordering::Release);
        for worker in self.handles.drain(..) {
            let _ = worker.join();
        }
    }
}
