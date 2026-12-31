-- the least that is needed: a Telegram id, a user name if the account has one, and payments
CREATE TABLE users (
  telegram_id INTEGER PRIMARY KEY, username TEXT, lang TEXT NOT NULL DEFAULT 'ru', created_at INTEGER NOT NULL);
CREATE TABLE payments (
  charge_id TEXT PRIMARY KEY, user_id INTEGER NOT NULL, tier TEXT NOT NULL, rank INTEGER NOT NULL,
  stars INTEGER NOT NULL, status TEXT NOT NULL, created_at INTEGER NOT NULL, refunded_at INTEGER,
  refund_asked_at INTEGER);
CREATE INDEX payments_user ON payments (user_id);
CREATE TABLE entitlements (
  id INTEGER PRIMARY KEY, user_id INTEGER NOT NULL, tier TEXT NOT NULL, rank INTEGER NOT NULL,
  granted_at INTEGER NOT NULL, source TEXT NOT NULL CHECK (source IN ('payment', 'admin')),
  charge_id TEXT UNIQUE, revoked_at INTEGER);
CREATE INDEX entitlements_user ON entitlements (user_id);
CREATE TABLE links (
  telegram_id INTEGER PRIMARY KEY, mod_uid TEXT NOT NULL UNIQUE, linked_at INTEGER NOT NULL);
CREATE TABLE link_codes (
  code TEXT PRIMARY KEY, mod_uid TEXT NOT NULL, poll_hash TEXT NOT NULL,
  expires_at INTEGER NOT NULL, used_at INTEGER, used_by INTEGER);
CREATE TABLE broadcasts (
  id INTEGER PRIMARY KEY, admin_id INTEGER NOT NULL, text TEXT NOT NULL, sent_up_to INTEGER NOT NULL DEFAULT 0,
  created_at INTEGER NOT NULL);
CREATE TABLE audit_log (
  id INTEGER PRIMARY KEY, admin_id INTEGER NOT NULL, action TEXT NOT NULL, target TEXT NOT NULL,
  at INTEGER NOT NULL);
