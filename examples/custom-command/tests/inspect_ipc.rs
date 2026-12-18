// Exercise the actual command with Tauri's permission checks and mock windows.
#[path = "../src/inspect.rs"]
mod inspect;

use tauri::{
    ipc::{CallbackFn, InvokeBody},
    test::{get_ipc_response, mock_builder, MockRuntime, INVOKE_KEY},
    webview::InvokeRequest,
    WebviewWindow, WebviewWindowBuilder,
};

#[test]
fn inspect_text_checks_window_origin_and_arguments() {
    let app = mock_builder()
        .invoke_handler(tauri::generate_handler![inspect::inspect_text])
        .build(tauri::generate_context!())
        .unwrap();
    let window = |label| {
        WebviewWindowBuilder::new(&app, label, Default::default())
            .build()
            .unwrap()
    };
    let main = window("main");
    let other = window("other");
    let local = if cfg!(windows) {
        "http://tauri.localhost"
    } else {
        "tauri://localhost"
    };
    let call = |window: &WebviewWindow<MockRuntime>, url: &str, body: &str| {
        get_ipc_response(
            window,
            InvokeRequest {
                cmd: "inspect_text".into(),
                callback: CallbackFn(0),
                error: CallbackFn(1),
                url: url.parse().unwrap(),
                body: InvokeBody::Json(body.parse().unwrap()),
                headers: Default::default(),
                invoke_key: INVOKE_KEY.into(),
            },
        )
    };
    let sample = r#"{"text":"KtPane 中文"}"#;
    let stats = call(&main, local, sample)
        .unwrap()
        .deserialize::<std::collections::HashMap<String, usize>>()
        .unwrap();
    assert_eq!(stats["scalars"], 9);
    assert_eq!(stats["bytes"], 13);
    let blank = call(&main, local, r#"{"text":"  "}"#).unwrap_err();
    assert_eq!(blank["code"], "empty");
    let input = |n| format!(r#"{{"text":"{}"}}"#, "🦀".repeat(n));
    assert!(call(&main, local, &input(256)).is_ok());
    let long = call(&main, local, &input(257)).unwrap_err();
    assert_eq!(long["code"], "too_long");
    for (window, url) in [(&other, local), (&main, "https://example.invalid")] {
        let denied = call(window, url, sample).unwrap_err();
        assert!(denied.as_str().unwrap().contains("not allowed"));
    }
}
