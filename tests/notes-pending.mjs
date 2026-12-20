// Integration companion to notes-smoke.mjs. Run on macOS/Linux with Playwright
// on Node's search path and a local Chrome installation. The CLI and Wasm are
// real. A stub Rust tool and synthetic IPC keep file dialogs and input local.
import assert from "node:assert/strict";
import { spawn, execFileSync } from "node:child_process";
import { once } from "node:events";
import { appendFileSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { createRequire } from "node:module";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { setTimeout as pause } from "node:timers/promises";

const { chromium } = createRequire(import.meta.url)("playwright");
const smokeSource = readFileSync(new URL("notes-smoke.mjs", import.meta.url), "utf8");
const { default: smoke } = await import("data:text/javascript," + encodeURIComponent("export default " + smokeSource));
const cli = resolve(process.argv[2]);
const work = mkdtempSync(join(tmpdir(), "ktpane-pending-"));
const app = join(work, "notes");
let browser, watcher, exited;
try {
  execFileSync(cli, ["new", app, "--template", "editor"]);
  const script = (name, body) => writeFileSync(name, "#!/bin/sh\nset -eu\n" + body, {mode: 0o700});
  script(join(work, "cargo"), 'printf \'{"reason":"compiler-artifact","target":{"kind":["bin"]},"executable":"%s/host"}\\n\' "$PWD"');
  script(join(app, "host"), 'echo "TEST_PID $$"\nwhile [ ! -e approve ]; do sleep .1; done\nrm -f approve');
  watcher = spawn(cli, ["dev"], { cwd: app, detached: true, env: {...process.env, PATH: work + ":" + process.env.PATH} });
  exited = once(watcher, "exit");
  let log = "";
  const receive = chunk => { log += chunk; process.stdout.write(chunk); };
  watcher.stdout.on("data", receive);
  watcher.stderr.on("data", receive);
  const hosts = () => Array.from(log.matchAll(/^TEST_PID (\d+)/gm), match => Number(match[1]));
  const until = async (check, seconds) => {
    const end = Date.now() + seconds * 1000;
    while (!check()) {
      assert.equal(watcher.exitCode, null);
      assert.ok(Date.now() < end, "Watcher timeout");
      await pause(100);
    }
  };
  await until(() => hosts().length === 1, 600);
  const origin = log.match(/^Preview  (http:\/\/127\.0\.0\.1:\d+)/m)[1];
  const first = hosts()[0];
  browser = await chromium.launch({channel: "chrome"});
  const context = await browser.newContext();
  const page = await context.newPage();
  await page.goto(origin);
  const phases = [];
  console.log(await smoke(page, async phase => {
    phases.push(phase);
    if (phase === "save" || phase === "dirty") {
      appendFileSync(join(app, "src-tauri/src/main.rs"), "\n// " + phase + "\n");
    } else {
      const path = join(app, "src-tauri/capabilities/main.json");
      const data = JSON.parse(readFileSync(path));
      const grant = phase === "picker" ? "core:window:allow-center" : "core:window:allow-minimize";
      assert.ok(data.permissions.includes(grant));
      data.permissions = data.permissions.filter(value => value !== grant);
      writeFileSync(path, JSON.stringify(data));
    }
    await until(() => log.includes("Native changes pending"), 30);
    if (phase === "save") appendFileSync(join(app, "webApp/src/App.kt"), "\n// queued\n");
    await pause(500);
    assert.deepEqual(hosts(), [first]);
    process.kill(first, 0);
    assert.equal(await (await fetch(origin + "/__ktpane/revision")).text(), "1");
    console.log("Pending with original host and page during " + phase);
  }));
  assert.deepEqual(phases, ["save", "picker", "dirty", "composition"]);
  await browser.close();
  browser = null;
  writeFileSync(join(app, "approve"), "");
  await until(() => hosts().length === 2, 420);
  await pause(1000);
  assert.equal(await (await fetch(origin + "/__ktpane/revision")).text(), "2");
  assert.equal(hosts().length, 2);
  assert.equal(log.split("Native changes pending").length, 2);
  console.log("PASS queued Kotlin + Rust + permission edits, one approved restart");
} finally {
  if (browser) await browser.close();
  if (watcher && watcher.exitCode === null) watcher.kill("SIGTERM");
  if (exited) await exited;
  rmSync(work, {recursive:true, force:true});
}
