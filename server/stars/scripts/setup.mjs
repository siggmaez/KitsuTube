// One go at everything the deploy needs: asks for the two tokens (hidden, typed by the owner),
// works out the rest and puts it all into the repository's GitHub secrets. Nothing secret is
// printed or written to a file. Run: node server/stars/scripts/setup.mjs
import { spawnSync } from "node:child_process";
import { generateKeyPairSync, randomBytes } from "node:crypto";
import { writeFileSync } from "node:fs";
import { createInterface } from "node:readline";
import { Writable } from "node:stream";

const REPO = "siggmaez/KitsuTube";
let hide = false;
// while a token is typed or pasted, a star for each sign, so that it is seen to arrive
const out = new Writable({ write(chunk, _, done) {
  const text = String(chunk);
  if (!hide) process.stdout.write(chunk);
  else if (!/[\x00-\x1f\x7f]/.test(text)) process.stdout.write("*".repeat(text.length));
  done();
} });
/** What was copied, so that nothing has to be pasted into the window at all. */
const copied = () => (spawnSync("powershell", ["-NoProfile", "-Command", "Get-Clipboard -Raw"], { encoding: "utf8" }).stdout ?? "").trim();
const rl = createInterface({ input: process.stdin, output: out, terminal: true });
const ask = (words, secret = false) => new Promise((done) => {
  // the question goes to rl, which would otherwise wipe the line it was written on
  rl.question(words, (answer) => {
    hide = false;
    let value = answer.trim();
    if (secret && !value) value = copied();
    if (secret) process.stdout.write(`\n(принято, знаков: ${value.length})\n`);
    done(value);
  });
  hide = secret;
});
const stop = (words) => { console.log("\n" + words); process.exit(1); };

async function get(url, headers) {
  try {
    return await (await fetch(url, { headers, signal: AbortSignal.timeout(20000) })).json();
  } catch {
    return stop("Нет связи. Проверьте интернет и запустите ещё раз."); // the error would show the address
  }
}

if (spawnSync("gh", ["auth", "status"]).status !== 0) stop("Сначала войдите в GitHub командой: gh auth login");

console.log("\n=== Шаг 1 из 2: бот ===\nВ @BotFather отправьте /revoke, выберите бота и скопируйте НОВЫЙ токен.");
const bot = await ask("Скопируйте токен и просто нажмите Enter (вставлять не нужно): ", true);
const me = await get(`https://api.telegram.org/bot${bot}/getMe`);
if (!me.ok) stop("Telegram не принял этот токен. Запустите ещё раз и вставьте новый.");
const name = me.result.username;
console.log(`Бот найден: @${name}`);

await ask(`\nОткройте в Telegram @${name}, нажмите «Start», вернитесь сюда и нажмите Enter. `);
const updates = await get(`https://api.telegram.org/bot${bot}/getUpdates`);
let admin = updates.ok ? updates.result.map((u) => u.message).filter((m) => m?.chat.type === "private").at(-1)?.from : null;
if (admin) {
  const yes = await ask(`Администратором будет ${admin.first_name}${admin.username ? " (@" + admin.username + ")" : ""}. Это вы? (да/нет): `);
  if (!/^(д|y)/i.test(yes)) admin = null;
}
const adminId = admin ? String(admin.id) : await ask("Напишите свой Telegram ID цифрами (его покажет @userinfobot): ");
if (!/^\d{3,15}$/.test(adminId)) stop("Это не похоже на Telegram ID.");

console.log(`
=== Шаг 2 из 2: Cloudflare ===
1. Откройте https://dash.cloudflare.com/profile/api-tokens
2. Create Token -> напротив «Edit Cloudflare Workers» нажмите Use template.
3. Нажмите + Add more и выберите: Account, D1, Edit.
4. Account Resources: ваш аккаунт. Zone Resources: All zones.
5. Continue to summary -> Create Token -> Copy.`);
const cf = await ask("Скопируйте токен и просто нажмите Enter (вставлять не нужно): ", true);
const auth = { authorization: `Bearer ${cf}` };
const accounts = await get("https://api.cloudflare.com/client/v4/accounts", auth);
if (!accounts.success || !accounts.result.length) stop("Cloudflare не принял этот токен.");
let account = accounts.result[0];
if (accounts.result.length > 1) {
  accounts.result.forEach((a, i) => console.log(`${i + 1}. ${a.name}`));
  account = accounts.result[Number(await ask("Номер аккаунта: ")) - 1] ?? stop("Нет такого номера.");
}
const d1 = await get(`https://api.cloudflare.com/client/v4/accounts/${account.id}/d1/database`, auth);
if (!d1.success) stop("У токена нет права D1. Создайте заново и не пропустите пункт 3.");

const { privateKey, publicKey } = generateKeyPairSync("ec", { namedCurve: "P-256" });
const secrets = {
  BOT_TOKEN: bot,
  WEBHOOK_SECRET: randomBytes(32).toString("hex"),
  ADMIN_IDS: adminId,
  API_SIGNING_KEY: privateKey.export({ type: "pkcs8", format: "der" }).toString("base64"),
  CLOUDFLARE_API_TOKEN: cf,
  CLOUDFLARE_ACCOUNT_ID: account.id,
};
console.log("\nЗаписываю секреты в GitHub…");
for (const [key, value] of Object.entries(secrets)) {
  // through the input, so the value is in no command line
  const set = spawnSync("gh", ["secret", "set", key, "-R", REPO], { input: value, encoding: "utf8" });
  if (set.status !== 0) stop(`Не записался ${key}: ${set.stderr}`);
  console.log("  " + key + " — готово");
}
writeFileSync(new URL("../setup-result.json", import.meta.url), JSON.stringify(
  { bot: name, publicKey: publicKey.export({ type: "spki", format: "der" }).toString("base64") }, null, 2));
console.log("\nВсё. Вернитесь в чат и напишите «готово».");
rl.close();
