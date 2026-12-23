# KtPane changelog

## 1.2.0-alpha.5 · local preview

- Add `PaneFontMode` (`Default` / `Bundled`) to `PaneTheme`. On Tauri desktop hosts, `Default` reads host system UI fonts and locale-matched CJK faces through two new host commands (`ktpane_font_system_manifest`, `ktpane_font_system_face`) guarded by explicit ACL permissions, and falls back to bundled fonts and local packs on plain web, read failure or ACL denial. `Bundled` never calls host font IPC. See the [font guide](docs/fonts.md).
- Ship 156 offline script packs (156 WOFF2 files, per-pack OFL texts and `catalog.json` with codepoint ranges, sizes and SHA-256) in `web-static/fonts/`, tracked in `ktpane.lock` (392 tracked files) and installed by `ktpane new` and upgrades from frozen `1.2.0-alpha.4`. Missing glyphs load matching packs from the same origin through `WebUnresolvedSymbolsRegistry` and relayout in place without remounting or contacting `fonts.gstatic.com`. Failed packs stop auto-retrying after 3 attempts and can be reloaded via `LocalPaneFontStatus.retry()`.
- Switch global CJK regional glyphs in place when `PaneTheme(locale = ...)` changes, and add `rememberPaneCjkFontFamily(regionTag)` for explicit regional `Text` / `SpanStyle` fonts independent of the outer locale.
- Unify color Emoji between body text and `PaneEmojiPicker` via `LocalPaneEmojiFontFamily`. Accept standard Compose fonts through `fontFamily`, `extraFonts` and `emojiFontFamily`; an `emojiFontFamily` override does not mix in the bundled color Emoji font.
- Expose `LocalPaneFontStatus` (`loadedPackages`, `loadingPackages`, `failedPackages`, `unsupportedCodepoints`, `systemFontsLoaded`, `ready`, `retry`) and document host, SDK and UI boundaries plus verification limits in [docs/fonts.md](docs/fonts.md). Preserve [frozen 1.2.0-alpha.4 upgrade metadata](src/upgrade/ktpane-1.2.0-alpha.4.json); keep custom `Main.kt` entry points untouched and merge font ACL grants and Rust registrations additively.

## 1.2.0-alpha.3 · local preview

- Subscribe to typed Tauri channels and support ordered event sources starting at zero. Closing a channel stops observation only.
- Display selectable rich text, Markdown, inline resources and a searchable, bilingual Emoji 17.0 index. Load local images with shared requests, open a zoomable viewer and render experimental short-clip samples inside Compose.
- Receive signed events after history ends, merge four local relay streams, and recover the original signed delivery after a missing acknowledgement in Fieldnotes.
- Send structured Studio requests through an isolated local Harness SDK process, inspect its events and recover the journal without automatically resubmitting uncertain work. The loopback provider makes replies deterministic.
- Preserve the [alpha.2 migration source](src/upgrade/ktpane-1.2.0-alpha.2.json). See [the acceptance record](docs/alpha3-1.2.md) for host and media limits.

## 1.2.0-alpha.2

- Keep macOS Pinyin on the new line in WKWebView, and package [Devanagari glyphs and shaping tables](docs/a2-fonts.md) for offline editors. Upgrade unchanged template entries and preserve customized ones.
- Trace Chromium node growth to [undo history and active list items](docs/a2-retention.md). Exercise history eviction, session disposal and a plain editable control.
- Preserve reference identity, directed selections, attachment order and revision when editing or restoring a document. Handle rapid candidate selection, repeated Enter and grapheme deletion in the WebView.
- Reserve space for the main pane, draw dividers to both edges and prefer a surviving neighbour when a reader’s anchor disappears.
- Send signed replies via Fieldnotes’ local WebSocket relay. Studio now accepts messages through a session-scoped Rust inbox and resolves sample files at submission time. The workbenches keep their separate command permissions.
- Add three [catalog examples](templates/showcase/webApp/src/WorkbenchExamples.kt), [independent consumers](tests/consumer/README.md) and [migration and local test results](docs/alpha2-1.2.md). The previous local preview remains a supported upgrade source.

## 1.2.0-alpha.1 · local preview

- Add [Fieldnotes and Studio](examples/workbench/README.md), two offline Wasm workbenches in separate Tauri hosts. Only Studio registers a local command that returns a fixed sequence of integers.
- Add a responsive workspace, keyed reading anchors and an opt-in message scroller that follows changes in the last item's height until the reader scrolls away.
- Share text composition and key handling across editors. Add grouped suggestions at the caret or editor, structured references, async image slots, keyed trace expansion and persistent code scroll state.
- Add scoped subscriptions with sequence recovery and a single-use decision object. Applications own transports, draft persistence and authority to execute actions.
- Recognize the frozen 1.1.0-rc.1 template. Keep existing entry points and permissions in place. Add [local acceptance tests](docs/alpha-1.2.md) and four interactive catalog examples.

## 1.1.0-rc.1 · local release candidate

- Wait for the app to exit normally before applying native edits. Keep the last page while a close is cancelled or a mixed build fails. Notes surfaces failed close subscriptions through the new Kotlin `watchCloseRequests` API.
- Inspect project snapshots and collect upgrade conflicts in `doctor`. Recognize the frozen Beta 3 templates and retain historical rendering inputs. Existing app sources stay user-owned.
- Read effective platform settings throughout development and packaging. `doctor --build` and packaged builds validate Tauri CLI compatibility before compilation. Executable-only builds skip the bundler.
- Reject static overlays of compiler output. Check offline resources and record the staged release in `build/ktpane/release-assets.json`.
- Keep `dev --fast` opt-in with explicit adapter requirements. The website is the main catalog. Showcase remains available for offline use and desktop regression tests. Check example, recipe and thumbnail provenance together.

## 1.1.0-beta.3 · local preview

- Start JVM preheating during the active Kotlin Toolchain build when a validated compile trace is available. Discard speculative outputs and require a verified final build before serving edits.
- Notify development windows on publication with bounded HTTP long polling. Keep revision checks as a fallback and defer reload during text composition or a canceled reload event.
- Overlap Kotlin/Wasm compilation and local font requests with Skiko in supported development windows. The default entry loads fonts concurrently and preserves fallback priority.
- Add `KTPANE_IR_STATS=1` for incremental rebuild diagnostics and compare five Kotlin source changes. Measure isolated label edits separately from the original shared-constant workload.
- Recognize Beta 2 projects. Upgrade the runtime and untouched default entry. Preserve customized application entry points.

## 1.1.0-beta.2 · local preview

- Add opt-in Wasm link timings for the pinned Kotlin compiler. Set `KTPANE_LINK_TIMINGS=1` with `ktpane dev --fast` to inspect cache preparation, IR decoding, generation and writes.
- Measure independent first saves in alternating standard and fast sessions on macOS. Separate WebView startup from Compose frames and native keyboard input in disposable benchmark projects.
- Recognize the Beta 1 manifest during upgrades. Unmodified projects only update the version in `ktpane.lock`.

## 1.1.0-beta.1 · local preview

- Seed the private Wasm dependency cache from a verified toolchain build, then link the app while the native host starts.
- Decode independent Wasm fragments concurrently in the pinned Kotlin 2.5.0 pipeline and keep the original order when linking.
- Recognize Alpha projects during upgrade. Unmodified projects only need a version update in `ktpane.lock`.
- Measure visible Compose frames and native focus separately from build completion in the macOS benchmark.

## 1.1.0-alpha.1 · local preview

- Identify framework snapshots independently of the application name. Upgrade known 0.1.0 and both 1.0.0 manifests. Reject unknown snapshots, downgrades and conflicting edits before writing.
- Include offline fonts and licenses in migrations. Update pristine template entry points and report custom font setups in `doctor`.
- Share local main window, capability and Rust command checks across `init`, `add` and `doctor`.
- Preserve independent undo actions, restore the editor that owned focus before divider drags and reuse verified assets on static refresh.
- Synchronize opted-in offline examples during staging, check preview identities and document every overload separately.

- Add `ktpane dev --fast` for repeated Kotlin edits. The project-local Wasm compiler has a configurable heap limit, shuts down when idle and falls back to the standard build if it fails.

- Expand [KtPane UI](docs/ui.md) to 159 components, including adaptive workspaces, editable lists, forms, command menus and 22 chart components.
- Browse interactive examples in the Showcase template and copy their Kotlin source offline. The CLI bundles the same example files that the application compiles.
- Add a [static documentation site](website/README.md) with 658 Compose/Wasm previews, responsive layout experiments, six reusable app blocks, a theme editor and desktop SDK guides.

## 1.0.0 · 2026-12-18

KtPane builds desktop applications with Compose Multiplatform Web on Kotlin/Wasm, a Tauri 2 host and a Rust CLI. Kotlin Toolchain reads the YAML module definitions. The first version is available as source and locally built CLI archives.

- Create a minimal app, a responsive desktop workspace, the Notes editor or a component showcase. Attach a Tauri host to an existing top-level Kotlin Toolchain Wasm app.
- Use the [UI library](docs/ui.md) for resizable panes, local breakpoints, keyboard interaction, text input and modal dialogs. The IME lab compares Compose editing with a native textarea.
- Use the [Kotlin SDK](docs/sdk.md) for windows, events, text documents, dialogs, clipboard access and shortcuts. The [extension example](examples/custom-command/README.md) adds a local Rust command.
- Reload the frontend after successful changes and opt in to draft restoration. Keep the last working frontend on compilation failure. Preview upgrades and permission changes before writing.
- Build a standalone executable or a local application bundle. Verified platforms and limitations are listed in the [compatibility guide](docs/compatibility.md) and [test record](docs/verification.md).

The CLI and generated applications have independent version numbers. Existing applications keep their UI and permissions during upgrades. Windows desktop support is experimental.
