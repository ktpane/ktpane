#![cfg_attr(
    all(
        target_os = "windows",
        not(debug_assertions),
        not(feature = "smoke-test")
    ),
    windows_subsystem = "windows"
)]

#[cfg(feature = "smoke-test")]
mod smoke;

fn main() {
    let context = tauri::generate_context!();
    let app = tauri::Builder::default();

    #[cfg(feature = "smoke-test")]
    let (app, context) = {
        let mut context = context;
        // Install the test script before the webview loads any site code.
        context.config_mut().app.windows[0].create = false;
        (app.setup(smoke::setup), context)
    };

    app.run(context).expect("failed to run KtPane IME Lab");
}
