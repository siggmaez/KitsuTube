// KitsuTube / KitsuStore: confirmation of a Telegram account through the project's bot.
//
//   POST /tg/start  {}                    -> {link, poll}     the person opens the link, presses Start and "Да, это я"
//   POST /tg/poll   {poll}                -> {pending:true} | {token, name, username}
//   POST /tg/grant  {token, app}          -> {code}           a one-time code for one app, 5 minutes
//   POST /tg/redeem {code, app}           -> {id, name, username}   410 when the code does not fit
//   POST /tg/hook   (Telegram's webhook, checked by the secret header)
//
// Secrets: BOT_TOKEN (the bot's token), HOOK_SECRET (any long random string, also given to setWebhook).
// Nothing secret is ever logged. Variables: TG_API (default https://api.telegram.org, for tests).

const SESSION_MS = 10 * 60 * 1000, CODE_MS = 5 * 60 * 1000;
const APP = /^[a-z0-9.-]{1,40}$/;

const json = (status, body) => new Response(JSON.stringify(body), {
  status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" },
});
const no = (status, why) => json(status, { error: why });

function random(bytes) {
  const a = new Uint8Array(bytes);
  crypto.getRandomValues(a);
  return [...a].map((b) => b.toString(16).padStart(2, "0")).join("");
}

async function sha256(text) {
  const d = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return [...new Uint8Array(d)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function equal(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
  let r = 0;
  for (let i = 0; i < a.length; i++) r |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return r === 0;
}

async function telegram(env, method, body) {
  const api = env.TG_API || "https://api.telegram.org";
  const r = await fetch(`${api}/bot${env.BOT_TOKEN}/${method}`, {
    method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(body),
  });
  const answer = await r.json().catch(() => ({}));
  if (!r.ok || !answer.ok) throw new Error(`telegram ${method}: ${r.status}`);
  return answer.result;
}

let botName = null;
async function username(env) {
  if (!botName) botName = (await telegram(env, "getMe", {})).username;
  return botName;
}

const display = (u) => [u.first_name, u.last_name].filter(Boolean).join(" ").trim() || "Telegram";

async function start(env) {
  const now = Date.now();
  await env.DB.prepare("DELETE FROM sessions WHERE created < ?").bind(now - SESSION_MS * 3).run();
  await env.DB.prepare("DELETE FROM codes WHERE expires < ?").bind(now).run();
  const nonce = random(12), poll = random(24);
  await env.DB.prepare("INSERT INTO sessions (nonce, poll, created, status) VALUES (?, ?, ?, 'waiting')")
    .bind(nonce, poll, now).run();
  return json(200, { link: `https://t.me/${await username(env)}?start=${nonce}`, poll });
}

async function poll(env, body) {
  if (typeof body.poll !== "string" || body.poll.length > 100) return no(400, "poll");
  const row = await env.DB.prepare("SELECT status, created FROM sessions WHERE poll = ?").bind(body.poll).first();
  if (!row || Date.now() - row.created > SESSION_MS * 2) return no(410, "expired");
  if (row.status === "waiting") {
    return Date.now() - row.created > SESSION_MS ? no(410, "expired") : json(200, { pending: true });
  }
  if (row.status === "denied") return no(403, "denied");
  // the answer is given once
  const done = await env.DB.prepare(
    "UPDATE sessions SET status = 'taken' WHERE poll = ? AND status = 'done' RETURNING name, username, token")
    .bind(body.poll).first();
  if (!done) return no(410, "taken");
  await env.DB.prepare("UPDATE sessions SET token = NULL WHERE poll = ?").bind(body.poll).run();
  return json(200, { token: done.token, name: done.name, username: done.username });
}

async function grant(env, body) {
  if (typeof body.token !== "string" || body.token.length > 200 || typeof body.app !== "string" || !APP.test(body.app)) {
    return no(400, "request");
  }
  const who = await env.DB.prepare("SELECT tg_id, name, username FROM tokens WHERE hash = ?")
    .bind(await sha256(body.token)).first();
  if (!who) return no(401, "token");
  const code = random(24);
  await env.DB.prepare("INSERT INTO codes (code, app, tg_id, name, username, expires) VALUES (?, ?, ?, ?, ?, ?)")
    .bind(code, body.app, who.tg_id, who.name, who.username, Date.now() + CODE_MS).run();
  return json(200, { code });
}

async function redeem(env, body) {
  if (typeof body.code !== "string" || body.code.length > 100 || typeof body.app !== "string" || !APP.test(body.app)) {
    return no(400, "request");
  }
  // deleted as it is read: one use only, whatever the answer
  const row = await env.DB.prepare("DELETE FROM codes WHERE code = ? RETURNING app, tg_id, name, username, expires")
    .bind(body.code).first();
  if (!row || row.expires < Date.now() || row.app !== body.app) return no(410, "code");
  return json(200, { id: row.tg_id, name: row.name, username: row.username });
}

async function hook(env, request) {
  if (!equal(request.headers.get("x-telegram-bot-api-secret-token") || "", env.HOOK_SECRET || "-")) {
    return no(403, "secret");
  }
  const update = await request.json().catch(() => null);
  if (!update) return no(400, "json");
  const now = Date.now();
  const message = update.message;
  if (message && typeof message.text === "string" && message.from && message.chat) {
    const m = /^\/start (\w{1,64})$/.exec(message.text.trim());
    if (m) {
      const row = await env.DB.prepare("SELECT status, created FROM sessions WHERE nonce = ?").bind(m[1]).first();
      if (row && row.status === "waiting" && now - row.created <= SESSION_MS) {
        await telegram(env, "sendMessage", {
          chat_id: message.chat.id,
          text: "Вход в KitsuTube. Подтверждайте, только если вы сами нажали «Подтвердить через Telegram» в приложении.",
          reply_markup: { inline_keyboard: [[
            { text: "Да, это я", callback_data: "y:" + m[1] },
            { text: "Нет", callback_data: "n:" + m[1] },
          ]] },
        });
      } else {
        await telegram(env, "sendMessage", { chat_id: message.chat.id, text: "Ссылка устарела. Начните вход в приложении заново." });
      }
    } else if (message.text.trim() === "/start") {
      await telegram(env, "sendMessage", { chat_id: message.chat.id, text: "Этот бот подтверждает аккаунт для KitsuTube и KitsuStore. Начните вход в приложении." });
    }
    return json(200, { ok: true });
  }
  const q = update.callback_query;
  if (q && typeof q.data === "string" && q.from && q.message) {
    const m = /^([yn]):(\w{1,64})$/.exec(q.data);
    if (m) {
      const row = await env.DB.prepare("SELECT status, created FROM sessions WHERE nonce = ?").bind(m[2]).first();
      const live = row && row.status === "waiting" && now - row.created <= SESSION_MS;
      if (live && m[1] === "y") {
        const token = random(32);
        const name = display(q.from), user = q.from.username || "", id = String(q.from.id);
        await env.DB.batch([
          env.DB.prepare("INSERT INTO tokens (hash, tg_id, name, username, created) VALUES (?, ?, ?, ?, ?)")
            .bind(await sha256(token), id, name, user, now),
          env.DB.prepare("UPDATE sessions SET status = 'done', token = ?, tg_id = ?, name = ?, username = ? WHERE nonce = ? AND status = 'waiting'")
            .bind(token, id, name, user, m[2]),
        ]);
      } else if (live) {
        await env.DB.prepare("UPDATE sessions SET status = 'denied' WHERE nonce = ?").bind(m[2]).run();
      }
      const text = !live ? "Ссылка устарела. Начните вход заново." : m[1] === "y"
        ? "Готово. Вернитесь в приложение." : "Отменено.";
      await telegram(env, "answerCallbackQuery", { callback_query_id: q.id });
      await telegram(env, "editMessageText", { chat_id: q.message.chat.id, message_id: q.message.message_id, text });
    }
    return json(200, { ok: true });
  }
  return json(200, { ok: true });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method !== "POST") return no(405, "method");
    try {
      if (url.pathname === "/tg/hook") return await hook(env, request);
      const body = await request.json().catch(() => null);
      if (!body || typeof body !== "object") return no(400, "json");
      switch (url.pathname) {
        case "/tg/start": return await start(env);
        case "/tg/poll": return await poll(env, body);
        case "/tg/grant": return await grant(env, body);
        case "/tg/redeem": return await redeem(env, body);
        default: return no(404, "path");
      }
    } catch (failure) {
      // the message only: a body or a token is never put into it
      console.log("error", String(failure && failure.message || failure).slice(0, 120));
      return no(502, "service");
    }
  },
};
