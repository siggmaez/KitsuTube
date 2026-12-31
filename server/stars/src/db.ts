import { CODE_LIFE, rankOf, tierOfRank, type Tier } from "./config";

export interface User { telegram_id: number; username: string | null; lang: "ru" | "en"; created_at: number }
export interface Payment {
  charge_id: string; user_id: number; tier: Tier; rank: number; stars: number;
  status: "paid" | "surplus" | "refunded"; created_at: number; refunded_at: number | null;
  refund_asked_at: number | null;
}

export async function touchUser(db: D1Database, id: number, username: string | undefined, language: string | undefined,
  now: number): Promise<User> {
  const lang = /^(ru|uk|kk|be)/.test(language ?? "ru") ? "ru" : "en";
  await db.prepare("INSERT INTO users (telegram_id, username, lang, created_at) VALUES (?, ?, ?, ?) " +
    "ON CONFLICT (telegram_id) DO UPDATE SET username = excluded.username")
    .bind(id, username?.toLowerCase() ?? null, lang, now).run();
  return (await db.prepare("SELECT * FROM users WHERE telegram_id = ?").bind(id).first<User>())!;
}

export const setLang = (db: D1Database, id: number, lang: "ru" | "en") =>
  db.prepare("UPDATE users SET lang = ? WHERE telegram_id = ?").bind(lang, id).run();

/** The highest tier that is in force; 0 for none. */
export async function rankNow(db: D1Database, id: number): Promise<number> {
  const row = await db.prepare("SELECT COALESCE(MAX(rank), 0) AS r FROM entitlements WHERE user_id = ? AND revoked_at IS NULL")
    .bind(id).first<{ r: number }>();
  return row?.r ?? 0;
}

export const payment = (db: D1Database, charge: string) =>
  db.prepare("SELECT * FROM payments WHERE charge_id = ?").bind(charge).first<Payment>();

/**
 * Writes a payment down and gives what was paid for, once however often Telegram tells of it.
 * "surplus": paid for something the account already has, the Stars have to go back.
 */
export async function recordPayment(db: D1Database, charge: string, user: number, tier: Tier, stars: number,
  now: number): Promise<"granted" | "duplicate" | "surplus"> {
  const seen = await payment(db, charge);
  if (seen) return seen.status === "surplus" ? "surplus" : "duplicate";
  const rank = rankOf(tier);
  const surplus = (await rankNow(db, user)) >= rank;
  const statements = [db.prepare("INSERT OR IGNORE INTO payments (charge_id, user_id, tier, rank, stars, status, created_at) " +
    "VALUES (?, ?, ?, ?, ?, ?, ?)").bind(charge, user, tier, rank, stars, surplus ? "surplus" : "paid", now)];
  if (!surplus) {
    statements.push(db.prepare("INSERT OR IGNORE INTO entitlements (user_id, tier, rank, granted_at, source, charge_id) " +
      "VALUES (?, ?, ?, ?, 'payment', ?)").bind(user, tier, rank, now, charge));
  }
  const [first] = await db.batch(statements);
  if (!first.meta.changes) return "duplicate";
  return surplus ? "surplus" : "granted";
}

export async function markRefunded(db: D1Database, charge: string, now: number): Promise<void> {
  await db.batch([
    db.prepare("UPDATE payments SET status = 'refunded', refunded_at = ? WHERE charge_id = ? AND status <> 'refunded'")
      .bind(now, charge),
    db.prepare("UPDATE entitlements SET revoked_at = ? WHERE charge_id = ? AND revoked_at IS NULL").bind(now, charge),
  ]);
}

/** A later upgrade was priced on top of this payment: it has to be given back first. */
export async function hasUpgradeOver(db: D1Database, p: Payment): Promise<boolean> {
  return !!(await db.prepare("SELECT 1 FROM payments WHERE user_id = ? AND status = 'paid' AND rank > ? AND created_at >= ?")
    .bind(p.user_id, p.rank, p.created_at).first());
}

/** An account's payments that still hold, the newest and highest first. */
export async function paidBy(db: D1Database, user: number): Promise<Payment[]> {
  return (await db.prepare("SELECT * FROM payments WHERE user_id = ? AND status = 'paid' ORDER BY rank DESC, created_at DESC")
    .bind(user).all<Payment>()).results;
}

export const grant = (db: D1Database, user: number, tier: Tier, now: number) =>
  db.prepare("INSERT INTO entitlements (user_id, tier, rank, granted_at, source) VALUES (?, ?, ?, ?, 'admin')")
    .bind(user, tier, rankOf(tier), now).run();

/** Takes the status away; no Stars are returned by this. */
export const revoke = (db: D1Database, user: number, now: number) =>
  db.prepare("UPDATE entitlements SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL").bind(now, user).run();

export const audit = (db: D1Database, admin: number, action: string, target: string, now: number) =>
  db.prepare("INSERT INTO audit_log (admin_id, action, target, at) VALUES (?, ?, ?, ?)").bind(admin, action, target, now).run();

/** A Telegram id out of "123", "@telegram_name" or "yt:channel". */
export async function findUser(db: D1Database, text: string): Promise<number | null> {
  if (/^\d{1,15}$/.test(text)) return Number(text);
  if (text.startsWith("yt:")) {
    const uid = channel(text.slice(3));
    const row = uid ? await db.prepare("SELECT telegram_id AS id FROM links WHERE mod_uid = ?").bind(uid).first<{ id: number }>() : null;
    return row?.id ?? null;
  }
  const row = await db.prepare("SELECT telegram_id AS id FROM users WHERE username = ?")
    .bind(text.replace(/^@/, "").toLowerCase()).first<{ id: number }>();
  return row?.id ?? null;
}

// ------------------------------------------------------------ linking

/** A channel handle as the rest of KitsuTube's server writes it: no "@", lower case. */
export function channel(input: unknown): string | null {
  const text = String(input ?? "").trim().replace(/^@/, "");
  return /^[\p{L}\p{N}._-]{3,40}$/u.test(text) ? text.toLowerCase() : null;
}

export const linkOf = (db: D1Database, user: number) =>
  db.prepare("SELECT mod_uid FROM links WHERE telegram_id = ?").bind(user).first<{ mod_uid: string }>();

const LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

export async function hash(text: string): Promise<string> {
  const bytes = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return Array.from(new Uint8Array(bytes), (b) => b.toString(16).padStart(2, "0")).join("");
}

export async function startLink(db: D1Database, uid: string, now: number) {
  const code = Array.from(crypto.getRandomValues(new Uint8Array(8)), (b) => LETTERS[b % LETTERS.length]).join("");
  const poll = Array.from(crypto.getRandomValues(new Uint8Array(24)), (b) => b.toString(16).padStart(2, "0")).join("");
  await db.batch([
    db.prepare("DELETE FROM link_codes WHERE expires_at < ?").bind(now - CODE_LIFE),
    db.prepare("INSERT INTO link_codes (code, mod_uid, poll_hash, expires_at) VALUES (?, ?, ?, ?)")
      .bind(code, uid, await hash(poll), now + CODE_LIFE),
  ]);
  return { code, poll };
}

type Code = { mod_uid: string; poll_hash: string; expires_at: number; used_at: number | null; used_by: number | null };

export const linkCode = (db: D1Database, code: string) =>
  db.prepare("SELECT * FROM link_codes WHERE code = ?").bind(code.toUpperCase()).first<Code>();

export async function useCode(db: D1Database, code: string, user: number, now: number):
  Promise<{ result: "linked" | "bad" | "taken"; uid?: string }> {
  const row = await linkCode(db, code);
  if (!row || row.used_at !== null || row.expires_at <= now) return { result: "bad" };
  const owner = await db.prepare("SELECT telegram_id AS id FROM links WHERE mod_uid = ?").bind(row.mod_uid).first<{ id: number }>();
  if (owner && owner.id !== user) return { result: "taken", uid: row.mod_uid };
  const used = await db.prepare("UPDATE link_codes SET used_at = ?, used_by = ? WHERE code = ? AND used_at IS NULL")
    .bind(now, user, code.toUpperCase()).run();
  if (!used.meta.changes) return { result: "bad" };
  await db.batch([
    db.prepare("DELETE FROM links WHERE telegram_id = ?").bind(user),
    db.prepare("INSERT INTO links (telegram_id, mod_uid, linked_at) VALUES (?, ?, ?)").bind(user, row.mod_uid, now),
  ]);
  return { result: "linked", uid: row.mod_uid };
}

export const unlink = (db: D1Database, user: number) => db.prepare("DELETE FROM links WHERE telegram_id = ?").bind(user).run();

