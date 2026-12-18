use crate::desktop::{failed, present, DesktopError, DialogGuard, Result};
use rfd::{AsyncMessageDialog, MessageButtons, MessageDialogResult};

fn validate(title: &str, message: &str) -> Result<()> {
    if title.len() > 512 || title.chars().any(char::is_control) {
        return Err(failed(
            "Dialog titles must fit in 512 bytes and contain no control characters",
        ));
    }
    if message.len() > 64 * 1024 || message.contains('\0') {
        return Err(failed(
            "Dialog messages must fit in 64 KiB and contain no NUL",
        ));
    }
    Ok(())
}

async fn show(
    window: tauri::WebviewWindow,
    title: String,
    message: String,
    buttons: MessageButtons,
) -> Result<MessageDialogResult> {
    validate(&title, &message)?;
    let _guard = DialogGuard::acquire()?;
    present(window, |parent| {
        AsyncMessageDialog::new()
            .set_parent(&parent)
            .set_title(title)
            .set_description(message)
            .set_buttons(buttons)
            .show()
    })
    .await
}

#[tauri::command]
pub async fn ktpane_message(
    window: tauri::WebviewWindow,
    title: String,
    message: String,
) -> Result<()> {
    match show(window, title, message, MessageButtons::Ok).await? {
        MessageDialogResult::Ok => Ok(()),
        _ => Err(DesktopError::Cancelled),
    }
}

fn confirmation(answer: MessageDialogResult) -> Result<bool> {
    match answer {
        MessageDialogResult::Yes => Ok(true),
        MessageDialogResult::No => Ok(false),
        _ => Err(DesktopError::Cancelled),
    }
}

#[tauri::command]
pub async fn ktpane_confirm(
    window: tauri::WebviewWindow,
    title: String,
    message: String,
) -> Result<bool> {
    confirmation(show(window, title, message, MessageButtons::YesNoCancel).await?)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_an_explicit_yes_confirms_the_action() {
        assert!(matches!(confirmation(MessageDialogResult::Yes), Ok(true)));
        assert!(matches!(confirmation(MessageDialogResult::No), Ok(false)));
        for other in [MessageDialogResult::Cancel, MessageDialogResult::Ok] {
            assert!(matches!(confirmation(other), Err(DesktopError::Cancelled)));
        }
    }

    #[test]
    fn rejects_unsafe_or_oversized_prompt_text() {
        assert!(validate("确认", "保存草稿？\n将覆盖上一版").is_ok());
        assert!(validate("title\n", "body").is_err());
        assert!(validate("title", "body\0").is_err());
        assert!(validate("title", &"a".repeat(64 * 1024 + 1)).is_err());
    }
}
