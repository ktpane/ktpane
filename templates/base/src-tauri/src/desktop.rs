use serde::Serialize;
use std::{
    future::Future,
    io,
    sync::atomic::{AtomicBool, Ordering},
};

#[derive(Debug, Serialize)]
#[serde(tag = "status", rename_all = "camelCase")]
pub enum DesktopError {
    Cancelled,
    Denied,
    Failed { message: String },
}

pub type Result<T> = std::result::Result<T, DesktopError>;

pub fn failed(message: impl Into<String>) -> DesktopError {
    DesktopError::Failed {
        message: message.into(),
    }
}

impl From<io::Error> for DesktopError {
    fn from(error: io::Error) -> Self {
        match error.kind() {
            io::ErrorKind::PermissionDenied => Self::Denied,
            io::ErrorKind::InvalidData => failed("Expected a UTF-8 text file"),
            _ => failed(error.to_string()),
        }
    }
}

// A second direct IPC invocation must not stack native dialogs, even when
// several Compose actions race. Dropping the guard also handles cancellation.
static BUSY: AtomicBool = AtomicBool::new(false);
pub struct DialogGuard;

impl DialogGuard {
    pub fn acquire() -> Result<Self> {
        if BUSY.swap(true, Ordering::AcqRel) {
            return Err(failed("Another dialog is in progress"));
        }
        Ok(Self)
    }
}

impl Drop for DialogGuard {
    fn drop(&mut self) {
        BUSY.store(false, Ordering::Release);
    }
}

// AppKit must resolve the parent NSView and start its sheet on the main
// thread. Waiting for the user's decision and file I/O stay off that thread.
pub async fn present<F>(
    window: tauri::WebviewWindow,
    show: impl FnOnce(tauri::WebviewWindow) -> F + Send + 'static,
) -> Result<F::Output>
where
    F: Future + Send + 'static,
{
    let (sender, mut receiver) = tauri::async_runtime::channel(1);
    let parent = window.clone();
    window
        .run_on_main_thread(move || {
            let _ = sender.try_send(show(parent));
        })
        .map_err(|_| failed("Could not display the dialog"))?;
    let shown = receiver
        .recv()
        .await
        .ok_or_else(|| failed("The dialog could not start"))?;
    Ok(shown.await)
}
