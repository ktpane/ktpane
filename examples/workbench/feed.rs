// The relay takes no web-provided directory, key material or arbitrary event.
use std::sync::Mutex;
use tauri::Manager;

struct Reader {
    owner: String,
    generation: i32,
    _stream: fieldnotes_relay::Watch,
}
static LOCAL: Mutex<Option<fieldnotes_relay::Workbench>> = Mutex::new(None);
static READER: Mutex<Option<Reader>> = Mutex::new(None);

fn with_workbench<R: tauri::Runtime, T>(
    app: tauri::AppHandle<R>,
    f: impl FnOnce(&mut fieldnotes_relay::Workbench) -> Result<T, String>,
) -> Result<T, String> {
    let root = app
        .path()
        .app_local_data_dir()
        .map_err(|_| "本机存储不可用")?;
    let mut local = LOCAL.lock().map_err(|_| "中继不可用")?;
    if local.is_none() {
        *local = Some(
            fieldnotes_relay::Workbench::open(&root.join("fieldnotes-local-v1"))
                .map_err(|_| "本机中继启动失败，请确认没有其他实例占用")?,
        );
    }
    f(local.as_mut().ok_or("中继未启动")?)
}

#[tauri::command]
pub async fn feed_relay<R: tauri::Runtime>(
    app: tauri::AppHandle<R>,
    payload: String,
) -> Result<String, String> {
    tauri::async_runtime::spawn_blocking(move || {
        with_workbench(app, |local| {
            local
                .dispatch(&payload)
                .map_err(|_| String::from("中继未确认，请检查目标和本地存储后重试"))
        })
    })
    .await
    .map_err(|_| "中继线程异常")?
}

#[tauri::command]
pub async fn feed_watch<R: tauri::Runtime>(
    app: tauri::AppHandle<R>,
    owner: String,
    generation: i32,
    payload: String,
    channel: tauri::ipc::Channel<String>,
) -> Result<(), String> {
    if owner.len() != 32
        || !owner.bytes().all(|b| b.is_ascii_hexdigit())
        || generation < 0
        || !payload.is_empty()
    {
        return Err("订阅参数错误".into());
    }
    tauri::async_runtime::spawn_blocking(move || {
        with_workbench(app, |local| {
            let mut slot = READER.lock().map_err(|_| "中继订阅不可用")?;
            if slot
                .as_ref()
                .is_some_and(|r| r.owner == owner && r.generation >= generation)
            {
                return Err("已过期的中继订阅".into());
            }
            let stream = local
                .watch(move |event| channel.send(event).is_ok())
                .map_err(|_| "中继订阅失败")?;
            *slot = Some(Reader {
                owner,
                generation,
                _stream: stream,
            });
            Ok(())
        })
    })
    .await
    .map_err(|_| "中继线程异常")?
}

#[tauri::command]
pub async fn feed_unwatch(owner: String, generation: i32) -> Result<(), String> {
    tauri::async_runtime::spawn_blocking(move || {
        let detached = {
            let mut slot = READER.lock().map_err(|_| "中继订阅不可用")?;
            if slot
                .as_ref()
                .is_some_and(|r| r.owner == owner && r.generation == generation)
            {
                slot.take()
            } else {
                None
            }
        };
        drop(detached);
        Ok(())
    })
    .await
    .map_err(|_| "中继线程异常")?
}

fn external_target(url: &str) -> Result<tauri::Url, String> {
    let invalid = || String::from("不支持的外部地址");
    if url.len() > 2048
        || url
            .chars()
            .any(|c| c.is_control() || c.is_whitespace() || c == '\\')
        || !url
            .get(..8)
            .is_some_and(|s| s.eq_ignore_ascii_case("https://"))
    {
        return Err(invalid());
    }
    let authority = url[8..].split(['/', '?', '#']).next().unwrap_or_default();
    let parsed = tauri::Url::parse(url).map_err(|_| invalid())?;
    if authority.is_empty()
        || authority.contains('@')
        || parsed.port().is_some()
        || parsed.domain().is_none_or(|host| {
            let Some((_, suffix)) = host.rsplit_once('.') else {
                return true;
            };
            suffix.len() < 2
                || !suffix.bytes().all(|c| c.is_ascii_alphabetic())
                || !host
                    .bytes()
                    .all(|c| c.is_ascii_alphanumeric() || matches!(c, b'.' | b'-'))
                || matches!(
                    suffix,
                    "local"
                        | "localhost"
                        | "internal"
                        | "lan"
                        | "invalid"
                        | "test"
                        | "home"
                        | "arpa"
                )
        })
    {
        return Err(invalid());
    }
    Ok(parsed)
}

#[tauri::command]
pub async fn feed_open_url(url: String) -> Result<(), String> {
    let target = external_target(&url)?;
    tauri::async_runtime::spawn_blocking(move || open::that(target.as_str()))
        .await
        .map_err(|_| "浏览器启动失败".to_string())?
        .map_err(|_| "无法打开链接".to_string())
}

#[cfg(test)]
mod link_tests {
    use super::external_target;

    #[test]
    fn only_web_links_without_credentials_can_leave_the_window() {
        let ok = "https://example.org/articles/1?q=blue#photo";
        assert_eq!(external_target(ok).unwrap().as_str(), ok);
        for invalid in [
            "file:///tmp/a",
            "http://example.org",
            "https://localhost",
            "https://user@example.org",
            "https:///example.org",
            "https://example.org:9090",
            "https://127.0.0.1",
            "https://example.org/with space",
            "https://[::1]/",
            "https://printer.local",
            "https://example.org/\n",
            "https://a.internal",
        ] {
            assert!(external_target(invalid).is_err(), "{invalid}");
        }
    }
}
