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
