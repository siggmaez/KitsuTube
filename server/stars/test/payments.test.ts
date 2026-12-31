import { describe, expect, it } from "vitest";
import { cost, rights } from "../src/config";
import { rankNow } from "../src/db";
import { clock, env, harness } from "./helpers";

const count = async (db: D1Database, table: string) =>
  (await db.prepare(`SELECT COUNT(*) AS n FROM ${table}`).first<{ n: number }>())!.n;

describe("paying", () => {
  it("gives the status once however often Telegram tells of the payment", async () => {
    const h = harness();
    await h.paid(5, "t1:supporter:0:5", 100, "ch1");
    await h.paid(5, "t1:supporter:0:5", 100, "ch1");
    expect(await count(h.env.DB, "payments")).toBe(1);
    expect(await count(h.env.DB, "entitlements")).toBe(1);
    expect(h.count("sendMessage")).toBe(1);
  });

  it("charges the difference for an upgrade", async () => {
    const h = harness();
    await h.paid(5, "t1:supporter:0:5", 100, "ch1");
    await h.press(5, "buy:vip");
    expect(h.last("sendInvoice")).toMatchObject({ currency: "XTR", payload: "t1:vip:1:5", prices: [{ amount: 200 }] });
    await h.checkout(5, "t1:vip:1:5", 200);
    expect(h.last("answerPreCheckoutQuery").ok).toBe(true);
    expect(cost(env(), 2, "premium")).toBe(400);
  });

  it("takes the sale off the invoice, the upgrade and the checkout", async () => {
    const h = harness({ ...env(), DISCOUNT: "60" });
    await h.press(5, "buy:supporter");
    expect(h.last("sendInvoice")).toMatchObject({ payload: "t1:supporter:0:5", prices: [{ amount: 40 }] });
    await h.checkout(5, "t1:supporter:0:5", 100);
    expect(h.last("answerPreCheckoutQuery").ok).toBe(false);
    await h.paid(5, "t1:supporter:0:5", 40, "ch1");
    await h.press(5, "buy:premium");
    expect(h.last("sendInvoice")).toMatchObject({ prices: [{ amount: 240 }] });
  });

  it("sends no invoice and refuses checkout for what one already has", async () => {
    const h = harness();
    await h.paid(5, "t1:vip:0:5", 300, "ch1");
    await h.press(5, "buy:supporter");
    await h.press(5, "buy:vip");
    expect(h.count("sendInvoice")).toBe(0);
    await h.checkout(5, "t1:vip:0:5", 300);
    expect(h.last("answerPreCheckoutQuery").ok).toBe(false);
  });

  it("refuses another person's invoice and a changed price", async () => {
    const h = harness();
    await h.checkout(6, "t1:vip:0:5", 300);
    expect(h.last("answerPreCheckoutQuery").ok).toBe(false);
    await h.checkout(5, "t1:vip:0:5", 1);
    expect(h.last("answerPreCheckoutQuery").ok).toBe(false);
  });

  it("returns the Stars when the same status is paid for twice", async () => {
    const h = harness();
    await h.paid(5, "t1:vip:0:5", 300, "ch1");
    await h.paid(5, "t1:vip:0:5", 300, "ch2");
    expect(h.last("refundStarPayment")).toMatchObject({ user_id: 5, telegram_payment_charge_id: "ch2" });
    expect(await rankNow(h.env.DB, 5)).toBe(2);
    expect(await count(h.env.DB, "entitlements")).toBe(1);
  });
});

describe("refunds", () => {
  it("takes back the status, the upgrade before what it was built on", async () => {
    const h = harness();
    await h.paid(5, "t1:supporter:0:5", 100, "ch1");
    clock.now += 1000;
    await h.paid(5, "t1:vip:1:5", 200, "ch2");
    await h.say(900, "/refund ch1");
    expect(h.count("refundStarPayment")).toBe(0);
    await h.say(900, "/refund ch2");
    expect(await rankNow(h.env.DB, 5)).toBe(1);
    await h.say(900, "/refund 5");
    expect(await rankNow(h.env.DB, 5)).toBe(0);
    await h.say(900, "/refund ch1");
    expect(h.count("refundStarPayment")).toBe(2);
  });

  it("is for administrators only", async () => {
    const h = harness();
    await h.paid(5, "t1:vip:0:5", 300, "ch1");
    await h.say(5, "/refund ch1");
    await h.say(5, "/grant 5 premium");
    expect(h.count("refundStarPayment")).toBe(0);
    expect(await rankNow(h.env.DB, 5)).toBe(2);
  });

  it("lets a person ask within three days, once", async () => {
    const h = harness();
    await h.paid(5, "t1:vip:0:5", 300, "ch1");
    await h.say(5, "/refund_request");
    await h.say(5, "/refund_request");
    expect(h.calls.filter((c) => c.method === "sendMessage" && c.payload.chat_id === 900)).toHaveLength(1);
    await h.paid(6, "t1:vip:0:6", 300, "ch2");
    clock.now += 4 * 24 * 3600 * 1000;
    await h.say(6, "/refund_request");
    expect(h.calls.filter((c) => c.method === "sendMessage" && c.payload.chat_id === 900)).toHaveLength(1);
  });
});

describe("rights", () => {
  it("grow with the tier", () => {
    expect(rights(0)).toEqual({ badge: false, title: false, gradient: false });
    expect(rights(1)).toEqual({ badge: true, title: false, gradient: false });
    expect(rights(2)).toEqual({ badge: true, title: true, gradient: false });
    expect(rights(3)).toEqual({ badge: true, title: true, gradient: true });
  });
});
