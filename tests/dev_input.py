"""Instrument a disposable --foreground fixture for an app-local macOS key.

The field first appears after the normal Compose frame acknowledgement. The
only text-state writer is PaneTextField.onValueChange. A document listener
observes a trusted WebKit keydown without creating or dispatching DOM events.
The Rust host directs one key down/up pair to its own main NSWindow. Neither
global keyboard posting nor user accessibility permissions are involved.
"""

IMPORTS = """
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import dev.ktpane.sdk.DesktopResult
import dev.ktpane.sdk.KtPane
import dev.ktpane.ui.PaneTextField
import dev.ktpane.ui.PaneTheme
"""

KOTLIN = '''
private fun armInput(): Boolean = js("""
    (() => {
      let field = document.activeElement;
      while (field?.shadowRoot?.activeElement) field = field.shadowRoot.activeElement;
      if (!document.hasFocus() || document.visibilityState !== 'visible' ||
          !field?.matches('.compose-backing-field,textarea,input')) return false;
      window.ktpaneProbeTrusted = false;
      window.addEventListener('keydown', event => {
        window.ktpaneProbeTrusted = event.isTrusted && event.key === '7' &&
          !event.repeat && event.composedPath()[0] === field;
      }, {capture: true, once: true});
      return true;
    })()
""")
private fun trustedInput(): Boolean = js("window.ktpaneProbeTrusted === true")

private suspend fun inputSignal(title: String) {
    check(KtPane.window.setTitle(title) is DesktopResult.Ok)
}

@Composable
private fun InputProbe() {
    val target = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    PaneTheme {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
            PaneTextField(value = text, onValueChange = { text = it },
                modifier = Modifier.width(140.dp).focusRequester(target)
                    .onFocusChanged { focused = it.isFocused }, placeholder = "Input probe")
        }
    }
    LaunchedEffect(Unit) {
        target.requestFocus()
        repeat(30) {
            withFrameNanos { }
            if (focused && text.isEmpty() && armInput()) {
                inputSignal("Send/" + benchmarkLabel)
                return@LaunchedEffect
            }
        }
        inputSignal("InputFail/" + benchmarkLabel + "/focus")
    }
    LaunchedEffect(text) {
        if (text.isEmpty()) return@LaunchedEffect
        withFrameNanos { }
        val problem = when {
            text != "7" -> "value"
            !trustedInput() -> "untrusted"
            !focused || visibility() != "visible" -> "focus"
            else -> null
        }
        if (problem == null) {
            inputSignal("Input/" + benchmarkLabel + "/" + text + "/trusted/" + visibility())
        } else {
            inputSignal("InputFail/" + benchmarkLabel + "/" + problem)
        }
    }
}
'''

RUST = """
// Limit each visible frame to one arm and at most one native key.
enum InputState {
    Armed(String),
    Sent(String, std::time::Instant),
}
static INPUT: std::sync::Mutex<Option<InputState>> = std::sync::Mutex::new(None);

fn send_digit<R: tauri::Runtime>(view: &tauri::WebviewWindow<R>, label: &str)
    -> Result<(), &'static str>
{
    use objc2_app_kit::{NSEvent, NSEventModifierFlags, NSEventType, NSWindow,
                         NSWindowOcclusionState, NSWorkspace};
    use objc2_foundation::{NSPoint, NSProcessInfo, NSString};
    let pid = std::process::id();
    let front = NSWorkspace::sharedWorkspace().frontmostApplication()
        .is_some_and(|app| app.processIdentifier() == pid as i32);
    if !front || view.label() != "main" || !view.is_focused().unwrap_or(false) {
        return Err("inactive");
    }
    let ptr = view.ns_window().map_err(|_| "window")?;
    // SAFETY: Tauri owns its NSWindow. The borrow is scoped to this main-thread callback.
    let win = unsafe { ptr.cast::<NSWindow>().as_ref() }.ok_or("window")?;
    if !win.isKeyWindow() || !win.isVisible() || !win.isOnActiveSpace() ||
        !win.occlusionState().contains(NSWindowOcclusionState::Visible) {
        return Err("offscreen");
    }
    let key = NSString::from_str("7");
    let make = |kind| NSEvent::keyEventWithType_location_modifierFlags_timestamp_windowNumber_context_characters_charactersIgnoringModifiers_isARepeat_keyCode(
        kind, NSPoint::ZERO, NSEventModifierFlags::empty(),
        NSProcessInfo::processInfo().systemUptime(), win.windowNumber(), None,
        &key, &key, false, 0x1a,
    ).ok_or("event");
    let down = make(NSEventType::KeyDown)?;
    let up = make(NSEventType::KeyUp)?;
    {
        let mut state = INPUT.lock().unwrap();
        if !matches!(&*state, Some(InputState::Armed(s)) if s == label) {
            return Err("not-armed");
        }
        println!("KEY {pid} {label}");
        *state = Some(InputState::Sent(label.into(), std::time::Instant::now()));
    }
    win.sendEvent(&down);
    win.sendEvent(&up);
    Ok(())
}

fn probe_input<R: tauri::Runtime>(window: &tauri::WebviewWindow<R>, title: &str) {
    let pid = std::process::id();
    let Some((prefix, tail)) = title.split_once('/') else { return };
    let (label, detail) = tail.split_once('/').unwrap_or((tail, ""));
    if !label.strip_prefix("KtPane ").is_some_and(|s|
        s.len() == 6 && s.bytes().all(|b| b.is_ascii_digit())) { return; }
    match prefix {
        "Bench" => *INPUT.lock().unwrap() = None,
        "Frame" if detail == "visible" => {
            *INPUT.lock().unwrap() = Some(InputState::Armed(label.into()));
        }
        "Send" => {
            let view = window.clone();
            let version = label.to_owned();
            if window.run_on_main_thread(move || {
                if let Err(reason) = send_digit(&view, &version) {
                    println!("INPUT_FAIL {pid} {version} {reason}");
                }
            }).is_err() {
                println!("INPUT_FAIL {pid} {label} main-thread");
            }
        }
        "Input" => {
            let actual = window.title().unwrap_or_default();
            let end = std::time::Instant::now();
            let mut state = INPUT.lock().unwrap();
            if let Some(InputState::Sent(version, start)) = &*state {
                if version == label && actual == title && detail == "7/trusted/visible" {
                    println!("INPUT {pid} {actual} {}", end.duration_since(*start).as_micros());
                    *state = None;
                    return;
                }
            }
            println!("INPUT_FAIL {pid} {label} readback");
        }
        "InputFail" => {
            println!("INPUT_FAIL {pid} {label} {detail}");
        }
        _ => (),
    }
}
"""


def _replace(text, old, new):
    if text.count(old) != 1:
        raise ValueError(f"Expected one foreground benchmark marker {old!r}")
    return text.replace(old, new)


def instrument_input(app, main, host, code):
    """Call after instrument_window, before fingerprinting the fixture."""
    manifest = app / "src-tauri/Cargo.toml"
    toml = _replace(
        manifest.read_text(),
        '"NSWindow", "libc"] }',
        '"NSWindow", "libc", "NSEvent", "NSGraphicsContext"] }\n'
        'objc2-foundation = { version = "0.3", default-features = false, '
        'features = ["std", "NSString", "NSGeometry", "NSProcessInfo"] }',
    )
    kotlin = _replace(
        main.read_text(), "package dev.ktpane.app", "package dev.ktpane.app\n" + IMPORTS
    )
    kotlin = _replace(
        kotlin,
        "            App()",
        "            App()\n"
        "            val testInput = remember { mutableStateOf(false) }\n"
        "            if (testInput.value) InputProbe()",
    )
    anchor = 'setTitle("Frame/" + benchmarkLabel + "/" + state) is dev.ktpane.sdk.DesktopResult.Ok)'
    kotlin = _replace(
        kotlin, anchor, anchor + "\n                testInput.value = true"
    )
    native = '    if title.starts_with("Frame/") {'
    rust = _replace(
        host.read_text(), native, "    probe_input(&window, &title);\n" + native
    )
    manifest.write_text(toml)
    main.write_text(kotlin + KOTLIN)
    host.write_text(rust + RUST)
    return code
