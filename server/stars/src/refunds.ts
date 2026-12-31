import { GrammyError, type Api } from "grammy";
import { hasUpgradeOver, markRefunded, payment } from "./db";

export type Refund = { result: "done" | "unknown" | "already" | "upgraded" | "failed"; user?: number; tier?: string };

/** Sends the Stars back through Telegram and only then takes the status away. */
export async function refund(db: D1Database, api: Api, charge: string, now: number): Promise<Refund> {
  const p = await payment(db, charge);
  if (!p) return { result: "unknown" };
  if (p.status === "refunded") return { result: "already" };
  if (p.status === "paid" && (await hasUpgradeOver(db, p))) return { result: "upgraded" };
  try {
    await api.refundStarPayment(p.user_id, charge);
  } catch (e) {
    if (!(e instanceof GrammyError && e.description.includes("CHARGE_ALREADY_REFUNDED"))) return { result: "failed" };
  }
  await markRefunded(db, charge, now);
  return { result: "done", user: p.user_id, tier: p.tier };
}
