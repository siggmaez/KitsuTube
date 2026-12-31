// Makes the pair of keys that signs the API's answers. The private one is a secret (API_SIGNING_KEY);
// the public one goes into the mod and may be shown to anyone.
import { generateKeyPairSync } from "node:crypto";

const { privateKey, publicKey } = generateKeyPairSync("ec", { namedCurve: "P-256" });
console.log("API_SIGNING_KEY (secret):\n" + privateKey.export({ type: "pkcs8", format: "der" }).toString("base64"));
console.log("\nPublic key for the mod:\n" + publicKey.export({ type: "spki", format: "der" }).toString("base64"));
