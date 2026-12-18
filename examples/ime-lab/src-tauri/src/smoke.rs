use std::{thread, time::Duration};
use tauri::{Manager, WebviewUrl, WebviewWindowBuilder};

pub fn setup(app: &mut tauri::App) -> Result<(), Box<dyn std::error::Error>> {
    let mut config = app.config().app.windows[0].clone();
    if std::env::var("KTPANE_SKIKO_NATIVE").as_deref() == Ok("1") {
        config.url = WebviewUrl::App("index.html?skiko=native".into());
    }

    let mut builder = WebviewWindowBuilder::from_config(app, &config)?;
    if std::env::var("KTPANE_CHECK_GEOMETRY").as_deref() == Ok("1") {
        builder = builder.initialization_script("window.ktpaneCheckGeometry = true;");
    }

    // Report through the title, keeping the test out of the Tauri command surface.
    let window = builder
        .initialization_script(include_str!("smoke.js"))
        .on_document_title_changed(|webview, title| {
            if let Some(result) = title.strip_prefix("ktpane-smoke:") {
                eprintln!("[ktpane] {result}");
                webview
                    .app_handle()
                    .exit(i32::from(!result.starts_with("PASS ")));
            }
        })
        .build()?;

    let handle = app.handle().clone();
    window.on_window_event(move |event| {
        if let tauri::WindowEvent::CloseRequested { api, .. } = event {
            api.prevent_close();
            eprintln!("[ktpane] FAIL window closed before verification");
            handle.exit(1);
        }
    });

    let handle = app.handle().clone();
    thread::spawn(move || {
        thread::sleep(Duration::from_secs(25));
        eprintln!("[ktpane] FAIL no response from WebView after 25s");
        handle.exit(1);
    });
    Ok(())
}
