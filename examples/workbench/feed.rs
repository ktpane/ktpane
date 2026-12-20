// No web-provided directory, key material, URL, arbitrary event or shell.
use std::sync::Mutex;
use tauri::Manager;

#[tauri::command]
pub async fn feed_relay<R: tauri::Runtime>(
    app: tauri::AppHandle<R>,
    payload: String,
) -> Result<String, String> {
    static LOCAL: Mutex<Option<fieldnotes_relay::Workbench>> = Mutex::new(None);
    let root = app
        .path()
        .app_local_data_dir()
        .map_err(|_| "本机存储不可用")?;
    tauri::async_runtime::spawn_blocking(move || {
        let mut local = LOCAL.lock().map_err(|_| "中继不可用")?;
        if local.is_none() {
            *local = Some(
                fieldnotes_relay::Workbench::open(&root.join("fieldnotes-local-v1"))
                    .map_err(|_| "本机中继启动失败，请确认没有其他实例占用")?,
            );
        }
        local
            .as_mut()
            .ok_or("中继未启动")?
            .dispatch(&payload)
            .map_err(|_| String::from("中继未确认，请检查目标和本地存储后重试"))
    })
    .await
    .map_err(|_| "中继线程异常")?
}
