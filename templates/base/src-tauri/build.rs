fn main() {
    println!("cargo:rerun-if-changed=../build/ktpane/web");
    // Include all commands in the app manifest so Tauri evaluates the ACL
    // even for direct IPC calls that bypass the Kotlin SDK.
    let commands = tauri_build::AppManifest::new().commands(&[
        "ktpane_set_title",
        "ktpane_open_text",
        "ktpane_save_text_as",
        "ktpane_read_text",
        "ktpane_write_text",
        "ktpane_message",
        "ktpane_confirm",
        "ktpane_font_system_manifest",
        "ktpane_font_system_face",
    ]);
    tauri_build::try_build(tauri_build::Attributes::new().app_manifest(commands))
        .expect("failed to build KtPane host");
}
