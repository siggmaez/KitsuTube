// KitsuTube relay: a WebSocket in, a TCP connection to YouTube's own servers out.
// The app talks TLS to Google through it, so this sees only encrypted bytes.
// It will not connect anywhere else: only the names below, only ports 443 and 80.
import { connect } from 'cloudflare:sockets';

const ALLOWED = ['youtube.com', 'googlevideo.com', 'ytimg.com', 'ggpht.com', 'googleapis.com',
  'gstatic.com', 'google.com', 'googleusercontent.com', 'youtube-nocookie.com', 'withyoutube.com'];

// Only the app knows how to sign a request: (host, port, time) with the key set as the RELAY_KEY secret.
// The key ships inside the app, so this keeps out scripts and generic proxy clients, not a determined person.
async function signed(env, host, port, t, s) {
  if (!env.RELAY_KEY || !/^\d{10}$/.test(t) || Math.abs(Date.now() / 1000 - Number(t)) > 120) return false;
  const key = await crypto.subtle.importKey('raw', new TextEncoder().encode(env.RELAY_KEY),
    { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  const mac = new Uint8Array(await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(`${host}|${port}|${t}`)));
  const hex = Array.from(mac, (b) => b.toString(16).padStart(2, '0')).join('');
  let diff = hex.length ^ s.length;
  for (let i = 0; i < hex.length; i++) diff |= hex.charCodeAt(i) ^ (s.charCodeAt(i) || 0);
  return diff === 0;
}

// Google's own address ranges: the app sometimes asks for a server by number, not by name.
const RANGES = ['64.233.160.0/19', '66.102.0.0/20', '66.249.64.0/19', '72.14.192.0/18', '74.125.0.0/16',
  '108.177.0.0/17', '142.250.0.0/15', '172.217.0.0/16', '173.194.0.0/16', '209.85.128.0/17', '216.58.192.0/19',
  '216.239.32.0/19', '192.178.0.0/15'];

function googleNumber(host) {
  if (!/^\d{1,3}(\.\d{1,3}){3}$/.test(host)) return false;
  const p = host.split('.').map(Number);
  if (p.some((n) => n > 255)) return false;
  const ip = ((p[0] << 24) | (p[1] << 16) | (p[2] << 8) | p[3]) >>> 0;
  return RANGES.some((r) => {
    const [b, len] = r.split('/');
    const q = b.split('.').map(Number);
    const base = ((q[0] << 24) | (q[1] << 16) | (q[2] << 8) | q[3]) >>> 0;
    const mask = (0xffffffff << (32 - Number(len))) >>> 0;
    return ((ip & mask) >>> 0) === ((base & mask) >>> 0);
  });
}

function allowed(host) {
  return /^[a-z0-9.-]{3,253}$/.test(host) &&
    (ALLOWED.some((d) => host === d || host.endsWith('.' + d)) || googleNumber(host));
}

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    if (url.pathname === '/') return new Response('KitsuTube relay');
    if (url.pathname === '/blob') {
      // a file of n bytes (at most 1 MB), for the access check in the app
      const n = Math.min(Math.max(Number(url.searchParams.get('n')) || 0, 1), 1048576);
      return new Response(new Uint8Array(n), { headers: { 'Content-Type': 'application/octet-stream', 'Cache-Control': 'no-store' } });
    }
    if (url.pathname !== '/r' || req.headers.get('Upgrade') !== 'websocket') {
      return new Response('not found', { status: 404 });
    }
    const host = (url.searchParams.get('h') || '').toLowerCase();
    const port = Number(url.searchParams.get('p') || 443);
    if (!allowed(host) || (port !== 443 && port !== 80)) return new Response('refused', { status: 403 });

    if (!(await signed(env, host, port, url.searchParams.get('t') || '', url.searchParams.get('s') || ''))) {
      return new Response('refused', { status: 403 });
    }

    const pair = new WebSocketPair();
    const [client, ws] = Object.values(pair);
    ws.accept();
    const colo = (req.cf && req.cf.colo) || '?';
    let sock;
    try {
      sock = connect({ hostname: host, port });
      // answer only once the connection to Google is really open, so a failure is visible to the app
      await Promise.race([sock.opened, new Promise((_, no) => setTimeout(() => no(new Error('timeout')), 6000))]);
    } catch (e) {
      return new Response('unreachable', { status: 502, headers: { 'X-Colo': colo, 'X-Why': String(e && e.message || e).slice(0, 80) } });
    }
    const out = sock.writable.getWriter();
    const end = () => {
      try { ws.close(1000, 'done'); } catch (e) { /* already closed */ }
      try { sock.close(); } catch (e) { /* already closed */ }
    };
    ws.addEventListener('message', (m) => {
      const data = typeof m.data === 'string' ? new TextEncoder().encode(m.data) : new Uint8Array(m.data);
      out.write(data).catch(end);
    });
    ws.addEventListener('close', end);
    ws.addEventListener('error', end);
    sock.readable.pipeTo(new WritableStream({
      write(chunk) { ws.send(chunk); },
      close: end,
      abort: end,
    })).catch(end);
    return new Response(null, { status: 101, webSocket: client, headers: { 'X-Colo': colo } });
  },
};
