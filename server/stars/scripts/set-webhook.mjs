// Tells Telegram where the bot lives. Needs BOT_TOKEN, WEBHOOK_SECRET and WORKER_URL in the environment.
const { BOT_TOKEN, WEBHOOK_SECRET, WORKER_URL } = process.env;
if (!BOT_TOKEN || !WEBHOOK_SECRET || !WORKER_URL) {
  console.error("Set BOT_TOKEN, WEBHOOK_SECRET and WORKER_URL.");
  process.exit(1);
}

async function call(method, body) {
  let answer;
  try {
    answer = await (await fetch(`https://api.telegram.org/bot${BOT_TOKEN}/${method}`, {
      method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(body),
    })).json();
  } catch {
    console.error(`${method}: no connection`); // the error itself would show the token
    process.exit(1);
  }
  console.log(`${method}: ${answer.ok ? "ok" : answer.description}`);
  if (!answer.ok) process.exit(1);
}

await call("setWebhook", {
  url: `${WORKER_URL.replace(/\/$/, "")}/telegram`,
  secret_token: WEBHOOK_SECRET,
  allowed_updates: ["message", "callback_query", "pre_checkout_query", "chat_join_request"],
});
await call("setMyCommands", {
  commands: [
    ["buy", "Статусы и цены"], ["status", "Мой статус"], ["link", "Привязать канал"], ["testers", "Группа тестеров (Премиум)"], ["refund_request", "Запросить возврат"],
    ["terms", "Условия"], ["paysupport", "Помощь с оплатой"], ["lang", "Язык / Language"], ["help", "Все команды"],
  ].map(([command, description]) => ({ command, description })),
});
