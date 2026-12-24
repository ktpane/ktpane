<p align="center">
  <a href="https://ktpane.aporia.top/">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset=".github/assets/hero-dark.svg">
      <img src=".github/assets/hero-light.svg" alt="KtPane — Desktop apps, crafted in Kotlin" width="100%">
    </picture>
  </a>
</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-0d8a78" alt="License: Apache-2.0"></a>
  <a href="CHANGELOG.md"><img src="https://img.shields.io/badge/release-1.2.0--alpha.5-243b3d" alt="Release: 1.2.0-alpha.5"></a>
  <a href="https://ktpane.aporia.top/components/"><img src="https://img.shields.io/badge/components-169-0d8a78" alt="Components: 169"></a>
  <a href="https://www.jetbrains.com/compose-multiplatform/"><img src="https://img.shields.io/badge/stack-Compose%20Wasm%20%2B%20Tauri%202-243b3d" alt="Stack: Compose Wasm + Tauri 2"></a>
</p>

<p align="center">
  <b><a href="https://ktpane.aporia.top/">Website</a></b> ·
  <a href="https://ktpane.aporia.top/docs/">Documentation</a> ·
  <a href="https://ktpane.aporia.top/components/">Components</a> ·
  <a href="https://ktpane.aporia.top/layouts/">Layouts</a> ·
  <a href="https://ktpane.aporia.top/blocks/">Blocks</a> ·
  <a href="https://ktpane.aporia.top/themes/">Themes</a> ·
  <a href="https://ktpane.aporia.top/templates/">Templates</a> ·
  <a href="https://ktpane.aporia.top/sdk/">SDK</a> ·
  <a href="README.zh-CN.md">简体中文</a>
</p>

---

**KtPane lets you build desktop apps in Kotlin with components you can read, customize and own.** [Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/) draws your UI with Kotlin/Wasm and Skiko inside the system WebView, while [Tauri 2](https://v2.tauri.app/) owns the native window and exposes desktop capabilities through a typed Kotlin SDK. Kotlin modules and dependencies live in YAML — **no Gradle build scripts**. And the component system itself draws **heavily on [Panel UI](https://github.com/panel-ui/PanelUI) and [shadcn/ui](https://github.com/shadcn-ui/ui)** (see [Design references and acknowledgements](#design-references-and-acknowledgements)).

<p align="center">
  <img src="docs/ui-showcase.png" alt="KtPane UI showcase: appearance and settings controls on the left, a live workspace preview on the right" width="100%">
</p>
<p align="center"><sub>Live Compose workspace preview in a Chinese locale — CJK typography and input are first-class. Switch accents, density and light/dark in the <a href="https://ktpane.aporia.top/">component catalog</a>.</sub></p>

## Why KtPane

- 🧩 **Source you own, not a black-box binary.** `ktpane new` and `ktpane init` place `ktpane-ui` and `ktpane-sdk` directly into your project as local source modules. Read the Compose implementation, change a token or a layout, and ship it with your app.
- 🎨 **Semantic theming and density tokens.** Style with `PaneColors` (`canvas`, `surface`, `ink`, `muted`, `line`, `accent`, `tint`, `danger`) and `PaneMetrics` (radius, gap, control height, insets), with `CompactPaneMetrics`, `PaneStyle` and light/dark themes. Experiment live in the [theme lab](https://ktpane.aporia.top/themes/) (colors, font size, density and radius).
- ⚡ **A desktop feedback loop that stays up.** `ktpane dev` reloads Kotlin edits in the same desktop window and keeps the last working page when compilation fails. `ktpane dev --fast` reuses a project-local Kotlin/Wasm compiler for app source edits and falls back to the standard build automatically.
- 🪟 **Real desktop power, explicit permissions.** Call native window, file, dialog and clipboard APIs through `KtPane` with typed `DesktopResult` values (`Ok`, `Failed`, `Unavailable`, `Denied`, `Cancelled`). Permissions are granted per capability through Tauri's ACL with `ktpane add` — never silently widened.
- 📦 **Declarative modules, reproducible upgrades.** Modules are declared in YAML and built by the Kotlin Toolchain plus Cargo. The CLI embeds all templates for offline `ktpane new`, records framework files in `ktpane.lock`, and checks conflicts before `ktpane upgrade` writes anything.
- 🌏 **Built for CJK input and offline scripts.** Desktop hosts prefer system UI and locale-matched CJK fonts (`PaneFontMode.Default`), falling back to bundled subsets plus **156 SHA-256-verified offline font packs** served from your own origin — never `fonts.gstatic.com`. Unified color Emoji across text and `PaneEmojiPicker`, CJK regional glyph switching via `locale`, and tested macOS Pinyin composition in WKWebView.

## Design references and acknowledgements

**KtPane's component library draws heavily on [Panel UI](https://github.com/panel-ui/PanelUI) ([panelui.dev](https://panelui.dev/)) and [shadcn/ui](https://github.com/shadcn-ui/ui) ([ui.shadcn.com](https://ui.shadcn.com/)).** We studied both projects closely when designing our component catalog, API shapes, visual tokens and documentation. Both upstream projects are released under the **MIT license**; KtPane is written independently in Kotlin for Compose Multiplatform, licensed under Apache-2.0, and is **not affiliated with or endorsed by either project**.

### What we took inspiration from

- **From [Panel UI](https://github.com/panel-ui/PanelUI):**
  - **Component coverage and visual language** — Panel UI's Web catalog (**72 general components and 21 charts**) is one of the two primary reference catalogs for KtPane's UI kit, informing control composition, spacing, radius, density and light/dark color treatment.
  - **Composition over monolithic props** — Panel UI's [Composition](https://panelui.dev/docs/web/composition), [Command](https://panelui.dev/docs/web/components/command) and [Combobox](https://panelui.dev/docs/web/components/combobox) patterns (separating behavior from appearance, composable triggers) guided components such as `PaneCommand`, `PaneCombobox` and our workspace building blocks.
  - **Field semantics and semantic theme tokens** — label, description and validation-message relationships plus semantic colors inspired `PaneFormField` and the `PaneColors` / `PaneMetrics` token model.

- **From [shadcn/ui](https://github.com/shadcn-ui/ui):**
  - **"Open code" source ownership** — shadcn/ui's philosophy of shipping components as code you can copy, customize and build a library on inspired KtPane's choice to embed `ktpane-ui` source directly in generated projects, and our README's concise structure also takes cues from shadcn/ui and Panel UI.
  - **Catalog taxonomy and component naming** — all **66 entries** in the [shadcn/ui main catalog](https://ui.shadcn.com/docs/components) map to KtPane components (for example `Accordion → PaneAccordion`, `Alert → PaneAlert`, `DataTable → PaneDataTable`).
  - **Blocks composed from primitives and inspectable registries** — shadcn/ui's Data Table, Sidebar and [Blocks](https://ui.shadcn.com/blocks) (assembled from primitives, traceable to source) inspired KtPane's [Blocks](https://ktpane.aporia.top/blocks/) with copyable merged `App.kt`, and shadcn/ui's [Registry](https://ui.shadcn.com/docs/registry/registry-item-json) and [CLI](https://ui.shadcn.com/docs/cli) (declared dependencies, reviewable diffs) inspired our offline manifests and `ktpane add --dry-run` review flow — adapted to keep desktop permissions explicit rather than auto-granting them.

### By the numbers

The online [component map](https://ktpane.aporia.top/docs/component-map/) compares **159 entries** across Panel UI Web (72 components + 21 charts) and shadcn/ui (66 entries). They map to **126 distinct KtPane components**, alongside **43 additional KtPane components** for desktop workspaces, editors, layouts and display — **169 components in total** in the live catalog. This mapping is by purpose and naming only; Kotlin signatures, state handling and platform behavior follow KtPane's own API and are documented on each [component page](https://ktpane.aporia.top/components/). See [docs/component-gaps.md](docs/component-gaps.md) for the detailed audit and [website/comparison.py](website/comparison.py) for the mapping source.

## Quick start

You need Rust and Cargo **1.92+** for generated desktop hosts (**1.89+** is enough for the CLI alone), the [Tauri prerequisites](https://v2.tauri.app/start/prerequisites/) for your OS, and Tauri CLI 2 for packaging.

Clone this repository and install the `ktpane` CLI into Cargo's `bin` directory (make sure it is on your `PATH`):

```sh
git clone https://github.com/ktpane/ktpane.git
cd ktpane
cargo install --locked --path .
```

Create a standalone project next to your checkout, check the environment and launch it in a native desktop window:

```sh
ktpane new ../hello --id dev.example.hello
cd ../hello
ktpane doctor
ktpane dev
```

What to try first:

1. **Change the native title bar.** Type a title in the app and click **Set window title** — the button calls `KtPane.window.setTitle(...)` from a Kotlin coroutine.
2. **Edit `webApp/src/App.kt` and save.** The UI refreshes in the same desktop process after Kotlin compiles. If compilation fails, the last working page stays visible.
3. **Try the browser preview.** Stop `dev` with Ctrl+C, then run `ktpane preview` and open the printed local URL. In a plain browser, desktop calls return `DesktopResult.Unavailable` instead of failing silently.

> First builds may download Kotlin Toolchain 0.15.0, a JDK, pnpm and project dependencies. The CLI runs project wrapper scripts and Cargo build scripts — only build projects you trust.

## Usage

A generated app's `webApp/src/App.kt` uses standard Compose and `dev.ktpane.ui.*` components backed by `LocalPaneColors`:

```kotlin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ktpane.sdk.DesktopResult
import dev.ktpane.sdk.KtPane
import dev.ktpane.ui.*
import kotlinx.coroutines.launch

@Composable
fun App() {
    val scope = rememberCoroutineScope()
    val title = rememberTextFieldState("KtPane Studio")
    var pinned by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Ready") }

    PaneTheme {
        Box(
            Modifier.fillMaxSize().background(LocalPaneColors.current.canvas),
            contentAlignment = Alignment.Center,
        ) {
            PaneCard(Modifier.padding(24.dp).widthIn(max = 420.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PaneText("Workspace settings")
                    PaneTextField(state = title, label = "Window title")
                    PaneSwitch(checked = pinned, label = "Pin window", onCheckedChange = { pinned = it })
                    PaneButton(text = "Apply title", onClick = {
                        scope.launch {
                            status = when (val result = KtPane.window.setTitle(title.text.toString())) {
                                is DesktopResult.Ok -> "Updated"
                                is DesktopResult.Failed -> result.message
                                DesktopResult.Unavailable -> "Unavailable in browser preview"
                                DesktopResult.Denied -> "Permission denied"
                                DesktopResult.Cancelled -> "Cancelled"
                            }
                        }
                    })
                    PaneBadge(text = status)
                }
            }
        }
    }
}
```

Adjust density and theme locally with `PaneStyle` and `PaneColors` without touching component internals:

```kotlin
import androidx.compose.ui.graphics.Color
import dev.ktpane.ui.*

// Inside a @Composable function:
PaneTheme(colors = LightPaneColors.copy(accent = Color(0xFF3B6CF6))) {
    PaneStyle(CompactPaneMetrics) {
        // Children inherit compact spacing, 32.dp control height and 6.dp radius.
    }
}
```

## Components

**[169 components](https://ktpane.aporia.top/components/)** across desktop UI, workspaces, charts and AI conversation interfaces — each with a live Compose preview, scenarios, API signatures with parameter defaults, and copyable Kotlin code. Representative groups:

- **Buttons & actions:** `PaneButton`, `PaneIconButton`, `PaneButtonGroup`, `PaneToggle`, `PaneToggleGroup`, `PaneProgressButton`, `PaneChip`, `PaneMenu`, `PaneMenubar`, `PaneContextMenu`
- **Forms & inputs:** `PaneForm`, `PaneFormField`, `PaneTextField`, `PaneTextArea`, `PanePasswordField`, `PaneSearchField`, `PaneInputOTP`, `PaneSelect`, `PaneMultiSelect`, `PaneCombobox`, `PaneCommand`, `PaneCheckbox`, `PaneRadioGroup`, `PaneSwitch`, `PaneSlider`, `PaneDatePicker`, `PaneColorPicker`
- **Data & display:** `PaneCard`, `PaneDataTable`, `PaneTable`, `PaneSortable`, `PaneList`, `PaneTree`, `PaneBadge`, `PaneAvatar`, `PaneKbd`, `PaneEmpty`, `PaneStat`, `PaneRichText`, `PaneMarkdown`, `PaneCodeBlock`, `PaneCarousel`
- **Overlays & feedback:** `PaneDialog`, `PaneAlertDialog`, `PaneDrawer`, `PaneSheet`, `PanePopover`, `PaneTooltip`, `PaneHoverCard`, `PaneAlert`, `PaneToastHost`, `PaneProgress`, `PaneSkeleton`, `PaneSpinner`
- **Layout & navigation:** `PaneScaffold`, `PaneWorkspace`, `PaneMasterDetail`, `SplitPane`, `AdaptivePane`, `PaneMultiSplit`, `PaneGrid`, `PaneTabs`, `PaneDocumentTabs`, `PaneAccordion`, `PaneBreadcrumb`, `PanePagination`, `PaneSidebar`, `PaneNavRail`, `PaneNavigationMenu`, `PaneSteps`
- **Workspace, AI & media:** `PaneComposer`, `PaneMessage`, `PaneMessageScroller`, `PaneBubble`, `PaneCitations`, `PaneAttachment`, `PaneEmojiPicker`, `PanePrompt`, `PaneModelPicker`, `PaneThinkingOrbs`, `PaneTrace`, `PaneAsyncImage`, `PaneMediaGallery`, `PaneImageViewer`, `PaneVideoPreview`
- **Charts & visualization:** `PaneLineChart`, `PaneBarChart`, `PaneAreaChart`, `PanePieChart`, `PaneDonutChart`, `PaneScatterChart`, `PaneRadarChart`, `PaneHeatmapChart`, `PaneSankeyChart`, `PaneTreemapChart`, `PaneCandlestickChart`, `PaneLiveLineChart` — plus **23 chart pages** at [`/charts/`](https://ktpane.aporia.top/charts/)

Explore related sections of the site: [Layouts](https://ktpane.aporia.top/layouts/) (7 interactive layout labs), [Blocks](https://ktpane.aporia.top/blocks/) (6 composed app patterns with copyable `App.kt`), [Themes](https://ktpane.aporia.top/themes/) (accent colors, density, radius and typography), and the [Kotlin SDK reference](https://ktpane.aporia.top/sdk/) (10 pages with permission previews).

## Templates

Each project needs a new or empty directory. Names use 1–64 lowercase ASCII letters, digits or hyphens, starting with a letter and ending with a letter or digit.

| Command | What you get |
| --- | --- |
| `ktpane new hello --template minimal` | Window title input and button calling the native host. This is the default. |
| `ktpane new studio --template desktop` | Resizable pane dividers, theme switching and a live editing preview. |
| `ktpane new notes --template editor` | Text editing with Open / Save As and unsaved-changes close confirmation; enables `documents`. |
| `ktpane new gallery --template showcase` | Offline Showcase of the component catalog for system WebView checks and regression tests. |

See [`/templates/`](https://ktpane.aporia.top/templates/) to compare templates online.

## Connect an existing project

Already have a Kotlin Toolchain project with a top-level `wasm-js/app` module? Preview the host changes before applying them (omit `--module` when there is only one eligible module):

```sh
ktpane init --module webApp --dry-run
ktpane init --module webApp
ktpane dev
```

`init` keeps your Kotlin entry point and adds local UI and SDK modules, fonts and licenses, a Tauri host and runtime files, recording the module in `ktpane.toml`. If it cannot safely edit your YAML or finds conflicting files, it stops and explains why.

## Grant desktop access

Grant only what your app uses to the local `main` window. Every command supports `--dry-run` to preview permission changes; rebuild the host afterwards to apply them.

```sh
ktpane add documents --dry-run
ktpane add documents
```

| Command | Access granted |
| --- | --- |
| `ktpane add documents` | Open and save UTF-8 text with native file pickers (`ktpane_open_text`, `ktpane_save_text_as`). |
| `ktpane add dialog` | Show native message and confirmation dialogs. |
| `ktpane add clipboard` | Read and write plain text on the system clipboard. |

Changing the window title is included in the default host permissions. Font host commands for `PaneFontMode.Default` are merged additively by templates and upgrades. See the [SDK guide](docs/sdk.md) for custom Rust commands ([example](examples/custom-command/README.md)) and close-status handling.

## Commands

Run inside an app directory, or pass `--project PATH` to any command. Run one build or watch session per project at a time.

| Command | What it does |
| --- | --- |
| `ktpane new <dir> [--template …]` | Generate a self-contained project offline from files embedded in the CLI. |
| `ktpane init [--module …]` | Add a Tauri host to an existing Kotlin Toolchain `wasm-js/app` module without replacing `App.kt`. |
| `ktpane doctor [--build]` | Check local tools, framework identity, upgrade conflicts and bundle settings. |
| `ktpane dev [--fast] [--no-watch]` | Watch Kotlin, resources and host files; reload the page on save or rebuild the host after normal close. |
| `ktpane preview` | Serve a loopback browser preview with automatic reload and no desktop capabilities. |
| `ktpane web` | Compile Debug frontend assets into `build/ktpane/web/` and exit. |
| `ktpane build [--no-bundle]` | Build release frontend and host executable; run Tauri bundling unless `--no-bundle` is given. |
| `ktpane add <capability>` | Grant `documents`, `dialog` or `clipboard` to the local `main` window (`--dry-run` supported). |
| `ktpane upgrade [--dry-run]` | Compare installed CLI framework files with `ktpane.lock` and local edits; apply non-conflicting updates. |
| `ktpane clean [--dry-run]` | Remove staged KtPane web assets while keeping Kotlin caches and Rust outputs. |

A few things worth knowing:

- **Native restarts wait for a clean close.** When the CLI reports `Native changes pending`, quit the window normally so it rebuilds without losing unsaved work; Ctrl+C ends the session immediately.
- **Frontend reloads reset in-memory state unless saved.** Use [`rememberDevSnapshot`](docs/ui.md) to preserve fields across reloads. Notes restores drafts, selection, theme, font size and pane widths.
- **Verify releases and upgrades.** Release builds write SHA-256 digests to `build/ktpane/release-assets.json`. Back up your project before `ktpane upgrade` (customized entry points and conflicting edits stop the upgrade rather than being overwritten), and configure packaging targets with `bundle.targets` in `src-tauri/tauri.conf.json`.

Deeper guides: [Usage design & fast-dev tuning](docs/usage.md) · [SDK & close protection](docs/sdk.md) · [UI components & fonts](docs/ui.md) · [Architecture](docs/desktop-tooling.md) · [Packaging the CLI](docs/packaging.md)

## Project status and platform support

Current release: **`1.2.0-alpha.5`** ([changelog](CHANGELOG.md)). KtPane is under active development; APIs and templates can change between preview releases.

- **macOS on Apple silicon** — Primary development platform. Verified for standalone project generation, window title IPC, in-process frontend reloads, `.app` builds, and manual Pinyin input in the Compose pane of the [IME lab](docs/ui-and-ime.md).
- **Linux ARM64** — Installed Notes from a `.deb` in an isolated Debian desktop and tested cancel, open, save-as and reopen with the GTK file picker offline (installer results apply to 1.0).
- **Windows** — Experimental; desktop execution, macOS native file picker interaction and IME candidate placement across display scale factors remain unverified. See [compatibility](docs/compatibility.md), [verification records](docs/verification.md) and the [roadmap](docs/roadmap.md).
- **Fonts boundary** — Host system font extraction passes CoreText unit tests on macOS; the end-to-end desktop `invoke` path was verified with a simulated bridge rather than a launched desktop window, and Windows/Linux font discovery is untested on real machines. Details in the [font guide](docs/fonts.md).
- **Examples** — [Fieldnotes and Studio](examples/workbench/README.md) exercise local relays and an isolated local Harness SDK process with deterministic loopback replies, without public network calls or paid model usage. Earlier baselines: [1.1.0-rc.1](docs/rc-1.md), [alpha.3 record](docs/alpha3-1.2.md).

## Contributing and community

Contributions of every size are welcome — bug reports, component proposals, docs fixes and code.

- **[Contributing guide](CONTRIBUTING.md)** — setup, local checks (`cargo test --locked`, `node --test tests/compose-ime.test.mjs`, website checks), layering rules and verification standards.
- **[Code of Conduct](CODE_OF_CONDUCT.md)** — community expectations and private reporting.
- **[Report a bug](https://github.com/ktpane/ktpane/issues/new?template=bug_report.yml)** · **[Request a feature](https://github.com/ktpane/ktpane/issues/new?template=feature_request.yml)** — issue templates are enabled; Discussions are not currently open, so questions and proposals are welcome in issues.
- **[AGENTS.md](AGENTS.md)** — our working agreement on replication research, layering and evidence levels (L0–L5). CI (`.github/workflows/verify.yml`) runs manually via `workflow_dispatch`.

## Security

Please report security vulnerabilities **privately** through [GitHub Private Vulnerability Reporting](https://github.com/ktpane/ktpane/security/advisories/new), not in public issues. See [SECURITY.md](SECURITY.md) for supported versions, scope and the desktop permission model.

## License

KtPane's own code is licensed under [Apache-2.0](LICENSE). See [NOTICE](NOTICE) for the Kotlin wrapper and font licenses, and [font provenance](docs/fonts-provenance.json) for bundled script packs.

[Panel UI](https://github.com/panel-ui/PanelUI) and [shadcn/ui](https://github.com/shadcn-ui/ui) are both MIT-licensed projects and independent sources of design inspiration — see [Design references and acknowledgements](#design-references-and-acknowledgements).
