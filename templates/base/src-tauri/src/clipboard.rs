use crate::desktop::{failed, DesktopError, Result};
use arboard::Clipboard;
use std::sync::Mutex;

const MAX_BYTES: usize = 8 * 1024 * 1024;

// Lazy so users who never enable or invoke the feature don't touch the
// system clipboard. Keep the owner alive for X11/Wayland while the app runs.
#[derive(Default)]
pub struct ClipboardState(Mutex<Option<Clipboard>>);

impl ClipboardState {
    fn with<T>(
        &self,
        operation: impl FnOnce(&mut Clipboard) -> std::result::Result<T, arboard::Error>,
    ) -> Result<T> {
        let mut owner = self
            .0
            .try_lock()
            .map_err(|_| failed("The clipboard is busy"))?;
        if owner.is_none() {
            *owner = Some(Clipboard::new().map_err(clipboard_error)?);
        }
        operation(owner.as_mut().expect("initialized clipboard")).map_err(clipboard_error)
    }
}

fn clipboard_error(error: arboard::Error) -> DesktopError {
    match error {
        arboard::Error::ContentNotAvailable => failed("No text on the clipboard"),
        arboard::Error::ClipboardOccupied => failed("The clipboard is busy"),
        _ => failed("Unable to access clipboard text"),
    }
}

fn validate_text(text: &str) -> Result<()> {
    if text.len() > MAX_BYTES || text.contains('\0') {
        return Err(failed(
            "Clipboard text must fit in 8 MiB and contain no NUL",
        ));
    }
    Ok(())
}

#[tauri::command]
pub fn ktpane_read_text(state: tauri::State<'_, ClipboardState>) -> Result<String> {
    let text = state.with(Clipboard::get_text)?;
    validate_text(&text)?;
    Ok(text)
}

#[tauri::command]
pub fn ktpane_write_text(state: tauri::State<'_, ClipboardState>, text: String) -> Result<()> {
    validate_text(&text)?;
    state.with(|clipboard| clipboard.set_text(text))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn validates_clipboard_text_without_reading_the_system_clipboard() {
        assert!(validate_text("英文\nline two 👋").is_ok());
        assert!(validate_text("first\0second").is_err());
        assert!(validate_text(&"a".repeat(MAX_BYTES + 1)).is_err());
    }

    #[test]
    fn clipboard_errors_exclude_backend_data() {
        let error = arboard::Error::Unknown {
            description: "private content".to_owned(),
        };
        assert!(!format!("{:?}", clipboard_error(error)).contains("private content"));
    }
}
