# Contributing to KtPane

Thanks for helping build KtPane! Bug reports, component proposals, documentation fixes and pull requests are all welcome. By participating, you agree to our [Code of Conduct](CODE_OF_CONDUCT.md).

KtPane is currently in the **`1.2.0-alpha.x` preview series**: APIs, templates and theme tokens are still evolving. For security vulnerabilities, do not open a public issue — follow [SECURITY.md](SECURITY.md).

## Where things live

| Path | Responsibility |
| --- | --- |
| `kotlin/ktpane-ui/` | Compose Multiplatform UI components, theme tokens (`PaneColors`, `PaneMetrics`) and fonts. Shipped into generated projects as a local source module. |
| `kotlin/ktpane-sdk/` | Typed Kotlin API for desktop capabilities (`KtPane`), host results, streams and cancellation. |
| `runtime/web/` | WebView bridge: IME composition, media, fonts and runtime bootstrap. |
| `src/`, `build.rs` | Rust CLI (`new`, `init`, `dev`, `preview`, `build`, `add`, `upgrade`, `doctor`) and embedded project assets. |
| `templates/` | Base host files, app templates (`minimal`, `desktop`, `editor`, `showcase`) and UI library sources embedded by the CLI. |
| `examples/` | Standalone consumers: `ime-lab`, `workbench` (Fieldnotes and Studio) and `custom-command`. |
| `website/` | Static documentation site, live component catalog, themes, blocks and component map. |
| `docs/` | Architecture, usage, compatibility, font guides, acceptance records and replication research. |
| `tests/` | Rust, Node and Python tests for the CLI, upgrade snapshots, IME bridge, website and workbenches. |

## Setting up

You need:

- Rust and Cargo **1.89+** to build the CLI, **1.92+** for generated desktop hosts.
- The [Tauri 2 prerequisites](https://v2.tauri.app/start/prerequisites/) for your OS (and Tauri CLI 2 for packaging).
- Python **3.11+** for website scripts and `node` (with Wasm GC support) for runtime and bridge tests.

Build and install the CLI locally from the repository root:

```sh
cargo install --locked --path .
ktpane --help
```

Generated projects use the Kotlin Toolchain (first builds may download Kotlin Toolchain 0.15.0, a JDK, pnpm and dependencies). Builds execute project wrapper scripts and Cargo build scripts — only run them in projects you trust.

## Local checks

CI (`.github/workflows/verify.yml`) runs on **manual `workflow_dispatch` only**, not automatically on push or pull request. Please run the relevant checks locally and list the exact commands and results in your PR description:

```sh
cargo +stable fmt --all -- --check
cargo +stable clippy --locked --all-targets -- -D warnings
cargo test --locked
node --test tests/compose-ime.test.mjs
```

Depending on what you touch, also run the corresponding tests in `tests/` (for example upgrade checks in `tests/upgrade_rc.py` and `tests/upgrade.py`, packaging checks in `tests/packaging.py`, or the Python unit tests `tests/test_*.py`).

For website, component catalog or documentation changes, rebuild and check the static site locally before submitting:

```sh
python3 -B website/build.py
python3 -B website/check.py
```

To preview the site in a browser (no Cloudflare account needed):

```sh
python3 -B website/deploy.py build
python3 -B website/deploy.py dev --port 60605
```

See [website/README.md](website/README.md) for the live catalog, thumbnails and browser journey checks. Component catalog source snippets are checked by hash against the compiled Kotlin sources, so run the build and check scripts rather than editing generated pages by hand.

## Design and layering expectations

These rules come from the project's working agreement in [AGENTS.md](AGENTS.md):

- **Keep reusable modules free of product specifics.** Put reusable UI behavior in `ktpane-ui`, typed host capabilities in `ktpane-sdk`, and WebView bridges in `runtime/web`. Application protocols, settings policies, business strings and fixed page dimensions belong in the app or template, not hardcoded inside a public component.
- **Preserve compatibility.** Keep existing public signatures working, or document the migration path. New Kotlin parameters need defaults and KDoc, and `ktpane.lock` / upgrade snapshots must stay consistent (see `ktpane upgrade --dry-run`).
- **Sync the whole component surface.** When adding or changing a component, update its KDoc, `website/data/*.json` examples and parameter docs, and the Showcase or catalog preview as described in [website/README.md](website/README.md). Check that the live parameters match the code.
- **Be honest about verification levels.** Distinguish offline replay, simulated bridges, real protocol/host IPC and real external services. A successful Wasm compile, a static screenshot or a simulated bridge does not prove desktop IPC or a business loop works end to end. In reports and PRs, mark untested, blocked and intentionally excluded cases separately. Our research and acceptance tiers (**L0** missing → **L5** original-reference comparison with independent reuse) are defined in [AGENTS.md](AGENTS.md).

## Components inspired by Panel UI or shadcn/ui

KtPane's component library draws heavily on [Panel UI](https://github.com/panel-ui/PanelUI) and [shadcn/ui](https://github.com/shadcn-ui/ui) (see the *Acknowledgements & design references* section in the README and the live [component map](https://ktpane.aporia.top/docs/component-map/)).

If your issue or PR proposes a component, variant or pattern inspired by one of them:

1. **Link the reference.** Mention which component and aspect you are drawing from (composition model, trigger behavior, density/radius tokens, parameter defaults, etc.). Note where KtPane intentionally differs because it targets Compose Multiplatform and desktop WebViews rather than React/Tailwind.
2. **Write idiomatic Compose Kotlin.** Do not paste React/TSX code into `ktpane-ui`. Study the design and implement it with Compose state, `Modifier`s, semantics and `PaneColors`/`PaneMetrics` tokens. Both upstream projects are MIT-licensed; if any upstream text or code snippet is included verbatim, retain its license notice in [NOTICE](NOTICE).
3. **Consider the mapping.** Check whether `website/comparison.py` (the `/docs/component-map/` table) should gain a mapping entry, and whether the component needs keyboard navigation, Esc-to-dismiss and focus restoration consistent with the rest of the catalog.

## Pull requests

- Use a short, imperative English commit message (e.g. `Add keyboard dismissal to PanePopover`).
- Fill in the PR template: what changed, which layer owns it, what you verified and what remains untested.
- Remove personal paths, account names, credentials and private text from screenshots, logs and fixtures.
- Keep PRs focused on one concern. If a change spans UI, SDK and host layers, explain why all three must move together.
