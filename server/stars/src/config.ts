export interface RateLimit { limit(options: { key: string }): Promise<{ success: boolean }> }

export interface Env {
  DB: D1Database;
  BOT_TOKEN: string;
  WEBHOOK_SECRET: string;
  ADMIN_IDS: string;
  /** ECDSA P-256 private key, PKCS#8 in base64 (scripts/gen-keys.mjs). */
  API_SIGNING_KEY: string;
  PRICE_SUPPORTER?: string;
  PRICE_VIP?: string;
  PRICE_PREMIUM?: string;
  /** Percent taken off every price, 1–99; empty or 0 for no sale. */
  DISCOUNT?: string;
  API_LIMIT?: RateLimit;
  LINK_LIMIT?: RateLimit;
  BOT_LIMIT?: RateLimit;
}

/** From the lowest to the highest; a higher one includes the lower ones. */
export const TIERS = ["supporter", "vip", "premium"] as const;
export type Tier = (typeof TIERS)[number];

export const isTier = (value: string): value is Tier => (TIERS as readonly string[]).includes(value);
export const rankOf = (tier: Tier) => TIERS.indexOf(tier) + 1;
export const tierOfRank = (rank: number): Tier | null => TIERS[rank - 1] ?? null;

const DEFAULTS: Record<Tier, number> = { supporter: 100, vip: 300, premium: 700 };

export function discount(env: Env): number {
  const off = Number(env.DISCOUNT);
  return Number.isInteger(off) && off > 0 && off < 100 ? off : 0;
}

/** What a tier costs today: its price less the sale. */
export function price(env: Env, tier: Tier): number {
  return Math.max(1, Math.round((fullPrice(env, tier) * (100 - discount(env))) / 100));
}

export function fullPrice(env: Env, tier: Tier): number {
  const set = Number({ supporter: env.PRICE_SUPPORTER, vip: env.PRICE_VIP, premium: env.PRICE_PREMIUM }[tier]);
  return Number.isInteger(set) && set > 0 ? set : DEFAULTS[tier];
}

/** What is paid to go from what one has (0 for nothing) to a tier: the difference of the prices. */
export function cost(env: Env, from: number, to: Tier): number {
  const had = tierOfRank(from);
  return Math.max(1, price(env, to) - (had ? price(env, had) : 0));
}

export function rights(rank: number) {
  return { badge: rank >= 1, title: rank >= 2, gradient: rank >= 3 };
}

export const REFUND_WINDOW = 3 * 24 * 3600 * 1000;
export const CODE_LIFE = 10 * 60 * 1000;

export const admins = (env: Env) =>
  (env.ADMIN_IDS || "").split(",").map((s) => Number(s.trim())).filter((n) => Number.isSafeInteger(n) && n > 0);

export async function allowed(limit: RateLimit | undefined, key: string): Promise<boolean> {
  return limit ? (await limit.limit({ key })).success : true;
}
