const keys = new Map<string, Promise<CryptoKey>>();

const bytes = (base64: string) => Uint8Array.from(atob(base64), (c) => c.charCodeAt(0));

/** WebCrypto gives r and s side by side; Java on Android wants them in DER. */
export function der(raw: Uint8Array): Uint8Array {
  const part = (p: Uint8Array) => {
    let i = 0;
    while (i < p.length - 1 && p[i] === 0) i++;
    const v = Array.from(p.slice(i));
    if (v[0]! & 0x80) v.unshift(0);
    return [0x02, v.length, ...v];
  };
  const body = [...part(raw.slice(0, 32)), ...part(raw.slice(32))];
  return new Uint8Array([0x30, body.length, ...body]);
}

export async function sign(privateKey: string, text: string): Promise<string> {
  let key = keys.get(privateKey);
  if (!key) {
    key = crypto.subtle.importKey("pkcs8", bytes(privateKey.trim()), { name: "ECDSA", namedCurve: "P-256" }, false, ["sign"]);
    keys.set(privateKey, key);
  }
  const raw = await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, await key, new TextEncoder().encode(text));
  return btoa(String.fromCharCode(...der(new Uint8Array(raw))));
}
