import type { Tier } from "./config";

export const NAMES: Record<"ru" | "en", Record<Tier, string>> = {
  ru: { supporter: "Саппортер", vip: "VIP", premium: "Премиум" },
  en: { supporter: "Supporter", vip: "VIP", premium: "Premium" },
};

const ru = {
  start: "Это бот KitsuTube. Здесь можно поддержать проект звёздами Telegram и получить статус в моде.\n\n/buy — статусы и цены\n/status — ваш статус\n/link — привязать канал в KitsuTube\n/lang — язык\n/help — все команды",
  help: "/buy — купить статус\n/status — ваш статус\n/link КОД — привязать канал\n/unlink — отвязать канал\n/refund_request — попросить возврат\n/terms — условия\n/paysupport — помощь с оплатой\n/lang — Русский / English",
  terms: "Это цифровой статус в KitsuTube, разовая покупка навсегда. Обмена на деньги нет. Возврат — по запросу в течение 3 дней (/refund_request), решение принимает администратор.",
  buy: "Выберите статус. Высший включает всё из низших; переход оплачивается разницей цен.\n\n• Саппортер — значок саппортера\n• VIP — значок и титул «VIP» у ника\n• Премиум — всё это и градиент на нике (появится позже)",
  have: "У вас уже есть",
  invoice: "Статус «{name}» в KitsuTube. Разовая покупка навсегда.",
  already: "У вас уже есть этот статус или выше, платить не нужно.",
  stale: "Счёт устарел. Откройте /buy и выберите статус заново.",
  paid: "Оплата получена. Ваш статус: «{name}». Спасибо!",
  surplus: "Этот статус у вас уже был — звёзды возвращены.",
  status: "Статус: {name}\nКанал: {channel}",
  none: "нет",
  unlinked: "не привязан (откройте KitsuTube, получите код и отправьте /link КОД)",
  linkHow: "Откройте в KitsuTube раздел статуса, получите код и отправьте его сюда: /link КОД. Код действует 10 минут.",
  linkAsk: "Привязать канал @{channel} к этому Telegram-аккаунту? Соглашайтесь, только если код вы получили сами на своём телефоне.",
  linkYes: "Привязать",
  linked: "Канал @{channel} привязан.",
  linkBad: "Код не подходит или устарел. Получите новый в KitsuTube.",
  linkTaken: "Канал @{channel} уже привязан к другому аккаунту. Напишите администратору (/paysupport).",
  unlinkDone: "Канал отвязан. Купленный статус остаётся за вашим аккаунтом.",
  refundNone: "Нет платежей за последние 3 дня, по которым можно запросить возврат.",
  refundAsked: "Запрос отправлен. Администратор рассмотрит его и ответит.",
  refundAlready: "Запрос по этому платежу уже отправлен.",
  refunded: "Звёзды за «{name}» возвращены, статус снят.",
  support: "Если с оплатой что-то не так, используйте /refund_request или напишите администратору в группе KitsuTube.",
  error: "Что-то пошло не так. Попробуйте ещё раз чуть позже.",
  lang: "Выберите язык / Choose a language",
};

const en: typeof ru = {
  start: "This is the KitsuTube bot. Support the project with Telegram Stars and get a status in the mod.\n\n/buy — statuses and prices\n/status — your status\n/link — link your channel in KitsuTube\n/lang — language\n/help — all commands",
  help: "/buy — buy a status\n/status — your status\n/link CODE — link a channel\n/unlink — unlink it\n/refund_request — ask for a refund\n/terms — terms\n/paysupport — payment help\n/lang — Русский / English",
  terms: "This is a digital status in KitsuTube, bought once, for good. It cannot be exchanged for money. Refunds on request within 3 days (/refund_request), decided by an administrator.",
  buy: "Choose a status. A higher one includes the lower ones; upgrading costs the difference.\n\n• Supporter — the supporter badge\n• VIP — the badge and a “VIP” title by your name\n• Premium — all of that and a gradient on your name (coming later)",
  have: "You have",
  invoice: "The “{name}” status in KitsuTube. Bought once, for good.",
  already: "You already have this status or a higher one, there is nothing to pay.",
  stale: "This invoice is out of date. Open /buy and choose again.",
  paid: "Payment received. Your status: “{name}”. Thank you!",
  surplus: "You already had this status — the Stars have been returned.",
  status: "Status: {name}\nChannel: {channel}",
  none: "none",
  unlinked: "not linked (open KitsuTube, get a code and send /link CODE)",
  linkHow: "Open the status section in KitsuTube, get a code and send it here: /link CODE. It works for 10 minutes.",
  linkAsk: "Link the channel @{channel} to this Telegram account? Agree only if you got the code yourself on your own phone.",
  linkYes: "Link",
  linked: "The channel @{channel} is linked.",
  linkBad: "The code is wrong or out of date. Get a new one in KitsuTube.",
  linkTaken: "The channel @{channel} is linked to another account. Write to an administrator (/paysupport).",
  unlinkDone: "The channel is unlinked. The status you bought stays with your account.",
  refundNone: "There is no payment from the last 3 days to ask a refund for.",
  refundAsked: "The request is sent. An administrator will look at it and answer.",
  refundAlready: "A request for this payment has already been sent.",
  refunded: "The Stars for “{name}” are returned and the status is removed.",
  support: "If something is wrong with a payment, use /refund_request or write to an administrator in the KitsuTube group.",
  error: "Something went wrong. Please try again a bit later.",
  lang: "Выберите язык / Choose a language",
};

export function t(lang: "ru" | "en", key: keyof typeof ru, values: Record<string, string> = {}): string {
  return (lang === "en" ? en : ru)[key].replace(/\{(\w+)\}/g, (_, name) => values[name] ?? "");
}
