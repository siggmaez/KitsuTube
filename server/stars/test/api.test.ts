import { createPublicKey, verify } from "node:crypto";
import { describe, expect, it } from "vitest";
import { api } from "../src/api";
import type { Env } from "../src/config";
import worker from "../src/index";
import { clock, env, harness, keys } from "./helpers";

const call = (e: Env, path: string, init?: RequestInit, now = clock.now) =>
  api(new Request("https://x" + path, init), e, now);
const post = (e: Env, path: string, body: object, now = clock.now) =>
  call(e, path, { method: "POST", body: JSON.stringify(body) }, now);

async function read(r: Response): Promise<any> {
  const text = await r.text();
  const key = createPublicKey(keys.publicKey.export({ type: "spki", format: "pem" }));
  expect(verify("sha256", Buffer.from(text), key, Buffer.from(r.headers.get("x-signature")!, "base64"))).toBe(true);
  return JSON.parse(text);
}

async function link(e: Env, user: number, uid: string) {
  const made = await read(await post(e, "/v1/link/start", { uid }));
  const h = harness(e);
  await h.say(user, "/link " + made.code);
  await h.press(user, "link:" + made.code);
  return made;
}

describe("linking", () => {
  it("links by a one-time code after the person agrees", async () => {
    const e = env();
    const made = await read(await post(e, "/v1/link/start", { uid: "@Someone" }));
    const confirm = async () => read(await post(e, "/v1/link/confirm", { code: made.code, poll: made.poll }));
    expect((await confirm()).state).toBe("pending");
    const h = harness(e);
    await h.say(5, "/link " + made.code);
    expect((await confirm()).state).toBe("pending");
    await h.press(5, "link:" + made.code);
    expect(await confirm()).toMatchObject({ state: "linked", uid: "someone" });
    await h.press(6, "link:" + made.code);
    expect(h.last("sendMessage").text).toContain("устарел");
  });

  it("forgets a code after ten minutes", async () => {
    const e = env();
    const made = await read(await post(e, "/v1/link/start", { uid: "someone" }));
    clock.now += 10 * 60 * 1000;
    await harness(e).press(5, "link:" + made.code);
    expect(await read(await post(e, "/v1/link/confirm", { code: made.code, poll: made.poll }))).toMatchObject({ state: "expired" });
  });

  it("does not give one channel to two accounts, nor tell a stranger about a code", async () => {
    const e = env();
    await link(e, 5, "someone");
    const made = await link(e, 6, "someone");
    expect((await e.DB.prepare("SELECT telegram_id AS id FROM links").first<{ id: number }>())!.id).toBe(5);
    expect((await post(e, "/v1/link/confirm", { code: made.code, poll: "no" })).status).toBe(404);
  });
});

describe("api", () => {
  it("answers about one channel in a fixed form, signed", async () => {
    const e = env();
    await link(e, 5, "someone");
    await harness(e).say(900, "/grant 5 vip");
    expect(await read(await call(e, "/v1/status?uid=Someone"))).toEqual({
      issued: clock.now, uid: "someone", tier: "vip",
      rights: { badge: true, title: true, gradient: false }, title: "VIP", nick_gradient: null,
    });
    expect(await read(await call(e, "/v1/status?uid=nobody"))).toMatchObject({ tier: null, title: null });
  });

  it("lists everyone with a status, with an ETag", async () => {
    const e = env();
    await link(e, 5, "someone");
    await link(e, 6, "without");
    await harness(e).say(900, "/grant 5 premium");
    const first = await call(e, "/v1/badges");
    const etag = first.headers.get("etag")!;
    expect((await read(first)).badges).toEqual([{
      uid: "someone", tier: "premium", rights: { badge: true, title: true, gradient: true }, title: "Premium", nick_gradient: null,
    }]);
    expect((await call(e, "/v1/badges", { headers: { "if-none-match": etag } })).status).toBe(304);
  });

  it("stops after the limit", async () => {
    const e = { ...env(), API_LIMIT: { limit: async () => ({ success: false }) } };
    expect((await call(e, "/v1/badges")).status).toBe(429);
  });

  it("takes updates only with the secret", async () => {
    const r = await worker.fetch(new Request("https://x/telegram", { method: "POST", body: "{}" }), env());
    expect(r.status).toBe(401);
  });
});
