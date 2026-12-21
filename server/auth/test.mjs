// node test.mjs  (needs Node 20+ and npx wrangler): runs the worker locally with a mock Telegram, no network, no real bot.
import { spawn, execFileSync } from "node:child_process";
import http from "node:http";
import test from "node:test";
import assert from "node:assert/strict";
import { rmSync, mkdirSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const PORT = 8799, TG = 8798, TOKEN = "123456:TEST-TOKEN-NOT-REAL", HOOK = "hook-secret-for-tests";
const sent = [];
const mock = http.createServer((req, res) => {
  let body = "";
  req.on("data", (c) => (body += c));
  req.on("end", () => {
    const method = req.url.split("/").pop();
    assert.ok(req.url.startsWith("/bot" + TOKEN + "/"), "the token goes only in the bot path");
    sent.push({ method, body: body ? JSON.parse(body) : {} });
    res.setHeader("content-type", "application/json");
    res.end(JSON.stringify({ ok: true, result: method === "getMe" ? { username: "mockbot" } : {} }));
  });
}).listen(TG);

const STATE = join(tmpdir(), "kitsu-auth-test-" + Date.now());
rmSync(STATE, { recursive: true, force: true });
mkdirSync(join(STATE, "v3", "d1"), { recursive: true });
const run = (args) => execFileSync("npx", ["wrangler", ...args], { shell: true, encoding: "utf8" });
run(["d1", "execute", "kitsu-auth", "--local", "--persist-to", STATE, "--file", "schema.sql"]);
let logs = "";
const dev = spawn("npx", ["wrangler", "dev", "--local", "--persist-to", STATE, "--port", String(PORT), "--var", `TG_API:http://127.0.0.1:${TG}`,
  "--var", `BOT_TOKEN:${TOKEN}`, "--var", `HOOK_SECRET:${HOOK}`], { shell: true });
for (const s of [dev.stdout, dev.stderr]) s.on("data", (d) => (logs += d));
await new Promise((ok, bad) => {
  const t = setInterval(() => { if (/Ready on/.test(logs)) { clearInterval(t); ok(); } }, 300);
  setTimeout(() => bad(new Error("wrangler dev did not start:\n" + logs)), 90000);
});

const call = async (path, body, headers = {}, method = "POST") => {
  const r = await fetch(`http://127.0.0.1:${PORT}${path}`, { method, headers: { "content-type": "application/json", ...headers },
    body: method === "POST" ? (typeof body === "string" ? body : JSON.stringify(body)) : undefined });
  return { status: r.status, body: await r.json().catch(() => null) };
};
const hook = (update, secret = HOOK) => call("/tg/hook", update, { "x-telegram-bot-api-secret-token": secret });
const user = { id: 777001, first_name: "Иван", last_name: "К", username: "ivan_k" };
const login = async (answer = "y") => {
  const s = await call("/tg/start", {});
  const nonce = new URL(s.body.link).searchParams.get("start");
  await hook({ message: { text: "/start " + nonce, from: user, chat: { id: 5 } } });
  await hook({ callback_query: { id: "cb1", data: answer + ":" + nonce, from: user, message: { chat: { id: 5 }, message_id: 9 } } });
  return s.body.poll;
};
const done = async () => {
  try { execFileSync("taskkill", ["/pid", String(dev.pid), "/T", "/F"], { stdio: "ignore" }); } catch { dev.kill(); }
  mock.close();
  await new Promise((r) => setTimeout(r, 500));
};

test("start gives a link to the bot and a poll id", async () => {
  const r = await call("/tg/start", {});
  assert.equal(r.status, 200);
  assert.match(r.body.link, /^https:\/\/t\.me\/mockbot\?start=[0-9a-f]{24}$/);
  assert.match(r.body.poll, /^[0-9a-f]{48}$/);
  assert.deepEqual((await call("/tg/poll", { poll: r.body.poll })).body, { pending: true });
});

test("the webhook refuses a missing or wrong secret and asks the person to confirm", async () => {
  assert.equal((await call("/tg/hook", {})).status, 403);
  assert.equal((await hook({}, "wrong")).status, 403);
  sent.length = 0;
  const s = await call("/tg/start", {});
  const nonce = new URL(s.body.link).searchParams.get("start");
  await hook({ message: { text: "/start " + nonce, from: user, chat: { id: 5 } } });
  const m = sent.find((x) => x.method === "sendMessage");
  assert.equal(m.body.chat_id, 5);
  assert.deepEqual(m.body.reply_markup.inline_keyboard[0].map((b) => b.text), ["Да, это я", "Нет"]);
});

test("a confirmed login gives the token once, with the name", async () => {
  const poll = await login("y");
  const r = await call("/tg/poll", { poll });
  assert.equal(r.status, 200);
  assert.equal(r.body.name, "Иван К");
  assert.equal(r.body.username, "ivan_k");
  assert.match(r.body.token, /^[0-9a-f]{64}$/);
  assert.equal((await call("/tg/poll", { poll })).status, 410, "the second poll gets nothing");
});

test("a refused login is a 403 and unknown polls are a 410", async () => {
  assert.equal((await call("/tg/poll", { poll: await login("n") })).status, 403);
  assert.equal((await call("/tg/poll", { poll: "nope" })).status, 410);
});

test("grant and redeem: one use, one app, the right person", async () => {
  const token = (await call("/tg/poll", { poll: await login("y") })).body.token;
  assert.equal((await call("/tg/grant", { token: "0".repeat(64), app: "kitsutube" })).status, 401);
  assert.equal((await call("/tg/grant", { token, app: "Bad App" })).status, 400);
  const code = (await call("/tg/grant", { token, app: "kitsutube" })).body.code;
  // asked for another app: refused, and the code is spent
  assert.equal((await call("/tg/redeem", { code, app: "kitsustore" })).status, 410);
  assert.equal((await call("/tg/redeem", { code, app: "kitsutube" })).status, 410);
  const again = (await call("/tg/grant", { token, app: "kitsutube" })).body.code;
  const ok = await call("/tg/redeem", { code: again, app: "kitsutube" });
  assert.deepEqual(ok.body, { id: "777001", name: "Иван К", username: "ivan_k" });
  assert.equal((await call("/tg/redeem", { code: again, app: "kitsutube" })).status, 410, "one use");
});

test("an expired code is refused", async () => {
  const token = (await call("/tg/poll", { poll: await login("y") })).body.token;
  const code = (await call("/tg/grant", { token, app: "kitsutube" })).body.code;
  run(["d1", "execute", "kitsu-auth", "--local", "--persist-to", STATE, "--command", `"UPDATE codes SET expires = 1 WHERE code = '${code}'"`]);
  assert.equal((await call("/tg/redeem", { code, app: "kitsutube" })).status, 410);
});

test("only POST, only known paths, only JSON", async () => {
  assert.equal((await call("/tg/start", null, {}, "GET")).status, 405);
  assert.equal((await call("/tg/other", {})).status, 404);
  assert.equal((await call("/tg/poll", "not json")).status, 400);
  assert.equal((await call("/tg/poll", { poll: 5 })).status, 400);
});

test("the token and the codes are never in the logs", async () => {
  await done();
  
  assert.ok(!logs.includes(TOKEN), "bot token in logs");
  assert.ok(!/[0-9a-f]{64}/.test(logs.replace(/[0-9a-f]{64}\.(js|map)/g, "")), "a user token in logs");
});

test.after(() => setTimeout(() => process.exit(process.exitCode ?? 0), 500));
