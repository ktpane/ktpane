//! Local workbench commands. Desktop-only, restricted to the main window by the generated ACL.
#[path = "studio_store.rs"]
mod store;
use serde::Serialize;
use std::path::PathBuf;
use tauri::Manager;

fn directory(app: &tauri::AppHandle) -> Result<PathBuf, &'static str> {
    app.path()
        .app_local_data_dir()
        .map(|root| root.join("studio-v1"))
        .map_err(|_| "storage")
}

#[derive(Serialize)]
pub struct Ack {
    sequence: usize,
    duplicate: bool,
}

#[tauri::command]
pub async fn studio_submit(
    app: tauri::AppHandle,
    request: store::Submission,
    mode: String,
) -> Result<Ack, &'static str> {
    let root = directory(&app)?;
    tauri::async_runtime::spawn_blocking(move || {
        if !matches!(mode.as_str(), "normal" | "delay" | "refuse") {
            return Err("invalid");
        }
        let (sequence, duplicate) = store::accept(&root, request, mode == "refuse")?;
        if mode == "delay" {
            std::thread::sleep(std::time::Duration::from_secs(3));
        }
        Ok(Ack {
            sequence,
            duplicate,
        })
    })
    .await
    .map_err(|_| "storage")?
}

#[tauri::command]
pub async fn studio_inbox(app: tauri::AppHandle) -> Result<Vec<store::Receipt>, &'static str> {
    let root = directory(&app)?;
    tauri::async_runtime::spawn_blocking(move || store::inbox(&root))
        .await
        .map_err(|_| "storage")?
}

#[path = "studio_harness.rs"]
mod harness;
#[path = "studio_provider.rs"]
mod provider;

use std::sync::Mutex;
use tauri::ipc::Channel;

struct Watch {
    owner: String,
    generation: i32,
    channel: Channel<String>,
}

// The sample owns one main window and a single overview subscription across sessions.
static WATCH: Mutex<Option<Watch>> = Mutex::new(None);

pub fn shutdown() {
    harness::shutdown();
    if let Ok(mut watch) = WATCH.lock() {
        watch.take();
    }
}

#[tauri::command]
pub fn studio_watch(
    owner: String,
    generation: i32,
    channel: Channel<String>,
    payload: String,
) -> Result<(), &'static str> {
    if owner != "studio" || generation < 0 || !payload.is_empty() {
        return Err("invalid");
    }
    *WATCH.lock().map_err(|_| "watch")? = Some(Watch {
        owner,
        generation,
        channel,
    });
    Ok(())
}

#[tauri::command]
pub fn studio_unwatch(owner: String, generation: i32) -> Result<(), &'static str> {
    let mut watch = WATCH.lock().map_err(|_| "watch")?;
    if watch
        .as_ref()
        .is_some_and(|w| w.owner == owner && w.generation == generation)
    {
        watch.take();
    }
    Ok(())
}

fn publish(run: &harness::Run) {
    if let (Ok(data), Ok(mut watch)) = (serde_json::to_string(run), WATCH.lock()) {
        if watch
            .as_ref()
            .is_some_and(|w| w.channel.send(data).is_err())
        {
            watch.take();
        }
    }
}

#[tauri::command]
pub async fn studio_runs(app: tauri::AppHandle) -> Result<Vec<harness::Run>, &'static str> {
    let root = directory(&app)?;
    tauri::async_runtime::spawn_blocking(move || harness::runs(&root))
        .await
        .map_err(|_| "storage")?
}

#[tauri::command]
pub async fn studio_start(
    app: tauri::AppHandle,
    sequence: usize,
    message_id: String,
) -> Result<harness::Run, &'static str> {
    let root = directory(&app)?;
    tauri::async_runtime::spawn_blocking(move || {
        harness::start(&root, sequence, &message_id, publish)
    })
    .await
    .map_err(|_| "storage")?
}
