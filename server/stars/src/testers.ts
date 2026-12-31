import { InlineKeyboard, type Api } from "grammy";
import { rankOf } from "./config";
import { rankNow } from "./db";
import { t } from "./i18n";

/** The name of the bot's own invite links: only requests made by them are turned down. */
export const LINK_NAME = "premium";

export async function group(db: D1Database): Promise<number | null> {
  const row = await db.prepare("SELECT value FROM settings WHERE key = 'testers_chat'").first<{ value: string }>();
  return row ? Number(row.value) : null;
}

export const setGroup = (db: D1Database, chat: number) =>
  db.prepare("INSERT OR REPLACE INTO settings (key, value) VALUES ('testers_chat', ?)").bind(String(chat)).run();

export const eligible = async (db: D1Database, user: number) => (await rankNow(db, user)) >= rankOf("premium");

const langOf = async (db: D1Database, user: number) =>
  (await db.prepare("SELECT lang FROM users WHERE telegram_id = ?").bind(user).first<{ lang: "ru" | "en" }>())?.lang ?? "ru";

/**
 * A link that only asks to come in: the bot lets in those who have Premium, so passing it on gives
 * nothing. False when there is no group yet or Telegram would not have it (the bot is no admin there).
 */
export async function invite(db: D1Database, api: Api, user: number): Promise<boolean> {
  const chat = await group(db);
  if (chat === null || !(await eligible(db, user))) return false;
  try {
    const link = await api.createChatInviteLink(chat, { name: LINK_NAME, creates_join_request: true });
    const lang = await langOf(db, user);
    await api.sendMessage(user, t(lang, "testers"),
      { reply_markup: new InlineKeyboard().url(t(lang, "testersButton"), link.invite_link) });
    return true;
  } catch {
    return false;
  }
}

/** Takes out of the group someone the bot let in and who no longer has Premium. Nobody else. */
export async function removeIfLost(db: D1Database, api: Api, user: number): Promise<void> {
  const chat = await group(db);
  if (chat === null || (await eligible(db, user))) return;
  const came = await db.prepare("SELECT 1 FROM testers_joined WHERE user_id = ?").bind(user).first();
  if (!came) return;
  try {
    await api.banChatMember(chat, user);
    await api.unbanChatMember(chat, user, { only_if_banned: true }); // out, but free to come back
    await db.prepare("DELETE FROM testers_joined WHERE user_id = ?").bind(user).run();
  } catch {
    // the bot may not remove members there: the record stays
  }
}
