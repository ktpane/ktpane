#![cfg_attr(
    all(not(debug_assertions), target_os = "windows"),
    windows_subsystem = "windows"
)]

mod clipboard;
mod desktop;
mod dialog;
mod documents;
mod fonts;

use tauri::Emitter;

#[tauri::command]
fn ktpane_set_title<R: tauri::Runtime>(
    window: tauri::WebviewWindow<R>,
    title: String,
) -> Result<(), String> {
    if title.chars().any(char::is_control) {
        return Err("Invalid window title".into());
    }
    window.set_title(&title).map_err(|e| e.to_string())?;
    // A notification failure cannot undo the already applied window title.
    let _ = window.emit_to(window.label(), "ktpane:title-changed", &title);
    Ok(())
}

fn main() {
    // A watcher-owned localhost URL must not be reused by a stale binary.
    #[cfg(all(debug_assertions, not(feature = "custom-protocol")))]
    if let Some(expected) = option_env!("KTPANE_DEV_SERVER") {
        if std::env::var("KTPANE_DEV_SERVER").as_deref() != Ok(expected) {
            eprintln!("Use ktpane dev to start this development build");
            std::process::exit(1);
        }
    }
    tauri::Builder::default()
        .manage(clipboard::ClipboardState::default())
        .invoke_handler(tauri::generate_handler![
            ktpane_set_title,
            fonts::ktpane_font_system_manifest,
            fonts::ktpane_font_system_face,
            documents::ktpane_open_text,
            documents::ktpane_save_text_as,
            clipboard::ktpane_read_text,
            clipboard::ktpane_write_text,
            dialog::ktpane_message,
            dialog::ktpane_confirm,
        ])
        .run(tauri::generate_context!())
        .expect("failed to run application");
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::mpsc::channel;
    use tauri::{Listener, WebviewWindowBuilder};

    #[test]
    fn title_message_only_reaches_the_requesting_window_until_unsubscribed() {
        let app = tauri::test::mock_app();
        let main = WebviewWindowBuilder::new(&app, "main", Default::default())
            .build()
            .unwrap();
        let other = WebviewWindowBuilder::new(&app, "other", Default::default())
            .build()
            .unwrap();
        let (sender, receiver) = channel();
        let token = main.listen("ktpane:title-changed", move |event| {
            sender.send(event.payload().to_owned()).unwrap();
        });
        let (_other_token, other_events) = {
            let (tx, rx) = channel();
            (
                other.listen("ktpane:title-changed", move |_| tx.send(()).unwrap()),
                rx,
            )
        };
        assert!(ktpane_set_title(main.clone(), "bad\nname".into()).is_err());
        ktpane_set_title(main.clone(), "新标题".into()).unwrap();
        assert_eq!(receiver.try_recv().unwrap(), "\"新标题\"");
        main.unlisten(token);
        ktpane_set_title(main, "after".into()).unwrap();
        assert!(receiver.try_recv().is_err());
        assert!(other_events.try_recv().is_err());
    }
}
