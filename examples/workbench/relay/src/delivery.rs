//! A retry sends the exact same signed event even after all readers went
//! offline. Persist the immutable event before the first network effect.
use super::{atomic_write, transport::Server, Result};
use nostr::prelude::{Event, PublicKey};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::fs::File;
use std::path::{Path, PathBuf};

#[derive(Serialize, Deserialize)]
struct Item {
    event: Event,
    targets: usize,
    ack: Vec<bool>,
}

fn required(count: usize) -> usize {
    count.div_ceil(3).min(4)
}

impl Item {
    fn confirmed(&self) -> bool {
        self.ack.iter().filter(|v| **v).count() >= required(self.targets)
    }
    fn summary(&self) -> Value {
        json!({"id":self.event.id,"ack":self.ack,"confirmed":self.confirmed(),"required":required(self.targets)})
    }
}

pub(super) struct Queue {
    path: PathBuf,
    items: Vec<Item>,
}

impl Queue {
    pub fn open(dir: &Path, owners: &[PublicKey], max: usize) -> Result<Self> {
        let path = dir.join("queue.json");
        let items: Vec<Item> = if path.try_exists()? {
            serde_json::from_reader(File::open(&path)?)?
        } else {
            vec![]
        };
        for item in &items {
            item.event.verify()?;
            if !owners.contains(&item.event.pubkey)
                || !(1..=max).contains(&item.targets)
                || item.ack.len() != item.targets
            {
                return Err("invalid outbox".into());
            }
        }
        Ok(Self { path, items })
    }

    pub fn pending(&self, actor: Option<PublicKey>) -> Vec<Value> {
        self.items
            .iter()
            .filter(|item| !item.confirmed() && Some(item.event.pubkey) == actor)
            .map(Item::summary)
            .collect()
    }
    pub fn stored(&self) -> impl Iterator<Item = &Event> {
        self.items.iter().map(|item| &item.event)
    }

    pub fn submit(&mut self, event: Event, targets: usize, servers: &[Server]) -> Result<Value> {
        let id = event.id.to_hex();
        if !self.items.iter().any(|it| it.event.id == event.id) {
            if self.items.len() >= 4 * super::transport::CAPACITY {
                return Err("outbox full".into());
            }
            self.items.push(Item {
                event: event.clone(),
                targets,
                ack: vec![false; targets],
            });
            if let Err(e) = atomic_write(&self.path, &self.items) {
                self.items.pop();
                return Err(e);
            }
        }
        self.retry(&id, event.pubkey, servers)
    }
    pub fn retry(&mut self, id: &str, actor: PublicKey, servers: &[Server]) -> Result<Value> {
        let idx = self
            .items
            .iter()
            .position(|it| it.event.id.to_hex() == id && it.event.pubkey == actor)
            .ok_or("unknown operation for actor")?;
        let item = &mut self.items[idx];
        if !item.confirmed() {
            for (confirmed, server) in item.ack.iter_mut().zip(servers) {
                if !*confirmed {
                    *confirmed = server.publish(&item.event).is_ok();
                }
            }
        }
        let status = item.summary();
        atomic_write(&self.path, &self.items)?;
        Ok(status)
    }
}

#[test]
fn thresholds() {
    for (count, expected) in [(1, 1), (3, 1), (4, 2), (13, 4)] {
        assert_eq!(required(count), expected);
    }
}
