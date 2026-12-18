// Compiled as a test of a disposable generated application. No GUI is created.
use std::{
    env, io,
    sync::atomic::{AtomicBool, Ordering},
};
use tauri::{
    ipc::{CallbackFn, InvokeBody, InvokeResponseBody},
    test::{get_ipc_response, MockRuntime, INVOKE_KEY},
    webview::InvokeRequest,
    WebviewWindow, WebviewWindowBuilder,
};

static PICKED: AtomicBool = AtomicBool::new(false);

// Only the native dialog is substituted. Keep the rfd FileHandle and the
// production validation, async dispatch, UTF-8 conversion and atomic writes.
pub struct Picker;

impl Picker {
    pub fn new() -> Self {
        Self
    }

    pub fn set_parent(self, window: &WebviewWindow<MockRuntime>) -> Self {
        assert_eq!(window.label(), "main");
        self
    }

    pub fn set_file_name(self, suggestion: String) -> Self {
        assert_eq!(suggestion, "未命名.txt");
        self
    }

    fn select(file: Option<&str>) -> Option<rfd::FileHandle> {
        assert!(!PICKED.swap(true, Ordering::SeqCst));
        let root = env::current_dir().unwrap();
        assert_eq!(root.file_name().unwrap(), "test-docs");
        assert!(root
            .canonicalize()
            .unwrap()
            .starts_with(env::temp_dir().canonicalize().unwrap()));
        file.map(|name| rfd::FileHandle::from(root.join(name)))
    }

    pub async fn pick_file(self) -> Option<rfd::FileHandle> {
        Self::select(match scenario().as_str() {
            "open" => Some("保存的笔记.txt"),
            "bad-utf8" => Some("invalid.txt"),
            "oversized-open" => Some("oversized.txt"),
            "cancel-open" => None,
            _ => panic!("unexpected open dialog"),
        })
    }

    pub async fn save_file(self) -> Option<rfd::FileHandle> {
        Self::select(match scenario().as_str() {
            "save" => Some("保存的笔记.txt"),
            "read-only" => Some("readonly.txt"),
            "cancel-save" => None,
            _ => panic!("unexpected save dialog"),
        })
    }
}

fn scenario() -> String {
    env::var("KTPANE_TEST_CASE").unwrap()
}

#[test]
fn invoke_once() {
    super::main();
}

pub fn run(app: tauri::App<MockRuntime>) {
    let case = scenario();
    let label = if case == "other-window" {
        "other"
    } else {
        "main"
    };
    let origin = if case == "remote" {
        "https://example.invalid"
    } else if cfg!(windows) {
        "http://tauri.localhost"
    } else {
        "tauri://localhost"
    };
    let cmd = env::var("KTPANE_TEST_COMMAND").unwrap();
    assert!(matches!(
        cmd.as_str(),
        "ktpane_open_text" | "ktpane_save_text_as"
    ));
    let view = WebviewWindowBuilder::new(&app, label, Default::default())
        .build()
        .unwrap();
    let body = io::read_to_string(io::stdin()).unwrap();
    let answer = get_ipc_response(
        &view,
        InvokeRequest {
            cmd,
            callback: CallbackFn(0),
            error: CallbackFn(1),
            url: origin.parse().unwrap(),
            body: InvokeBody::Json(body.parse().unwrap()),
            headers: Default::default(),
            invoke_key: INVOKE_KEY.into(),
        },
    );
    let expects_picker = !matches!(
        case.as_str(),
        "other-window" | "remote" | "bad-name" | "oversized-save"
    );
    assert_eq!(PICKED.load(Ordering::SeqCst), expects_picker);
    match answer {
        Ok(InvokeResponseBody::Json(value)) => println!("\nKTPANE_OK {value}"),
        Ok(InvokeResponseBody::Raw(_)) => panic!("document commands must return JSON"),
        Err(error) => println!("\nKTPANE_ERR {error}"),
    }
}
