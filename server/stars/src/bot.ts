import { Bot, InlineKeyboard, type BotConfig, type Context } from "grammy";
import { admins, allowed, cost, discount, isTier, price, rankOf, REFUND_WINDOW, TIERS, tierOfRank, type Env, type Tier } from "./config";
import * as data from "./db";
import { NAMES, t } from "./i18n";
import { refund } from "./refunds";
import * as testers from "./testers";

type Ctx = Context & { who: data.User };

/** The payload of an invoice: the tier, what the account had when it was made, and whose it is. */
const payload = (tier: Tier, from: number, user: number) => `t1:${tier}:${from}:${user}`;

export function readPayload(text: string) {
  const [v, tier, from, user] = text.split(":");
  return v === "t1" && isTier(tier ?? "") ? { tier: tier as Tier, from: Number(from), user: Number(user) } : null;
}

const BATCH = 25;

export function makeBot(env: Env, botInfo?: BotConfig<Context>["botInfo"], now: () => number = Date.now) {
  const bot = new Bot<Ctx>(env.BOT_TOKEN, { botInfo });
  const db = env.DB;

  // before anything else: whoever asks to join need never have talked to the bot
  bot.on("chat_join_request", async (ctx) => {
    const request = ctx.chatJoinRequest;
    if (request.chat.id !== (await testers.group(db))) return;
    if (await testers.eligible(db, request.from.id)) {
      await ctx.approveChatJoinRequest(request.from.id);
      await db.prepare("INSERT OR REPLACE INTO testers_joined (user_id, joined_at) VALUES (?, ?)")
        .bind(request.from.id, now()).run();
    } else if (request.invite_link?.name === testers.LINK_NAME) {
      await ctx.declineChatJoinRequest(request.from.id);
    }
  });

  // said by an administrator inside the group that is to be the testers' one
  bot.command("testers_group", async (ctx) => {
    if (!ctx.from || !admins(env).includes(ctx.from.id)) return;
    if (ctx.chat.type !== "group" && ctx.chat.type !== "supergroup") {
      return void (await ctx.reply("Отправьте эту команду внутри группы тестеров."));
    }
    await testers.setGroup(db, ctx.chat.id);
    await data.audit(db, ctx.from.id, "testers group", String(ctx.chat.id), now());
    await ctx.reply("Готово: в эту группу теперь пускаю тех, у кого Премиум. Мне нужны права администратора: "
      + "приглашать по ссылке и блокировать участников.");
  });

  bot.use(async (ctx, next) => {
    const from = ctx.from;
    if (!from || from.is_bot) return;
    // money is never held up by the limit
    const money = ctx.preCheckoutQuery || ctx.message?.successful_payment || ctx.message?.refunded_payment;
    if (!money) {
      if (ctx.chat && ctx.chat.type !== "private") return;
      if (!(await allowed(env.BOT_LIMIT, String(from.id)))) return;
    }
    ctx.who = await data.touchUser(db, from.id, from.username, from.language_code, now());
    await next();
  });

  // ------------------------------------------------------------ paying

  bot.on("pre_checkout_query", async (ctx) => {
    const q = ctx.preCheckoutQuery;
    const lang = ctx.who.lang;
    const p = readPayload(q.invoice_payload);
    const have = await data.rankNow(db, q.from.id);
    let wrong: string | null = null;
    if (!p || p.user !== q.from.id || q.currency !== "XTR") wrong = t(lang, "stale");
    else if (have >= rankOf(p.tier)) wrong = t(lang, "already");
    else if (have !== p.from || q.total_amount !== cost(env, have, p.tier)) wrong = t(lang, "stale");
    await ctx.answerPreCheckoutQuery(wrong === null, wrong ? { error_message: wrong } : undefined);
  });

  bot.on("message:successful_payment", async (ctx) => {
    const s = ctx.message.successful_payment;
    const p = readPayload(s.invoice_payload);
    if (!p || s.currency !== "XTR") return;
    const result = await data.recordPayment(db, s.telegram_payment_charge_id, ctx.from.id, p.tier, s.total_amount, now());
    if (result === "granted") {
      await ctx.reply(t(ctx.who.lang, "paid", { name: NAMES[ctx.who.lang][p.tier] }));
      await testers.invite(db, ctx.api, ctx.from.id);
    }
    if (result === "surplus") {
      const back = await refund(db, ctx.api, s.telegram_payment_charge_id, now());
      if (back.result === "failed") throw new Error("surplus refund failed"); // Telegram will deliver again
      if (back.result === "done") await ctx.reply(t(ctx.who.lang, "surplus"));
    }
  });

  bot.on("message:refunded_payment", async (ctx) => {
    await data.markRefunded(db, ctx.message.refunded_payment.telegram_payment_charge_id, now());
    await testers.removeIfLost(db, ctx.api, ctx.from.id);
  });

  async function offer(ctx: Ctx) {
    const lang = ctx.who.lang;
    const have = await data.rankNow(db, ctx.from!.id);
    const keys = new InlineKeyboard();
    for (const tier of TIERS) {
      let label = `✓ ${NAMES[lang][tier]}`;
      if (rankOf(tier) > have) {
        label = `${NAMES[lang][tier]} — ${cost(env, have, tier)} ⭐`;
        if (discount(env)) label += ` (${t(lang, "was")} ${cost({ ...env, DISCOUNT: "" }, have, tier)})`;
      }
      keys.text(label, `buy:${tier}`).row();
    }
    const had = tierOfRank(have);
    const sale = discount(env) ? t(lang, "sale", { off: String(discount(env)) }) + "\n\n" : "";
    await ctx.reply(sale + t(lang, "buy") + (had ? `\n\n${t(lang, "have")}: ${NAMES[lang][had]}` : "") + "\n\n" + t(lang, "terms"),
      { reply_markup: keys });
  }

  bot.command("buy", offer);

  bot.callbackQuery(/^buy:(\w+)$/, async (ctx) => {
    const tier = ctx.match![1] as string;
    const lang = ctx.who.lang;
    if (!isTier(tier)) return void (await ctx.answerCallbackQuery());
    const have = await data.rankNow(db, ctx.from.id);
    if (have >= rankOf(tier)) return void (await ctx.answerCallbackQuery({ text: t(lang, "already"), show_alert: true }));
    await ctx.answerCallbackQuery();
    const name = NAMES[lang][tier];
    await ctx.api.sendInvoice(ctx.from.id, `KitsuTube ${name}`, t(lang, "invoice", { name }), payload(tier, have, ctx.from.id),
      "XTR", [{ label: name, amount: cost(env, have, tier) }]);
  });

  // ------------------------------------------------------------ the account

  async function askLink(ctx: Ctx, code: string) {
    const lang = ctx.who.lang;
    const row = await data.linkCode(db, code);
    if (!row || row.used_at !== null || row.expires_at <= now()) return void (await ctx.reply(t(lang, "linkBad")));
    await ctx.reply(t(lang, "linkAsk", { channel: row.mod_uid }),
      { reply_markup: new InlineKeyboard().text(t(lang, "linkYes"), `link:${code.toUpperCase()}`) });
  }

  bot.command("start", async (ctx) => {
    const said = String(ctx.match ?? "");
    if (said.startsWith("link_")) return askLink(ctx, said.slice(5));
    await ctx.reply(t(ctx.who.lang, "start") + "\n\n" + t(ctx.who.lang, "terms"));
  });

  bot.command("link", async (ctx) => {
    const code = String(ctx.match ?? "").trim();
    if (!/^[A-Za-z0-9]{8}$/.test(code)) return void (await ctx.reply(t(ctx.who.lang, "linkHow")));
    await askLink(ctx, code);
  });

  bot.callbackQuery(/^link:([A-Z0-9]{8})$/, async (ctx) => {
    await ctx.answerCallbackQuery();
    const done = await data.useCode(db, ctx.match![1] as string, ctx.from.id, now());
    const key = done.result === "linked" ? "linked" : done.result === "taken" ? "linkTaken" : "linkBad";
    await ctx.reply(t(ctx.who.lang, key, { channel: done.uid ?? "" }));
  });

  bot.command("unlink", async (ctx) => {
    await data.unlink(db, ctx.from!.id);
    await ctx.reply(t(ctx.who.lang, "unlinkDone"));
  });

  bot.command("status", async (ctx) => {
    const lang = ctx.who.lang;
    const tier = tierOfRank(await data.rankNow(db, ctx.from!.id));
    const link = await data.linkOf(db, ctx.from!.id);
    await ctx.reply(t(lang, "status", {
      name: tier ? NAMES[lang][tier] : t(lang, "none"),
      channel: link ? "@" + link.mod_uid : t(lang, "unlinked"),
    }));
  });

  bot.command("testers", async (ctx) => {
    const lang = ctx.who.lang;
    if (!(await testers.eligible(db, ctx.from!.id))) return void (await ctx.reply(t(lang, "testersNo")));
    if (!(await testers.invite(db, ctx.api, ctx.from!.id))) await ctx.reply(t(lang, "testersLater"));
  });

  bot.command("refund_request", async (ctx) => {
    const lang = ctx.who.lang;
    const recent = (await data.paidBy(db, ctx.from!.id)).filter((p) => now() - p.created_at <= REFUND_WINDOW);
    const p = recent[0];
    if (!p) return void (await ctx.reply(t(lang, "refundNone")));
    const marked = await db.prepare("UPDATE payments SET refund_asked_at = ? WHERE charge_id = ? AND refund_asked_at IS NULL")
      .bind(now(), p.charge_id).run();
    if (!marked.meta.changes) return void (await ctx.reply(t(lang, "refundAlready")));
    for (const admin of admins(env)) {
      await ctx.api.sendMessage(admin, `Запрос возврата: ${ctx.from!.id}, ${p.tier}, ${p.stars} ⭐\n/refund ${p.charge_id}`)
        .catch(() => undefined);
    }
    await ctx.reply(t(lang, "refundAsked"));
  });

  bot.command("lang", (ctx) => ctx.reply(t(ctx.who.lang, "lang"),
    { reply_markup: new InlineKeyboard().text("Русский", "lang:ru").text("English", "lang:en") }));

  bot.callbackQuery(/^lang:(ru|en)$/, async (ctx) => {
    const lang = ctx.match![1] as "ru" | "en";
    await data.setLang(db, ctx.from.id, lang);
    await ctx.answerCallbackQuery();
    await ctx.reply(t(lang, "help"));
  });

  bot.command("help", (ctx) => ctx.reply(t(ctx.who.lang, "help")));
  bot.command("terms", (ctx) => ctx.reply(t(ctx.who.lang, "terms")));
  bot.command("paysupport", (ctx) => ctx.reply(t(ctx.who.lang, "support")));

  // ------------------------------------------------------------ administrators

  const admin = bot.filter((ctx) => !!ctx.from && admins(env).includes(ctx.from.id));
  const words = (ctx: { match?: unknown }) => String(ctx.match ?? "").trim().split(/\s+/).filter(Boolean);

  async function target(ctx: Ctx, text: string | undefined) {
    const id = text ? await data.findUser(db, text) : null;
    if (id === null) await ctx.reply("Не нашёл. Укажите Telegram ID, @ник в Telegram или yt:канал.");
    return id;
  }

  admin.command("grant", async (ctx) => {
    const [who, tier = ""] = words(ctx);
    if (!isTier(tier)) return void (await ctx.reply(`/grant <user> <${TIERS.join("|")}>`));
    const id = await target(ctx, who);
    if (id === null) return;
    await data.grant(db, id, tier, now());
    await data.audit(db, ctx.from!.id, "grant " + tier, String(id), now());
    const sent = await testers.invite(db, ctx.api, id);
    await ctx.reply(`Выдано: ${id} — ${tier}` + (sent ? ". Приглашение в группу тестеров отправлено." : ""));
  });

  admin.command("revoke", async (ctx) => {
    const id = await target(ctx, words(ctx)[0]);
    if (id === null) return;
    await data.revoke(db, id, now());
    await testers.removeIfLost(db, ctx.api, id);
    await data.audit(db, ctx.from!.id, "revoke", String(id), now());
    await ctx.reply(`Статус снят: ${id}. Звёзды не возвращались — для этого /refund.`);
  });

  admin.command("unlink_user", async (ctx) => {
    const id = await target(ctx, words(ctx)[0]);
    if (id === null) return;
    await data.unlink(db, id);
    await data.audit(db, ctx.from!.id, "unlink", String(id), now());
    await ctx.reply(`Канал отвязан: ${id}`);
  });

  admin.command("lookup", async (ctx) => {
    const id = await target(ctx, words(ctx)[0]);
    if (id === null) return;
    const tier = tierOfRank(await data.rankNow(db, id));
    const link = await data.linkOf(db, id);
    const rows = (await db.prepare("SELECT charge_id, tier, stars, status FROM payments WHERE user_id = ? ORDER BY created_at DESC LIMIT 10")
      .bind(id).all<data.Payment>()).results;
    await ctx.reply([`ID ${id}`, `Статус: ${tier ?? "нет"}`, `Канал: ${link ? "@" + link.mod_uid : "нет"}`,
      ...rows.map((p) => `${p.tier} ${p.stars}⭐ ${p.status} ${p.charge_id}`)].join("\n"));
  });

  admin.command("refund", async (ctx) => {
    const [what] = words(ctx);
    if (!what) return void (await ctx.reply("/refund <charge_id или user_id>"));
    // a whole account: every payment that still holds, the upgrades first
    const charges = /^\d{1,15}$/.test(what) ? (await data.paidBy(db, Number(what))).map((p) => p.charge_id) : [what];
    if (!charges.length) return void (await ctx.reply("Возвращать нечего."));
    const said: string[] = [];
    for (const charge of charges) {
      const done = await refund(db, ctx.api, charge, now());
      await data.audit(db, ctx.from!.id, "refund " + done.result, charge, now());
      said.push({
        done: "Возвращено", unknown: "Такого платежа нет", already: "Уже возвращён",
        upgraded: "Сначала верните более поздний апгрейд", failed: "Telegram отказал",
      }[done.result] + ": " + charge);
      if (done.result === "done") {
        await testers.removeIfLost(db, ctx.api, done.user!);
        const lang = (await db.prepare("SELECT lang FROM users WHERE telegram_id = ?").bind(done.user!).first<{ lang: "ru" | "en" }>())?.lang ?? "ru";
        await ctx.api.sendMessage(done.user!, t(lang, "refunded", { name: NAMES[lang][done.tier as Tier] })).catch(() => undefined);
      }
    }
    await ctx.reply(said.join("\n"));
  });

  admin.command("stats", async (ctx) => {
    const days = Math.min(3650, Math.max(1, Number(words(ctx)[0]) || 30));
    const counts = (await db.prepare("SELECT r, COUNT(*) AS n FROM (SELECT user_id, MAX(rank) AS r FROM entitlements " +
      "WHERE revoked_at IS NULL GROUP BY user_id) GROUP BY r").all<{ r: number; n: number }>()).results;
    const sum = async (since: number) => (await db.prepare(
      "SELECT COALESCE(SUM(stars), 0) AS s FROM payments WHERE status = 'paid' AND created_at >= ?").bind(since).first<{ s: number }>())!.s;
    await ctx.reply([
      ...TIERS.map((tier) => `${tier}: ${counts.find((c) => c.r === rankOf(tier))?.n ?? 0} (цена ${price(env, tier)}⭐)`),
      `Выручка за ${days} дн.: ${await sum(now() - days * 86400000)}⭐`,
      `За всё время: ${await sum(0)}⭐`,
    ].join("\n"));
  });

  admin.command("broadcast", async (ctx) => {
    const text = String(ctx.match ?? "").trim();
    if (!text) return void (await ctx.reply("/broadcast <текст>"));
    const made = await db.prepare("INSERT INTO broadcasts (admin_id, text, created_at) VALUES (?, ?, ?)")
      .bind(ctx.from!.id, text, now()).run();
    const count = (await db.prepare("SELECT COUNT(*) AS n FROM users").first<{ n: number }>())!.n;
    await ctx.reply(`Отправить ${count} пользователям?\n\n${text}`,
      { reply_markup: new InlineKeyboard().text("Отправить", `cast:${made.meta.last_row_id}`) });
  });

  // a Worker may make only so many requests in one go: a batch per press
  admin.callbackQuery(/^cast:(\d+)$/, async (ctx) => {
    await ctx.answerCallbackQuery();
    const id = Number(ctx.match![1]);
    const cast = await db.prepare("SELECT text, sent_up_to FROM broadcasts WHERE id = ?").bind(id).first<{ text: string; sent_up_to: number }>();
    if (!cast) return;
    const next = (await db.prepare("SELECT telegram_id AS id FROM users WHERE telegram_id > ? ORDER BY telegram_id LIMIT ?")
      .bind(cast.sent_up_to, BATCH).all<{ id: number }>()).results;
    if (!next.length) return void (await ctx.reply("Всем уже отправлено."));
    // moved on before sending, so a second press cannot send the same batch twice
    const moved = await db.prepare("UPDATE broadcasts SET sent_up_to = ? WHERE id = ? AND sent_up_to = ?")
      .bind(next[next.length - 1]!.id, id, cast.sent_up_to).run();
    if (!moved.meta.changes) return;
    await data.audit(db, ctx.from.id, "broadcast batch", String(id), now());
    let sent = 0;
    for (const user of next) await ctx.api.sendMessage(user.id, cast.text).then(() => sent++, () => undefined);
    await ctx.reply(`Отправлено: ${sent}`, next.length === BATCH
      ? { reply_markup: new InlineKeyboard().text("Продолжить", `cast:${id}`) } : undefined);
  });

  return bot;
}
