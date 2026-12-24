# Security Policy

## Supported versions

KtPane is currently in a preview (`alpha`) release series. Security fixes land on `main` and in the latest preview release.

| Version | Supported |
| --- | --- |
| Latest `main` and the newest preview (`1.2.0-alpha.5` at the time of writing) | Yes |
| Older `1.2.0-alpha.*` previews and `1.x` pre-releases | No — please upgrade with `ktpane upgrade` after backing up your project |

## Reporting a vulnerability

**Please do not open a public issue for security vulnerabilities.** Public issues, PoC scripts and exploit details stay indexed even after deletion.

Report privately through GitHub's Private Vulnerability Reporting:

👉 **[Open a private security advisory](https://github.com/ktpane/ktpane/security/advisories/new)** (or go to the repository's **Security** tab → **Advisories** → **Report a vulnerability**). Only maintainers can see your report.

If you cannot use that form for some reason, contact [`@ic-timon`](https://github.com/ic-timon) privately through GitHub to arrange a private channel, without posting exploit details publicly.

A useful report includes:

- Affected component and version: CLI version (`ktpane --version` or `Cargo.toml`), commit SHA, UI/SDK package, or website URL.
- Environment: operating system and architecture, system WebView version (WebKit/WKWebView on macOS, WebView2 on Windows, WebKitGTK on Linux), display scale factor.
- Minimal reproduction steps or sample project and what an attacker can do that they should not be able to do.
- Suggested mitigations or patch ideas, if you have them.

We review reports on a best-effort basis, will confirm receipt and coordinate disclosure once a fix or mitigation is available. Please give us reasonable time to release a fix before publishing details.

## Scope and security model notes

Understanding these boundaries helps decide whether a behavior is a vulnerability:

- **Desktop permissions (Tauri ACL).** Each window can only invoke native commands allowed by its capability files in `src-tauri/capabilities/`. The CLI's `ktpane add` grants specific capability sets (`documents`, `dialog`, `clipboard`, font host commands) additively. If code in a window can invoke a host capability it was **not** granted — or `ktpane add` silently widens permissions beyond what it documents — that is in scope for a security report.
- **CLI executes project build logic.** `ktpane new`, `ktpane init`, `ktpane dev` and `ktpane build` run the project's Kotlin wrapper scripts, Cargo build scripts and the Kotlin toolchain. KtPane projects are **not** a sandbox for untrusted source code; running these commands inside a malicious repository executes that repository's code by design. However, unexpected command execution *outside* an action that builds or initializes code (or escaping `ktpane add --dry-run` without `--dry-run` write paths) is worth reporting.
- **Path traversal in project generation and upgrades.** `ktpane new` and `ktpane upgrade` write files into a destination directory and should refuse or preserve conflicting local files according to `ktpane.lock`. Writing outside the target project root from a crafted manifest or template entry is a security bug.
- **Offline fonts and network egress.** Bundled and script-pack fonts load from the app's own origin (`web-static/fonts/`, SHA-256 checked) and do not contact `fonts.gstatic.com`. If default configuration silently loads fonts or scripts from unexpected third-party origins, please report it.
- **Examples and offline workbenches.** Examples under `examples/` (such as Fieldnotes and Studio) use isolated local test identities, local relays and loopback providers by default and make no paid model calls. If default behavior transmits local data to public services unexpectedly, report it.
- **Secrets in this repository.** If you find a credential, token or private key accidentally committed to this repository, report it through the private advisory link above rather than quoting the secret in a public issue.
