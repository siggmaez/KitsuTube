# kitsu-auth: confirming a Telegram account

A Cloudflare Worker (`kitsu-auth`, D1 database `kitsu-auth`) between the apps and the project's bot.
Endpoints are described at the top of `worker.js`.

- Tests (mock Telegram, local database): `node test.mjs`
- Deploy: `npx wrangler d1 execute kitsu-auth --remote --file schema.sql` then `npx wrangler deploy`
- Connecting the bot (once, by its owner): `powershell -ExecutionPolicy Bypass -File connect-bot.ps1`
