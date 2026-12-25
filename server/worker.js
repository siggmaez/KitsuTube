// KitsuTube server: watching together, moving settings to another phone, and
// the badges shown beside a channel's name (given from inside the app). A room holds a video id and a
// position, a settings slot holds the mod's own switches, a badge is a channel
// handle with the kind of badge it was given. No accounts, no addresses.

const KINDS = ["creator", "friend", "supporter", "tester", "helper", "player"];
// a channel may wear several at once; its row keeps them as "kind,kind"
const WORN = 4;

const LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const GUESTS = 3; // with the host, four
const DAY = 24 * 3600 * 1000;

function code(length) {
  const bytes = crypto.getRandomValues(new Uint8Array(length));
  return Array.from(bytes, (b) => LETTERS[b % LETTERS.length]).join("");
}

const json = (body, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
const no = (status, why) => json({ error: why }, status);

async function body(request) {
  const text = await request.text();
  if (text.length > 4096) return null;
  try {
    const value = JSON.parse(text);
    return value && typeof value === "object" && !Array.isArray(value) ? value : null;
  } catch {
    return null;
  }
}

/** Only the mod's own kind of switches: small names, yes-or-no or small numbers. */
function settings(value) {
  const entries = Object.entries(value);
  if (entries.length > 40) return false;
  return entries.every(
    ([key, v]) => /^[a-z_]{1,24}$/.test(key) && key !== "pin" && (typeof v === "boolean" || Number.isInteger(v)),
  );
}

async function sweep(db, now) {
  await db.batch([
    db.prepare("DELETE FROM rooms WHERE updated < ?").bind(now - DAY),
    db.prepare("DELETE FROM members WHERE seen < ?").bind(now - DAY),
    db.prepare("DELETE FROM settings WHERE created < ?").bind(now - 7 * DAY),
  ]);
}

async function full(db, table, limit) {
  const row = await db.prepare(`SELECT COUNT(*) AS n FROM ${table}`).first();
  return row.n >= limit;
}

async function guests(db, room, now) {
  const row = await db.prepare("SELECT COUNT(*) AS n FROM members WHERE code = ? AND seen > ?")
    .bind(room, now - 20000).first();
  return row.n;
}

/** A channel handle out of "@name", "name" or a link to the channel; lower case; null when it is none. */
function handleOf(input) {
  let text = String(input || "").trim();
  const link = text.match(/youtube\.com\/(@[^/?#\s]+)/i);
  if (link) text = link[1];
  try {
    text = decodeURIComponent(text);
  } catch {
    return null;
  }
  text = text.replace(/^@/, "");
  return /^[\p{L}\p{N}._-]{3,40}$/u.test(text) ? text.toLowerCase() : null;
}

/** The channel's name as its page gives it; "" when it cannot be had. */
async function channelName(handle) {
  try {
    const page = await fetch("https://www.youtube.com/@" + encodeURIComponent(handle), {
      headers: { "user-agent": "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36", "accept-language": "en" },
      signal: AbortSignal.timeout(4000),
    });
    const html = await page.text();
    const found = html.match(/<meta property="og:title" content="([^"]{1,80})"/);
    return found ? found[1].replace(/&amp;/g, "&").replace(/&quot;/g, '"').replace(/&#39;/g, "'") : "";
  } catch {
    return "";
  }
}

async function same(a, b) {
  const hash = (x) => crypto.subtle.digest("SHA-256", new TextEncoder().encode(x));
  const [one, two] = await Promise.all([hash(a), hash(b)]);
  return crypto.subtle.timingSafeEqual(one, two);
}

/**
 * A channel's own choice of which of its badges to show. It belongs to the Telegram account
 * that made it first, and one account has one channel. It can only hide: never add, never all.
 */
async function mine(request, env) {
  const db = env.DB;
  const value = (await body(request)) || {};
  const handle = handleOf(value.handle);
  if (!handle) return no(400, "handle");
  if (typeof value.code !== "string" || !value.code) return no(401, "code");
  // the confirmation service says whose the one-use code is
  const answer = await env.AUTH.fetch("https://auth/tg/redeem", {
    method: "POST", headers: { "content-type": "application/json" },
    body: JSON.stringify({ code: value.code, app: "kitsutube" }),
  });
  if (!answer.ok) return no(401, "code");
  const who = String((await answer.json()).id);
  const owner = await db.prepare("SELECT tg, hidden FROM shown WHERE handle = ?").bind(handle).first();
  if (owner && owner.tg !== who) return no(403, "taken");
  const row = await db.prepare("SELECT kind FROM badges WHERE handle = ?").bind(handle).first();
  const have = row ? row.kind.split(",") : [];
  let hidden = owner && owner.hidden ? owner.hidden.split(",") : [];
  if (Array.isArray(value.show)) {
    const show = have.filter((k) => value.show.includes(k));
    if (!show.length) return no(400, "none");
    hidden = have.filter((k) => !show.includes(k));
    await db.batch([
      db.prepare("DELETE FROM shown WHERE tg = ? AND handle <> ?").bind(who, handle),
      db.prepare("INSERT OR REPLACE INTO shown (handle, tg, hidden) VALUES (?, ?, ?)").bind(handle, who, hidden.join(",")),
    ]);
  }
  return json({ have, shown: have.filter((k) => !hidden.includes(k)) });
}

/** Hashes of Google accounts as the phone sends them: up to five, 64 hex digits each. */
function hashes(value) {
  const list = Array.isArray(value.h) ? value.h : [];
  return list.length >= 1 && list.length <= 5 && list.every((h) => /^[0-9a-f]{64}$/.test(h)) ? list : null;
}

async function admin(request, env, url) {
  if (request.method !== "POST") return no(405, "post");
  const what = url.pathname.slice("/admin/api/".length);
  if (what === "me") {
    // may this phone show the panel at all? (the key is still asked for everything else)
    const value = (await body(request)) || {};
    const mine = hashes(value);
    if (!mine) return no(400, "h");
    await new Promise((done) => setTimeout(done, 300));
    const db = env.DB;
    const total = (await db.prepare("SELECT COUNT(*) AS n FROM admins").first()).n;
    const marks = mine.map(() => "?").join(",");
    const found = (await db.prepare(`SELECT COUNT(*) AS n FROM admins WHERE hash IN (${marks})`).bind(...mine).first()).n;
    return json({ open: total === 0, admin: found > 0 });
  }
  const given = request.headers.get("x-admin") || "";
  const db = env.DB;
  if (!env.ADMIN_KEY || !(await same(given, env.ADMIN_KEY))) {
    // a second, shorter password may give and take badges, and nothing else; guessing it is cut off
    let allowed = false;
    if (env.BADGE_KEY && (what === "grant" || what === "revoke")) {
      const since = Date.now() - 15 * 60 * 1000;
      await db.prepare("DELETE FROM tries WHERE at < ?").bind(since).run();
      const tried = (await db.prepare("SELECT COUNT(*) AS n FROM tries").first()).n;
      if (tried >= 10) return no(429, "слишком много неверных паролей, подождите 15 минут");
      allowed = await same(given, env.BADGE_KEY);
      if (!allowed) await db.prepare("INSERT INTO tries (at) VALUES (?)").bind(Date.now()).run();
    }
    if (!allowed) {
      await new Promise((done) => setTimeout(done, 800)); // a wrong guess costs time
      return no(401, "неверный ключ");
    }
  }
  const value = (await body(request)) || {};

  if (what === "list") {
    const rows = (await db.prepare("SELECT handle, kind, name FROM badges ORDER BY granted DESC, handle").all()).results;
    for (const row of rows) {
      if (row.name) continue;
      row.name = await channelName(row.handle);
      if (row.name) await db.prepare("UPDATE badges SET name = ? WHERE handle = ?").bind(row.name, row.handle).run();
    }
    return json({ badges: rows });
  }
  if (what === "bind" || what === "unbind") {
    const mine = hashes(value);
    if (!mine) return no(400, "h");
    if (what === "unbind") {
      for (const h of mine) await db.prepare("DELETE FROM admins WHERE hash = ?").bind(h).run();
      return json({});
    }
    const total = (await db.prepare("SELECT COUNT(*) AS n FROM admins").first()).n;
    if (total + mine.length > 5) return no(503, "слишком много аккаунтов");
    for (const h of mine) await db.prepare("INSERT OR IGNORE INTO admins (hash, added) VALUES (?, ?)").bind(h, Date.now()).run();
    return json({});
  }
  if (what === "grant") {
    const handle = handleOf(value.handle);
    if (!handle) return no(400, "не похоже на юзернейм канала");
    if (!KINDS.includes(value.kind)) return no(400, "неизвестный значок");
    const count = (await db.prepare("SELECT COUNT(*) AS n FROM badges").first()).n;
    const had = await db.prepare("SELECT name, kind FROM badges WHERE handle = ?").bind(handle).first();
    if (!had && count >= 2000) return no(503, "слишком много значков");
    const worn = had ? had.kind.split(",") : [];
    if (!worn.includes(value.kind)) {
      if (worn.length >= WORN) return no(400, "у канала уже " + WORN + " значка, сначала уберите один");
      worn.push(value.kind);
    }
    const name = had && had.name ? had.name : await channelName(handle);
    await db.prepare("INSERT OR REPLACE INTO badges (handle, kind, name, granted) VALUES (?, ?, ?, ?)")
      .bind(handle, worn.join(","), name, Date.now()).run();
    return json({ handle });
  }
  if (what === "revoke") {
    const handle = handleOf(value.handle);
    if (!handle) return no(400, "handle");
    // one kind when it is named, otherwise all of them
    if (value.kind) {
      const had = await db.prepare("SELECT kind FROM badges WHERE handle = ?").bind(handle).first();
      const left = had ? had.kind.split(",").filter((k) => k !== value.kind) : [];
      if (left.length) {
        await db.prepare("UPDATE badges SET kind = ? WHERE handle = ?").bind(left.join(","), handle).run();
        return json({});
      }
    }
    await db.prepare("DELETE FROM badges WHERE handle = ?").bind(handle).run();
    await db.prepare("DELETE FROM shown WHERE handle = ?").bind(handle).run();
    return json({});
  }
  return no(404, "not found");
}

export default {
  async fetch(request, env) {
    const db = env.DB;
    const url = new URL(request.url);

    if (url.pathname.startsWith("/admin/api/")) return admin(request, env, url);

    // everyone's badges in one list: the phones never say whose they are looking for
    if (url.pathname === "/badges" && request.method === "GET") {
      const rows = (await db.prepare(
        "SELECT b.handle, b.kind, b.name, s.hidden FROM badges b LEFT JOIN shown s ON s.handle = b.handle").all()).results;
      const list = rows.map((r) => {
        const all = r.kind.split(",");
        const hidden = r.hidden ? r.hidden.split(",") : [];
        const left = all.filter((k) => !hidden.includes(k));
        const ks = left.length ? left : all;
        return { h: r.handle, k: ks[0], ks, n: r.name };
      });
      return new Response(JSON.stringify({ badges: list }), {
        headers: { "content-type": "application/json", "cache-control": "public, max-age=300" },
      });
    }
    if (url.pathname === "/mine" && request.method === "POST") return mine(request, env);
    // the mini game's prize: only the "player" badge, beside whatever the channel already wears
    if (url.pathname === "/claim" && request.method === "POST") {
      const handle = handleOf(((await body(request)) || {}).handle);
      if (!handle) return no(400, "не похоже на юзернейм канала");
      const had = await db.prepare("SELECT name, kind FROM badges WHERE handle = ?").bind(handle).first();
      const worn = had ? had.kind.split(",") : [];
      if (worn.includes("player")) return json({ told: "У этого канала этот значок уже есть" });
      if (worn.length >= WORN) return json({ told: "У этого канала уже четыре значка" });
      // no addresses are kept, so the limits are for everyone together
      const given = await db.prepare("SELECT COUNT(*) AS n, COALESCE(SUM(granted > ?), 0) AS lately FROM badges WHERE kind LIKE '%player%'")
        .bind(Date.now() - 60 * 60 * 1000).first();
      if (given.n >= 500) return no(503, "значки за игру закончились");
      if (given.lately >= 20) return no(429, "сейчас слишком много победителей, попробуйте через час");
      const name = had && had.name ? had.name : await channelName(handle);
      await db.prepare("INSERT OR REPLACE INTO badges (handle, kind, name, granted) VALUES (?, ?, ?, ?)")
        .bind(handle, [...worn, "player"].join(","), name, Date.now()).run();
      return json({ told: "Готово! Значок появится в течение получаса" });
    }
    const [kind, id, extra] = url.pathname.split("/").filter(Boolean);
    const now = Date.now();
    if (extra || (id && !/^[A-Z2-9]{6,8}$/.test(id))) return no(404, "not found");

    if (kind === "room" && !id && request.method === "POST") {
      await sweep(db, now);
      if (await full(db, "rooms", 500)) return no(503, "busy");
      const room = code(6), key = code(24);
      await db.prepare("INSERT INTO rooms (code, key, video, position, playing, updated) VALUES (?, ?, '', 0, 0, ?)")
        .bind(room, key, now).run();
      return json({ code: room, key });
    }

    if (kind === "room" && id) {
      const room = await db.prepare("SELECT * FROM rooms WHERE code = ?").bind(id).first();
      if (!room) return no(404, "no such room");
      const host = request.headers.get("x-key") === room.key;

      if (request.method === "PUT") {
        const value = await body(request);
        if (!host || !value) return no(403, "not the host");
        const video = /^[A-Za-z0-9_-]{11}$/.test(value.video) ? value.video : "";
        const position = Number.isInteger(value.position) && value.position >= 0 ? value.position : 0;
        await db.prepare("UPDATE rooms SET video = ?, position = ?, playing = ?, updated = ? WHERE code = ?")
          .bind(video, position, value.playing ? 1 : 0, now, id).run();
        return json({ guests: await guests(db, id, now) });
      }

      if (request.method === "GET") {
        const member = url.searchParams.get("member") || "";
        if (!/^[A-Z2-9]{8}$/.test(member)) return no(400, "member");
        const mine = await db.prepare("SELECT seen FROM members WHERE code = ? AND member = ?")
          .bind(id, member).first();
        const here = await guests(db, id, now);
        if ((!mine || mine.seen <= now - 20000) && here >= GUESTS) return no(403, "full");
        // written only now and then: a poll every two seconds need not be one write each
        if (!mine || mine.seen < now - 8000) {
          await db.prepare("INSERT OR REPLACE INTO members (code, member, seen) VALUES (?, ?, ?)")
            .bind(id, member, now).run();
        }
        return json({
          video: room.video, position: room.position, playing: !!room.playing, age: now - room.updated,
        });
      }

      if (request.method === "DELETE" && host) {
        await db.batch([
          db.prepare("DELETE FROM rooms WHERE code = ?").bind(id),
          db.prepare("DELETE FROM members WHERE code = ?").bind(id),
        ]);
        return json({});
      }
    }

    if (kind === "settings" && !id && request.method === "POST") {
      const value = await body(request);
      if (!value || !settings(value)) return no(400, "settings");
      await sweep(db, now);
      if (await full(db, "settings", 2000)) return no(503, "busy");
      const slot = code(8);
      await db.prepare("INSERT INTO settings (code, data, created) VALUES (?, ?, ?)")
        .bind(slot, JSON.stringify(value), now).run();
      return json({ code: slot });
    }

    if (kind === "settings" && id && request.method === "GET") {
      const row = await db.prepare("SELECT data FROM settings WHERE code = ? AND created > ?")
        .bind(id, now - 7 * DAY).first();
      return row ? new Response(row.data, { headers: { "content-type": "application/json" } }) : no(404, "no such code");
    }

    return no(404, "not found");
  },
};
