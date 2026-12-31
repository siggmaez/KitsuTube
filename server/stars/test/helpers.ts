import { generateKeyPairSync } from "node:crypto";
import { readFileSync, readdirSync } from "node:fs";
import { createRequire } from "node:module";
import { makeBot } from "../src/bot";
import type { Env } from "../src/config";

const { DatabaseSync } = createRequire(import.meta.url)("node:sqlite");

/** D1 as far as the bot uses it, over a real SQLite with the real migrations. */
export function database(): D1Database {
  const sql = new DatabaseSync(":memory:");
  const folder = new URL("../migrations/", import.meta.url);
  for (const file of readdirSync(folder).sort()) sql.exec(readFileSync(new URL(file, folder), "utf8"));
  const prepare = (query: string, values: unknown[] = []): any => ({
    bind: (...v: unknown[]) => prepare(query, v),
    first: async () => sql.prepare(query).get(...values) ?? null,
    all: async () => ({ results: sql.prepare(query).all(...values) }),
    run: async () => {
      const r = sql.prepare(query).run(...values);
      return { meta: { changes: Number(r.changes), last_row_id: Number(r.lastInsertRowid) } };
    },
  });
  return {
    prepare,
    batch: async (statements: any[]) => {
      sql.exec("BEGIN");
      try {
        const out = [];
        for (const s of statements) out.push(await s.run());
        sql.exec("COMMIT");
        return out;
      } catch (e) {
        sql.exec("ROLLBACK");
        throw e;
      }
    },
  } as unknown as D1Database;
}

export const keys = generateKeyPairSync("ec", { namedCurve: "P-256" });

export const env = (): Env => ({
  DB: database(),
  BOT_TOKEN: "1:test",
  WEBHOOK_SECRET: "hook",
  ADMIN_IDS: "900",
  API_SIGNING_KEY: keys.privateKey.export({ type: "pkcs8", format: "der" }).toString("base64"),
});

export const clock = { now: 1_800_000_000_000 };

/** A bot that talks to nobody: what it would have asked of Telegram is written down. */
export function harness(e: Env = env()) {
  const calls: { method: string; payload: any }[] = [];
  const bot = makeBot(e, {
    id: 1, is_bot: true, first_name: "b", username: "b_bot", can_join_groups: false,
    can_read_all_group_messages: false, supports_inline_queries: false,
  } as any, () => clock.now);
  bot.api.config.use(async (_prev, method, payload) => {
    calls.push({ method, payload });
    const result = method === "createChatInviteLink" ? { invite_link: "https://t.me/+x" } : true;
    return { ok: true, result } as any;
  });
  let n = 0;
  const from = (id: number) => ({ id, is_bot: false, first_name: "u", language_code: "ru" });
  const message = (id: number, extra: object) =>
    ({ message_id: ++n, date: 0, chat: { id, type: "private", first_name: "u" }, from: from(id), ...extra });
  const send = (update: object) => bot.handleUpdate({ update_id: ++n, ...update } as any);
  return {
    env: e,
    calls,
    last: (method: string) => calls.filter((c) => c.method === method).at(-1)?.payload,
    count: (method: string) => calls.filter((c) => c.method === method).length,
    say: (id: number, text: string) => send({
      message: message(id, { text, entities: [{ type: "bot_command", offset: 0, length: text.split(" ")[0]!.length }] }),
    }),
    sayIn: (chat: number, id: number, text: string) => send({
      message: message(id, { chat: { id: chat, type: "supergroup", title: "g" }, text,
        entities: [{ type: "bot_command", offset: 0, length: text.length }] }),
    }),
    asks: (chat: number, id: number) => send({
      chat_join_request: { chat: { id: chat, type: "supergroup", title: "g" }, from: from(id), user_chat_id: id, date: 0,
        invite_link: { name: "premium" } },
    }),
    press: (id: number, data: string) => send({
      callback_query: { id: "c" + ++n, from: from(id), chat_instance: "x", data, message: message(id, { text: "m" }) },
    }),
    checkout: (id: number, invoice_payload: string, total_amount: number) => send({
      pre_checkout_query: { id: "p" + ++n, from: from(id), currency: "XTR", total_amount, invoice_payload },
    }),
    paid: (id: number, invoice_payload: string, total_amount: number, charge: string) => send({
      message: message(id, { successful_payment: {
        currency: "XTR", total_amount, invoice_payload, telegram_payment_charge_id: charge, provider_payment_charge_id: "" } }),
    }),
  };
}
