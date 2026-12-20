// Exercise the exact script injected by the dev server, with virtual time and HTTP.
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { setImmediate } from "node:timers/promises";
import { runInNewContext } from "node:vm";

const source = readFileSync(new URL("../src/watch.rs", import.meta.url), "utf8");
const client = source.match(/const CLIENT: &str = r#"([\s\S]*?)"#;/)[1];
const changes = "/__ktpane/changes/1";
const poll = "/__ktpane/revision";

function start() {
  const window = new EventTarget();
  const timers = new Map();
  const requests = [];
  let reloads = 0;
  runInNewContext(client, {
    window, AbortController, Event, URL, performance,
    document: { currentScript: { src: "http://localhost/__ktpane/reload.js?v=1" } },
    addEventListener: window.addEventListener.bind(window),
    dispatchEvent: window.dispatchEvent.bind(window),
    location: { reload() { reloads++; } },
    setInterval() {}, // App-ready reporting is independent.
    setTimeout(fn, ms) { timers.set(ms, fn); return ms; },
    clearTimeout(ms) { timers.delete(ms); },
    fetch(path, { signal }) {
      return new Promise((resolve, reject) => {
        signal.addEventListener("abort", () => reject(signal.reason));
        requests.push({ path, resolve });
      });
    }
  });
  return {
    window,
    get reloads() { return reloads; },
    async reply(path, body) {
      assert.equal(requests.length, 1);
      const request = requests.shift();
      assert.equal(request.path, path);
      request.resolve({ ok: body !== null, text: async () => body });
      await setImmediate();
    },
    async tick(ms) {
      const fn = timers.get(ms);
      assert.ok(fn, "missing timer " + ms);
      timers.delete(ms);
      fn();
      await setImmediate();
    }
  };
}

test("reconnect on expiry and fall back to polling on refusal or timeout", async () => {
  const app = start();
  await app.reply(changes, "1");
  await app.reply(changes, null);
  await app.tick(250);
  await app.reply(poll, "1");
  await app.tick(15000);
  await app.reply(changes, "2"); // Ignored after abort.
  await app.tick(250);
  assert.equal(app.reloads, 0);
  await app.reply(poll, "2");
  assert.equal(app.reloads, 1);
});

test("a pending refresh respects IME and a one-time veto, then loads the latest revision", async () => {
  const app = start();
  let events = 0;
  app.window.addEventListener("ktpane:before-reload", event => {
    if (++events === 1) event.preventDefault();
  });
  app.window.ktpaneInput = { composing: true };
  await app.reply(changes, "2");
  assert.equal(events, 0);
  app.window.ktpaneInput.composing = false;
  await app.tick(250);
  await app.reply(poll, "2");
  assert.equal(app.reloads, 0);
  await app.tick(400);
  await app.reply(poll, "3");
  assert.equal(events, 2);
  assert.equal(app.reloads, 1);
});

test("older runtimes can finish a composition before a pending reload", async () => {
  const app = start();
  app.window.dispatchEvent(new Event("compositionstart"));
  await app.reply(changes, "2");
  assert.equal(app.reloads, 0);
  app.window.dispatchEvent(new Event("compositionend"));
  await app.tick(250);
  await app.reply(poll, "2");
  assert.equal(app.reloads, 1);
});
