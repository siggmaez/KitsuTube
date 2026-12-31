# Бот статусов KitsuTube (Telegram Stars)

Воркер `kitsutube-stars` на Cloudflare: бот в Telegram и API для мода. База — отдельная D1 `kitsutube-stars`;
остальной сервер KitsuTube он не трогает. На своём компьютере ничего собирать не нужно.

## Настройка (один раз)

1. **Бот.** В [@BotFather](https://t.me/BotFather): `/newbot`, имя, юзернейм. Токен понадобится на шаге 4 —
   никому его не показывайте и не вставляйте в чаты и файлы.
2. **Звёзды.** Отдельно включать оплату для Stars не нужно: счета в валюте `XTR` работают без платёжного
   провайдера. Telegram требует у таких ботов команды `/terms` и `/paysupport` — они уже есть.
3. **Ключ Cloudflare.** dash.cloudflare.com → My Profile → API Tokens → Create Token → шаблон
   «Edit Cloudflare Workers», добавьте право `D1: Edit`. Account ID — на странице Workers.
4. **Секреты GitHub.** Репозиторий → Settings → Secrets and variables → Actions → New repository secret:

   | Имя | Что это |
   |---|---|
   | `CLOUDFLARE_API_TOKEN` | токен из шага 3 |
   | `CLOUDFLARE_ACCOUNT_ID` | Account ID |
   | `BOT_TOKEN` | токен бота |
   | `WEBHOOK_SECRET` | своя случайная строка: латиница и цифры, от 32 знаков |
   | `ADMIN_IDS` | ваши Telegram ID через запятую |
   | `API_SIGNING_KEY` | закрытый ключ из шага 5 |

5. **Ключи подписи.** `node server/stars/scripts/gen-keys.mjs` печатает пару. Закрытый ключ — в секрет
   `API_SIGNING_KEY`. Открытый не секретный: он вписывается в мод (`Stars.java`).
6. **Деплой.** Влейте ветку в `main` (или создайте `main` из неё). Workflow `deploy.yml` создаст базу D1,
   применит миграции, выложит воркер, передаст ему секреты и установит webhook.

Адрес воркера: `https://kitsutube-stars.<ваш-поддомен>.workers.dev`. Если поддомен не `sonic-nurali`,
задайте переменную репозитория `STARS_WORKER_URL`.

Webhook вручную: `BOT_TOKEN`, `WEBHOOK_SECRET`, `WORKER_URL` в окружении и `node scripts/set-webhook.mjs`.

## Команды

Пользователь: `/start`, `/buy`, `/status`, `/link КОД`, `/unlink`, `/refund_request`, `/terms`,
`/paysupport`, `/lang`, `/help`.

Администратор: `/grant <user> <supporter|vip|premium>`, `/revoke <user>` (без возврата звёзд),
`/lookup <user>`, `/refund <charge_id|user_id>`, `/stats [дней]`, `/broadcast <текст>` (отправляется по 25
после нажатия кнопки), `/unlink_user <user>`. `<user>` — Telegram ID, `@ник` или `yt:канал`.

## Группа тестеров (Премиум)

1. Добавьте бота в группу тестеров администратором с правами «приглашать по ссылке» и «блокировать участников».
2. Отправьте в самой группе `/testers_group` (не анонимно) — от аккаунта из `ADMIN_IDS`.

Премиуму бот присылает ссылку с заявкой на вступление и сам одобряет заявку; чужая заявка по этой ссылке
отклоняется. При возврате или `/revoke` бот убирает из группы только тех, кого сам впустил. `/testers`
присылает ссылку заново.

## Цены

`PRICE_SUPPORTER`, `PRICE_VIP`, `PRICE_PREMIUM` в `wrangler.jsonc` (сейчас заглушки 100 / 300 / 700).
Переход на уровень выше стоит разницу цен. Скидка на все цены — `DISCOUNT` там же (проценты, "0" — без скидки).

## Тесты

`.github/workflows/tests.yml`: проверка типов и vitest на настоящем SQLite с миграциями.

Деплой запускается только тогда, когда push в `main` меняет что-то в `server/stars/`.
