import { GrammyError } from "grammy";
import type { Update, UserFromGetMe } from "grammy/types";
import { api } from "./api";
import { makeBot } from "./bot";
import type { Env } from "./config";
import { hash } from "./db";

let me: UserFromGetMe | undefined;

/** What went wrong, without ids, texts or addresses (an address of the Bot API holds the token). */
function note(where: string, e: unknown) {
  const inner = (e as { error?: unknown })?.error ?? e;
  console.log(where, inner instanceof GrammyError ? `${inner.error_code} ${inner.method}` : (inner as Error)?.name ?? "error");
}

async function webhook(request: Request, env: Env): Promise<Response> {
  const given = request.headers.get("x-telegram-bot-api-secret-token") ?? "";
  // compared as hashes, so the time taken says nothing
  if (!env.WEBHOOK_SECRET || (await hash(given)) !== (await hash(env.WEBHOOK_SECRET))) {
    return new Response("no", { status: 401 });
  }
  const update = (await request.json()) as Update;
  try {
    const bot = makeBot(env, me);
    if (!me) {
      await bot.init();
      me = bot.botInfo;
    }
    await bot.handleUpdate(update);
  } catch (e) {
    note("update failed", e);
    // only money is worth a second delivery
    if (update.message?.successful_payment || update.message?.refunded_payment) return new Response("again", { status: 500 });
  }
  return new Response("ok");
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const path = new URL(request.url).pathname;
    try {
      if (path === "/telegram" && request.method === "POST") return await webhook(request, env);
      if (path.startsWith("/v1/")) return await api(request, env);
    } catch (e) {
      note("request failed", e);
      return new Response("error", { status: 500 });
    }
    return new Response("not found", { status: 404 });
  },
};
