# KtPane changelog

## 1.0.0 · 2026-12-18

KtPane builds desktop applications with Compose Multiplatform Web on Kotlin/Wasm, a Tauri 2 host and a Rust CLI. Kotlin Toolchain reads the YAML module definitions. The first version is available as source and locally built CLI archives.

- Create a minimal app, a responsive desktop workspace, the Notes editor or a component showcase. Attach a Tauri host to an existing top-level Kotlin Toolchain Wasm app.
- Use the [UI library](docs/ui.md) for resizable panes, local breakpoints, keyboard interaction, text input and modal dialogs. The IME lab compares Compose editing with a native textarea.
- Use the [Kotlin SDK](docs/sdk.md) for windows, events, text documents, dialogs, clipboard access and shortcuts. The [extension example](examples/custom-command/README.md) adds a local Rust command.
- Reload the frontend after successful changes and opt in to draft restoration. Keep the last working frontend on compilation failure. Preview upgrades and permission changes before writing.
- Build a standalone executable or a local application bundle. Verified platforms and limitations are listed in the [compatibility guide](docs/compatibility.md) and [test record](docs/verification.md).

The CLI and generated applications have independent version numbers. Existing applications keep their UI and permissions during upgrades. Windows desktop support is experimental.
