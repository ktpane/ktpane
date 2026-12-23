# KtPane

English · [简体中文](README.zh-CN.md) · [Website](https://ktpane.aporia.top/) · [Live components](https://ktpane.aporia.top/components/)

Build desktop apps in Kotlin. [Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/) renders the UI with Kotlin/Wasm and Skiko inside the system WebView. [Tauri 2](https://v2.tauri.app/) owns the native window and exposes desktop operations through a Kotlin SDK. The Rust CLI runs the Kotlin Toolchain and Cargo builds. Kotlin modules and dependencies live in YAML, with no Gradle setup.

**KtPane 1.2.0-alpha.3** is a [local preview](docs/alpha3-1.2.md). The [desktop workbenches](examples/workbench/README.md) exercise four isolated Nostr relays and a locally installed Harness SDK process. Studio uses a deterministic loopback provider for reproducible file and session checks. The examples keep browser replay separate and make no paid model calls. The [1.1.0-rc.1 baseline](docs/rc-1.md) remains available for migration tests. The primary development platform is macOS on Apple silicon. Linux ARM64 desktop and installer results apply to 1.0. Windows support is experimental. See [compatibility and upgrades](docs/compatibility.md) and [verification results](docs/verification.md).

![KtPane UI showcase with appearance controls on the left and a live workspace preview on the right](docs/ui-showcase.png)

## Run your first desktop app

Use Rust and Cargo 1.92 or later for the generated desktop host. The CLI itself requires Rust 1.89 or later. Install the [Tauri prerequisites for your OS](https://v2.tauri.app/start/prerequisites/). Packaging also needs Tauri CLI 2.

From the root of this checkout, install the CLI into Cargo’s bin directory. Make sure that directory is on your `PATH`. The following commands create a sibling directory named `hello`.

```sh
cargo install --locked --path .
ktpane new ../hello --id dev.example.hello
cd ../hello
ktpane doctor
ktpane dev
```

1. Enter a title and click **Set window title**. The title bar of the native window should change. The [minimal app](templates/minimal/webApp/src/App.kt) calls `KtPane.window.setTitle(...)` from a Kotlin coroutine.
2. Edit `Hello, KtPane` in `webApp/src/App.kt` and save. The page reloads in the same desktop process after Kotlin compiles. If compilation fails, the last working page stays visible. Fix the error and save again.
3. Stop `dev` with Ctrl+C before running another build in this project. Run `ktpane preview` and open the printed local URL to try the UI in a browser. Desktop commands return `DesktopResult.Unavailable` there.

`new` writes a self-contained project using files embedded in the CLI. The first build may download Kotlin Toolchain 0.15.0, a JDK, pnpm and project dependencies. Run builds only in trusted projects. The CLI executes the project’s Kotlin wrapper and Cargo build scripts.

## Pick a template

Use a new or empty destination for each project. Choose a name like `my-app` with 1–64 lowercase ASCII letters, digits or hyphens. Start with a letter and end with a letter or digit.

| Create a project | Try it |
| --- | --- |
| `ktpane new hello --template minimal` | Change the window title. This is the default template. |
| `ktpane new studio --template desktop` | Drag a pane divider, resize the window, change the theme and edit a live preview. |
| `ktpane new notes --template editor` | Edit a note, use Open or Save As, and try closing with unsaved edits. The template enables `documents`. |

Use the [online catalog](https://ktpane.aporia.top/components/) to browse components, try interactions and copy code. For offline use or testing in the system WebView, run `ktpane new gallery --template showcase`, then run `ktpane dev` inside `gallery`. Existing Showcase projects can still upgrade.

Start in `webApp/src/App.kt`. `ktpane-ui/` provides the [Compose components](docs/ui.md), including `AdaptivePane`, which responds to the width of its own container. `ktpane-sdk/` provides the [desktop API](docs/sdk.md). The editable Tauri project lives in `src-tauri/`. Its capability files control which native commands a window can call.

## Connect an existing project

From a Kotlin Toolchain project with a top-level `wasm-js/app` module, preview the changes first. Replace `webApp` with the module name. You can omit `--module` when there is just one eligible module.

```sh
ktpane init --module webApp --dry-run
ktpane init --module webApp
ktpane dev
```

`init` keeps your Kotlin entry point and adds local UI and SDK modules, fonts and licenses, a Tauri host and runtime files. It records the selected module in `ktpane.toml`. If the CLI cannot safely edit the YAML or finds conflicting files, it stops and reports the conflict.

## Grant desktop access

Enable only the capabilities your app uses. Each command accepts `--dry-run` to preview changes to the local `main` window’s permissions. Rebuild the host to apply them. For example, to let the minimal app open and save text files, run these commands in its directory.

```sh
ktpane add documents --dry-run
ktpane add documents
```

| Command | Access |
| --- | --- |
| `ktpane add documents` | Open and save UTF-8 text using native file pickers. |
| `ktpane add dialog` | Display a native message or confirmation dialog. |
| `ktpane add clipboard` | Read or write plain text on the system clipboard. |

## Develop, build and update

Run commands in the app directory or select it with `ktpane --project PATH <command>`. Run only one build or watch session per project at a time.

| Command | Behavior |
| --- | --- |
| `ktpane doctor` | Inspect local tools, framework identity, upgrade conflicts, effective platform settings and close protections. |
| `ktpane doctor --build` | Check local bundle targets, tool version and required flags before compiling. |
| `ktpane dev` | Watch Kotlin, resources and host files. Changes confined to `web-static/` can reuse verified Debug output. Native changes wait for a normal close before rebuilding. Cancel close to keep working. |
| `ktpane dev --fast` | Reuse a project-local Kotlin/Wasm compiler when editing existing app sources. Unsupported changes use the regular build. |
| `ktpane dev --no-watch` | Launch once without automatic reloads. |
| `ktpane preview` | Serve a watched browser preview on a local loopback port. |
| `ktpane web` | Stage Debug assets in `build/ktpane/web/` and exit. |
| `ktpane build --no-bundle` | Build the release executable without running the Tauri bundler. |
| `ktpane build` | Build the executable and package it when `bundle.active` is enabled. Print the resulting paths. |
| `ktpane clean --dry-run` | List staged KtPane web assets to remove. Run `ktpane clean` to remove them. Kotlin caches and Rust outputs are retained. |
| `ktpane upgrade --dry-run` | Compare framework sources in the installed CLI with `ktpane.lock` and local changes. Run `ktpane upgrade` to apply the update. Conflicts stop the upgrade. |

**Save before restarting.** When the CLI reports `Native changes pending`, it holds edits until you quit the app normally. Ctrl+C terminates the session. Existing Notes apps keep their own `App.kt`. See [close protection](docs/sdk.md#close-status) for handling registration failures.

**Inspect the release.** Successful builds write frontend paths, sources, sizes and SHA-256 digests to `build/ktpane/release-assets.json`. Remove stale compiler outputs from `web-static/`.

**Back up the whole project before upgrading.** The CLI recognizes the 0.1.0 and two known 1.0.0 manifests. It installs offline fonts and licenses and migrates only exact stock entry points. For a custom entry, review [Main.kt](templates/base/webApp/src/Main.kt). The same version with a different snapshot is rejected. To roll back, restore the backup and matching CLI.

**Frontend changes trigger a page reload.** Use [rememberDevSnapshot](docs/ui.md) to retain selected fields. Notes restores the draft, selection, theme, font size and pane widths on automatic frontend reloads. Save your work before refreshing manually, rebuilding the host or closing the window. The development log reports asset readiness separately from the app’s first `window.ktpaneReady` signal.

**Faster Kotlin edits.** Run `ktpane dev --fast` in a generated project. The first build uses Kotlin Toolchain 0.15.0. A fully cached build may need one more normal edit before the CLI can capture the matching Kotlin 2.5.0 compile and link settings. Look for `ready (fast)` after saving a file in `webApp/src`. The CLI uses the toolchain's own JDK. New files, dependencies, UI library or resource edits use the regular build. A worker failure retries the save with the toolchain. A source error keeps the last working page.

When Kotlin Toolchain reports compilation before linking finishes, the CLI starts the JVM early. The worker needs a complete, validated build before it can handle edits. It seeds a private cache in `build/ktpane/compiler-v1/` from the toolchain’s matching dependency cache when possible, relinks the app and decodes Wasm fragments in parallel. Set `KTPANE_LINK_TIMINGS=1` to trace links and `KTPANE_IR_STATS=1` to see which files Kotlin rebuilds. The [macOS benchmark](docs/beta-3.md) measures first saves, WebView reloads and native key response separately. The worker exits after 180 idle seconds or when the session ends. Set `KTPANE_FAST_IDLE_SECS` (1–3600) or `KTPANE_FAST_HEAP_MB` (384–4096, default 1024 MiB) before starting the CLI. The heap limit excludes JVM native memory. Use plain `ktpane dev` to disable reuse. Preview and release builds do not run a compiler worker.

Packaging uses `cargo tauri` by default. Alternatively, set `KTPANE_TAURI_CLI` to the path of a Tauri CLI 2 executable. The default bundle is an ad hoc signed `.app` on macOS, a `.deb` on Linux and an NSIS installer on Windows. Set `bundle.targets` in `src-tauri/tauri.conf.json` to select other formats. Distribution signing and notarization are separate steps.

## Verification and limitations

- **macOS on Apple silicon** — Local testing covered generating standalone projects, changing a native window title, refreshing the frontend in the same process and building `hello` and Notes as `.app` bundles. Chinese input was tested manually in the Compose pane of the [IME lab](docs/ui-and-ime.md).
- **Linux ARM64** — Installed Notes from a `.deb` in an isolated Debian desktop. Tested cancelling, opening, saving a copy and reopening it with the GTK file picker while offline, then uninstalled the app.
- **Still to verify** — Windows desktop execution, macOS native file picker interaction and candidate window placement across displays and scale factors. See the [verification record](docs/verification.md) and [roadmap](docs/roadmap.md).
- **Fonts** — Desktop hosts prefer system UI and locale-matched CJK fonts by default (`PaneFontMode.Default`); `Bundled` mode, plain browsers and host failures fall back to the bundled Noto Sans SC, Noto Color Emoji, Noto Sans Symbols 2 and Noto Sans Devanagari subsets plus 156 offline script packs in `web-static/fonts/` (SHA-256 checked, loaded on demand, never from `fonts.gstatic.com`). Supply your own standard Compose `fontFamily`, `extraFonts` or `emojiFontFamily`, use `rememberPaneCjkFontFamily(regionTag)` for explicit regional glyphs and inspect `LocalPaneFontStatus` (`retry()` included). See the [font guide](docs/fonts.md), [bundled licenses](examples/ime-lab/webApp/composeResources/files) and [pack provenance](docs/fonts-provenance.json). Host font extraction is unit-tested on macOS via CoreText; the end-to-end desktop `invoke` path was verified with a simulated bridge, not a launched desktop window, and Windows/Linux font discovery is untested on real machines.

To run the CLI and input adapter tests from this checkout, use `cargo test --locked` and `node --test tests/compose-ime.test.mjs`. For a manual comparison of Compose and native WebView editing, run `ktpane --project examples/ime-lab dev`. The CLI also selects this lab by default from the repository root.

[CLI source](src/main.rs) · [SDK guide](docs/sdk.md) · [UI guide](docs/ui.md) · [Usage design](docs/usage.md) · [Architecture](docs/desktop-tooling.md) · [Custom Rust command](examples/custom-command/README.md) · [Package the CLI](docs/packaging.md)

KtPane is an independent project. The design documents include planned features. Use `ktpane --help` and the command reference above for this checkout.

KtPane is licensed under [Apache-2.0](LICENSE). See [NOTICE](NOTICE) for the Kotlin wrapper and font licenses.
