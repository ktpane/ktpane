// Run from a checkout with: node tests/native_documents/run.mjs target/debug/ktpane
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { chmodSync, cpSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const fixture = dirname(fileURLToPath(import.meta.url));
const windows = process.platform === "win32";
const cli = resolve(process.argv[2] ?? ("target/debug/ktpane" + (windows ? ".exe" : "")));
const temp = mkdtempSync(join(tmpdir(), "ktpane-documents-"));
const app = join(temp, "ktpane-documents-test");
const host = join(app, "src-tauri");
const docs = join(temp, "test-docs");
const selected = join(docs, "保存的笔记.txt");
const protectedFile = join(docs, "readonly.txt");
const text = '你好，KtPane 👋\r\n"引号"与\\反斜杠\n';

// Compile the generated project's SDK in a headless Wasm entry point.
// Leave its Compose entry point and resources out of this test.
function buildWasm() {
  const dir = join(temp, "driver");
  mkdirSync(join(dir, "webApp/src"), { recursive: true });
  const wrapper = windows ? "kotlin.bat" : "kotlin";
  cpSync(join(app, wrapper), join(dir, wrapper));
  cpSync(join(app, "ktpane-sdk"), join(dir, "ktpane-sdk"), { recursive: true });
  cpSync(join(fixture, "Main.kt"), join(dir, "webApp/src/Main.kt"));
  writeFileSync(join(dir, "project.yaml"), "modules:\n  - ktpane-sdk\n  - webApp\n");
  writeFileSync(join(dir, "webApp/module.yaml"), "product: wasm-js/app\ndependencies:\n  - ../ktpane-sdk\n");
  const args = ["build", "-m", "webApp"];
  if (windows) args.unshift("/d", "/c", wrapper);
  execFileSync(windows ? "cmd.exe" : "./kotlin", args, { cwd: dir, stdio: "inherit" });
  const web = join(dir, "build/tasks/_webApp_buildWasmJsAppWasmJsDebug");
  cpSync(web, join(app, "build/ktpane/web"), { recursive: true });
  return pathToFileURL(join(web, "webApp.mjs")).href;
}

function replace(path, before, after) {
  const source = readFileSync(path, "utf8");
  assert(source.includes(before), "Generated host changed. Missing " + before + " in " + path);
  writeFileSync(path, source.replaceAll(before, after));
}

function buildHost() {
  // Only edit the temporary generated copy. Keep generate_handler!, the
  // command definitions, build script, capabilities and serialization intact.
  const src = join(host, "src");
  const main = join(src, "main.rs");
  cpSync(join(fixture, "test_host.rs"), join(src, "test_host.rs"));
  replace(main, "mod documents;", "mod documents;\nmod test_host;");
  replace(main, "tauri::Builder::default()", "let app = tauri::test::mock_builder()");
  replace(main, ".run(tauri::generate_context!())", ".build(tauri::generate_context!())");
  replace(main, '.expect("failed to run application");', ".unwrap();\n    test_host::run(app);");
  for (const file of ["documents.rs", "desktop.rs", "dialog.rs"]) {
    replace(join(src, file), "tauri::WebviewWindow", "tauri::WebviewWindow<tauri::test::MockRuntime>");
  }
  const module = join(src, "documents.rs");
  replace(module, "rfd::AsyncFileDialog", "crate::test_host::Picker");
  assert(!readFileSync(module, "utf8").includes("rfd::AsyncFileDialog"));
  const output = execFileSync("cargo", [
    "test", "--no-run", "--locked", "-j", process.env.CARGO_BUILD_JOBS || "2", "--bin", "ktpane-documents-test",
    "--features", "custom-protocol", "--message-format=json-render-diagnostics",
  ], { cwd: host, stdio: ["ignore", "pipe", "inherit"], encoding: "utf8", maxBuffer: 32 << 20 });
  const binaries = output.trim().split("\n").map(line => JSON.parse(line))
    .filter(x => x.reason === "compiler-artifact" && x.executable && x.profile.test);
  assert.equal(binaries.length, 1, "Expected exactly one Tauri test host");
  return binaries[0].executable;
}

const open = "ktpane_open_text";
const save = "ktpane_save_text_as";
const cases = [
  ["save", save, { name: "保存的笔记.txt" }],
  ["open", open, { name: "保存的笔记.txt", text }],
  ["cancel-open", open, { status: "cancelled" }],
  ["cancel-save", save, { status: "cancelled" }],
  ["read-only", save, { status: "denied" }],
  ["bad-utf8", open, { status: "failed", message: "Expected a UTF-8 text file" }],
  ["bad-name", save, { status: "failed", message: "Suggest a filename without a directory" }],
  ["oversized-open", open, { status: "failed", message: "The document exceeds 8 MiB" }],
  ["oversized-save", save, { status: "failed", message: "The document exceeds 8 MiB" }],
  ["other-window", open, /not allowed/],
  ["remote", save, /not allowed/],
];

async function verify(wasm, executable) {
  mkdirSync(docs);
  writeFileSync(selected, "previous contents");
  writeFileSync(protectedFile, "preserve");
  chmodSync(protectedFile, 0o444);
  writeFileSync(join(docs, "invalid.txt"), Buffer.from([0xff]));
  writeFileSync(join(docs, "oversized.txt"), Buffer.alloc(8 * 1024 * 1024 + 1, 0x41));
  let cursor = 0;
  function invoke(command, args) {
    const [scenario, expectedCommand, expected] = cases[cursor];
    assert.equal(command, expectedCommand);
    // The page cannot choose the path. Even unexpected IPC fields must not
    // redirect a write or make a cancelled dialog read the proposed file.
    const request = { ...args, path: join(docs, "unexpected.txt") };
    const output = execFileSync(executable, ["--exact", "test_host::invoke_once", "--nocapture"], {
      cwd: docs, input: JSON.stringify(request), encoding: "utf8", timeout: 15000,
      env: { ...process.env, KTPANE_TEST_CASE: scenario, KTPANE_TEST_COMMAND: command },
    });
    const line = output.match(/^KTPANE_(OK|ERR) (.*)$/m);
    assert.ok(line, output);
    const value = JSON.parse(line[2]);
    if (expected instanceof RegExp) assert.match(value, expected);
    else assert.deepEqual(value, expected);
    const success = scenario === "save" || scenario === "open";
    assert.equal(line[1], success ? "OK" : "ERR");
    assert.deepEqual(readFileSync(selected), Buffer.from(text));
    assert.equal(readFileSync(protectedFile, "utf8"), "preserve");
    assert.deepEqual(readdirSync(docs).sort(), ["invalid.txt", "oversized.txt", "readonly.txt", "保存的笔记.txt"]);
    cursor++;
    console.log("Document IPC passed", scenario);
    return success ? Promise.resolve(value) : Promise.reject(value);
  }
  globalThis.__TAURI__ = { core: { invoke } };
  await import(wasm);
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(cursor, cases.length);
  assert.equal(globalThis.documentTestPassed, true, "Kotlin did not receive the expected DesktopResult values");
}

try {
  execFileSync(cli, ["new", app, "--template", "editor"], { stdio: "inherit" });
  await verify(buildWasm(), buildHost());
} finally {
  rmSync(temp, { force: true, recursive: true });
}
