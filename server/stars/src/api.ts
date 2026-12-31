import { allowed, rights, tierOfRank, type Env } from "./config";
import { channel, hash, linkCode, startLink } from "./db";
import { sign } from "./sign";

/** What one channel's row says. The gradient is not made yet: the field is here so it can be. */
function card(uid: string, rank: number) {
  const r = rights(rank);
  return { uid, tier: tierOfRank(rank), rights: r, title: !r.title ? null : rank >= 3 ? "Premium" : "VIP", nick_gradient: null as null };
}

async function signed(env: Env, value: unknown, headers: Record<string, string> = {}, status = 200) {
  const body = JSON.stringify(value);
  return new Response(body, {
    status,
    headers: { "content-type": "application/json", "x-signature": await sign(env.API_SIGNING_KEY, body), ...headers },
  });
}

const no = (status: number, error: string) =>
  new Response(JSON.stringify({ error }), { status, headers: { "content-type": "application/json" } });

async function body(request: Request): Promise<Record<string, unknown>> {
  const text = await request.text();
  if (text.length > 1024) return {};
  try {
    const v = JSON.parse(text);
    return v && typeof v === "object" ? v : {};
  } catch {
    return {};
  }
}

const rankSql = "SELECT l.mod_uid AS uid, MAX(e.rank) AS rank FROM links l " +
  "JOIN entitlements e ON e.user_id = l.telegram_id AND e.revoked_at IS NULL";

// the list is put together at most once a minute in each place the Worker runs
const lists = new WeakMap<D1Database, { at: number; issued: number; rows: unknown[]; etag: string }>();

export async function api(request: Request, env: Env, now = Date.now()): Promise<Response> {
  const url = new URL(request.url);
  const ip = request.headers.get("cf-connecting-ip") ?? "unknown";
  if (!(await allowed(env.API_LIMIT, ip))) return no(429, "slow down");
  if (!env.API_SIGNING_KEY) return no(503, "not set up");

  if (url.pathname === "/v1/status" && request.method === "GET") {
    const uid = channel(url.searchParams.get("uid"));
    if (!uid) return no(400, "uid");
    const row = await env.DB.prepare(rankSql + " WHERE l.mod_uid = ? GROUP BY l.mod_uid").bind(uid).first<{ rank: number }>();
    return signed(env, { issued: now, ...card(uid, row?.rank ?? 0) }, { "cache-control": "private, max-age=60" });
  }

  if (url.pathname === "/v1/badges" && request.method === "GET") {
    let list = lists.get(env.DB);
    if (!list || now - list.at >= 60000) {
      const rows = (await env.DB.prepare(rankSql + " GROUP BY l.mod_uid ORDER BY l.mod_uid").all<{ uid: string; rank: number }>())
        .results.map((r) => card(r.uid, r.rank));
      const etag = `"${(await hash(JSON.stringify(rows))).slice(0, 32)}"`;
      list = { at: now, issued: list && list.etag === etag ? list.issued : now, rows, etag };
      lists.set(env.DB, list);
    }
    const headers = { etag: list.etag, "cache-control": "public, max-age=300" };
    if (request.headers.get("if-none-match") === list.etag) return new Response(null, { status: 304, headers });
    return signed(env, { issued: list.issued, badges: list.rows }, headers);
  }

  if (url.pathname === "/v1/link/start" && request.method === "POST") {
    if (!(await allowed(env.LINK_LIMIT, ip))) return no(429, "slow down");
    const uid = channel((await body(request)).uid);
    if (!uid) return no(400, "uid");
    if (!(await allowed(env.LINK_LIMIT, "uid:" + uid))) return no(429, "slow down");
    const made = await startLink(env.DB, uid, now);
    return signed(env, { issued: now, uid, code: made.code, poll: made.poll, expires_in: 600 }, { "cache-control": "no-store" });
  }

  if (url.pathname === "/v1/link/confirm" && request.method === "POST") {
    const value = await body(request);
    const row = typeof value.code === "string" ? await linkCode(env.DB, value.code) : null;
    if (!row || typeof value.poll !== "string" || (await hash(value.poll)) !== row.poll_hash) return no(404, "no such code");
    const state = row.used_at !== null ? "linked" : row.expires_at <= now ? "expired" : "pending";
    let status = null;
    if (state === "linked") {
      const r = await env.DB.prepare(rankSql + " WHERE l.mod_uid = ? GROUP BY l.mod_uid").bind(row.mod_uid).first<{ rank: number }>();
      status = card(row.mod_uid, r?.rank ?? 0);
    }
    return signed(env, { issued: now, uid: row.mod_uid, state, status }, { "cache-control": "no-store" });
  }

  return no(404, "not found");
}

