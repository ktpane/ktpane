// Exercise the real Tauri ACL with a mock window. The replacement handler
// never opens a dialog, even when the capability permits the command.
use tauri::{
    ipc::CallbackFn,
    test::{get_ipc_response, mock_builder, MockRuntime, INVOKE_KEY},
    webview::InvokeRequest,
    WebviewWindow, WebviewWindowBuilder,
};

fn permitted(window: &WebviewWindow<MockRuntime>, url: &str, command: &str) -> bool {
    let result = get_ipc_response(
        window,
        InvokeRequest {
            cmd: command.into(),
            callback: CallbackFn(0),
            error: CallbackFn(1),
            url: url.parse().unwrap(),
            body: tauri::ipc::InvokeBody::Json(
                match command {
                    "plugin:window|set_size" => {
                        r#"{"value":{"Logical":{"width":960,"height":640}}}"#
                    }
                    "plugin:window|set_fullscreen" => r#"{"value":false}"#,
                    _ => "{}",
                }
                .parse()
                .unwrap(),
            ),
            headers: Default::default(),
            invoke_key: INVOKE_KEY.into(),
        },
    );
    match result {
        Ok(_) => true,
        Err(message) => {
            assert!(
                message.as_str().is_some_and(|m| m.contains("not allowed")),
                "{message}"
            );
            false
        }
    }
}

#[test]
fn commands_require_a_local_main_window_and_explicit_permissions() {
    let app = mock_builder()
        .invoke_handler(|invoke| {
            invoke.resolver.resolve(());
            true
        })
        .build(tauri::generate_context!())
        .unwrap();
    let main = WebviewWindowBuilder::new(&app, "main", Default::default())
        .build()
        .unwrap();
    let other = WebviewWindowBuilder::new(&app, "other", Default::default())
        .build()
        .unwrap();
    let url = if cfg!(windows) {
        "http://tauri.localhost"
    } else {
        "tauri://localhost"
    };
    let capability = include_str!("../capabilities/main.json");
    for command in [
        "ktpane_set_title",
        "ktpane_open_text",
        "ktpane_save_text_as",
        "ktpane_read_text",
        "ktpane_write_text",
        "ktpane_message",
        "ktpane_confirm",
        "ktpane_font_system_manifest",
        "ktpane_font_system_face",
    ] {
        let permission = format!("\"allow-{}\"", command.replace('_', "-"));
        assert_eq!(
            permitted(&main, url, command),
            capability.contains(&permission),
            "{command}"
        );
        assert!(!permitted(&other, url, command), "{command}");
        assert!(
            !permitted(&main, "https://example.invalid", command),
            "{command}"
        );
    }
    assert!(permitted(&main, url, "ktpane_set_title"));

    // The Tauri mock runtime accepts window commands without showing a GUI.
    for action in [
        "center",
        "minimize",
        "unminimize",
        "maximize",
        "unmaximize",
        "toggle_maximize",
        "is_maximized",
        "set_size",
        "set_fullscreen",
        "is_fullscreen",
    ] {
        let command = format!("plugin:window|{action}");
        assert!(permitted(&main, url, &command), "{command}");
        assert!(!permitted(&other, url, &command), "{command}");
        assert!(
            !permitted(&main, "https://example.invalid", &command),
            "{command}"
        );
    }
}
