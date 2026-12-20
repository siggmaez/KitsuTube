/*
 * KitsuTube (GPL-3.0). A tunnel to YouTube's servers through KitsuTube's own relay
 * (server/relay): one WebSocket per connection, carrying the bytes of the app's TLS.
 * The relay only sees encrypted data and only connects to Google's own names.
 */
package cat.kitsune.tube;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

final class Relay {

    static final String HOST = "kitsutube-relay.sonic-nurali.workers.dev";
    private static final String KEY = "17749bff048cf6167af2b7d7d5dd1c27146b11343fa299bf";
    /** The names the relay will connect to (the same list as in server/relay/worker.js). */
    private static final String[] ALLOWED = {"youtube.com", "googlevideo.com", "ytimg.com", "ggpht.com",
            "googleapis.com", "gstatic.com", "google.com", "googleusercontent.com", "youtube-nocookie.com",
            "withyoutube.com"};

    static boolean allowed(String host) {
        for (String d : ALLOWED) {
            if (host.equals(d) || host.endsWith("." + d)) return true;
        }
        return google(host);
    }

    /** Google's own address ranges: the app sometimes asks for a server by number, not by name. */
    private static final String[] RANGES = {"64.233.160.0/19", "66.102.0.0/20", "66.249.64.0/19", "72.14.192.0/18",
            "74.125.0.0/16", "108.177.0.0/17", "142.250.0.0/15", "172.217.0.0/16", "173.194.0.0/16",
            "209.85.128.0/17", "216.58.192.0/19", "216.239.32.0/19", "192.178.0.0/15"};

    static boolean google(String host) {
        if (!host.matches("\\d{1,3}(\\.\\d{1,3}){3}")) return false;
        long ip = 0;
        for (String part : host.split("\\.")) {
            int n = Integer.parseInt(part);
            if (n > 255) return false;
            ip = ip << 8 | n;
        }
        for (String range : RANGES) {
            String[] r = range.split("/");
            long base = 0;
            for (String part : r[0].split("\\.")) base = base << 8 | Integer.parseInt(part);
            long mask = 0xFFFFFFFFL << (32 - Integer.parseInt(r[1])) & 0xFFFFFFFFL;
            if ((ip & mask) == (base & mask)) return true;
        }
        return false;
    }

    private static final SecureRandom RANDOM = new SecureRandom();

    private final Tls tls;
    private final DataInputStream in;
    private final OutputStream out;
    private byte[] left = new byte[0];
    private int leftAt;
    private boolean ended;

    private Relay(Tls tls) {
        this.tls = tls;
        in = new DataInputStream(tls.input());
        out = tls.output();
    }

    /** The way the first TLS flight to the relay went out last time (see Dpi.pieces). */
    private static volatile int way = 1;

    /** Other Cloudflare addresses that serve the relay: some providers cut the ones the name resolves to. */
    static final String[] EXTRA = {"162.159.192.1", "162.159.137.1", "104.16.0.1", "188.114.96.1",
            "172.67.154.22", "104.21.34.32"};
    /** The address that worked last. */
    private static volatile String good;

    /** The last good address, then what the name resolves to, then the others. */
    static List<InetAddress> candidates() throws IOException {
        List<InetAddress> list = new ArrayList<>();
        String first = good;
        if (first != null) list.add(InetAddress.getByName(first));
        for (InetAddress a : Dpi.resolve(HOST)) if (!list.contains(a)) list.add(a);
        for (String x : EXTRA) {
            InetAddress a = InetAddress.getByName(x);
            if (!list.contains(a)) list.add(a);
        }
        return list;
    }

    /** One try of the relay at one address: how many bytes of a file came and how fast, or why not. */
    static String probe(InetAddress address, int bytes) {
        return probe(address, HOST, way, bytes, address.getHostAddress());
    }

    /** The same for any name of the relay and any way of sending the first flight (1 split, 0 whole, -1 none). */
    static String probe(InetAddress address, String name, int how, int bytes, String label) {
        long t = System.currentTimeMillis();
        long got = 0;
        try (Socket plain = new Socket(Proxy.NO_PROXY)) {
            plain.connect(new InetSocketAddress(address, 443), 4000);
            plain.setTcpNoDelay(true);
            plain.setSoTimeout(6000);
            Tls tls = Tls.open(plain, name, how);
            byte[] ask = ("GET /blob?n=" + bytes + " HTTP/1.1\r\nHost: " + name + "\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII);
            tls.write(ask, 0, ask.length);
            byte[] buffer = new byte[16384];
            InputStream in = tls.input();
            for (int n; got < bytes && (n = in.read(buffer)) > 0; ) got += n;
            return label + ": " + got / 1024 + " КБ за " + (System.currentTimeMillis() - t) / 1000.0 + " с";
        } catch (IOException no) {
            return label + ": оборвалось на " + got / 1024 + " КБ через "
                    + (System.currentTimeMillis() - t) / 1000.0 + " с (" + no.getMessage() + ")";
        }
    }

    static Relay open(String host, int port) throws IOException {
        IOException last = new IOException("relay: no address");
        List<InetAddress> addresses = candidates();
        for (int i = 0; i < 6; i++) {
            // the way that worked first, then another, then none at all
            int now = i % 3 == 0 ? way : i % 3 == 1 ? (way == 1 ? 0 : 1) : -1;
            InetAddress address = addresses.get(i % addresses.size());
            Socket plain = new Socket(Proxy.NO_PROXY);
            try {
                plain.connect(new InetSocketAddress(address, 443), 4000);
                plain.setTcpNoDelay(true);
                plain.setSoTimeout(4000);
                Tls tls = Tls.open(plain, HOST, now);
                byte[] key = new byte[16];
                RANDOM.nextBytes(key);
                String t = String.valueOf(System.currentTimeMillis() / 1000);
                String request = "GET /r?h=" + host + "&p=" + port + "&t=" + t + "&s=" + sign(host + "|" + port + "|" + t)
                        + " HTTP/1.1\r\nHost: " + HOST
                        + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: "
                        + Base64.getEncoder().encodeToString(key) + "\r\nSec-WebSocket-Version: 13\r\n\r\n";
                byte[] bytes = request.getBytes(StandardCharsets.US_ASCII);
                tls.write(bytes, 0, bytes.length);
                String head = head(tls.input());
                info = header(head, "X-Colo") + header(head, "Cf-Placement") + header(head, "X-Why");
                if (!head.startsWith("HTTP/1.1 101")) {
                    throw new IOException("relay: " + head.split("\r\n")[0] + info);
                }
                plain.setSoTimeout(0);
                if (now >= 0) way = now;
                good = address.getHostAddress();
                return new Relay(tls);
            } catch (IOException no) {
                plain.close();
                last = no;
            }
        }
        throw last;
    }

    /** Where the relay answered and ran, from its last answer. */
    static volatile String info = "";

    private static String header(String head, String name) {
        for (String line : head.split("\r\n")) {
            if (line.regionMatches(true, 0, name + ":", 0, name.length() + 1)) {
                return " " + name + "=" + line.substring(name.length() + 1).trim();
            }
        }
        return "";
    }

    private static String sign(String text) throws IOException {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(KEY.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            StringBuilder hex = new StringBuilder();
            for (byte b : mac.doFinal(text.getBytes(StandardCharsets.UTF_8))) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (java.security.GeneralSecurityException impossible) {
            throw new IOException(impossible);
        }
    }

    private static String head(InputStream in) throws IOException {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int end = 0;
        while (end != 0x0d0a0d0a) {
            int next = in.read();
            if (next < 0 || head.size() > 8192) throw new IOException("relay: no answer");
            head.write(next);
            end = end << 8 | next;
        }
        return new String(head.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    /** One binary message per call, masked as a client has to. */
    synchronized void send(byte[] data, int from, int length) throws IOException {
        for (int at = 0; at < length || length == 0; ) {
            int n = Math.min(16384, length - at);
            byte[] frame = new byte[n + 8];
            frame[0] = (byte) 0x82;
            int head = 2;
            if (n < 126) {
                frame[1] = (byte) (0x80 | n);
            } else {
                frame[1] = (byte) (0x80 | 126);
                frame[2] = (byte) (n >> 8);
                frame[3] = (byte) n;
                head = 4;
            }
            byte[] mask = new byte[4];
            RANDOM.nextBytes(mask);
            System.arraycopy(mask, 0, frame, head, 4);
            for (int i = 0; i < n; i++) frame[head + 4 + i] = (byte) (data[from + at + i] ^ mask[i & 3]);
            out.write(frame, 0, head + 4 + n);
            at += n;
            if (length == 0) break;
        }
        out.flush();
    }

    /** The next bytes the server sent, or -1 at the end. */
    int read(byte[] into) throws IOException {
        while (leftAt >= left.length) {
            if (ended) return -1;
            int b0 = in.read();
            if (b0 < 0) return -1;
            int opcode = b0 & 0x0f;
            int size = in.readUnsignedByte() & 0x7f;
            if (size == 126) size = in.readUnsignedShort();
            else if (size == 127) size = (int) in.readLong();
            byte[] payload = new byte[size];
            in.readFully(payload);
            if (opcode == 8) {
                ended = true;
                return -1;
            }
            if (opcode == 9) {
                synchronized (this) {
                    out.write(new byte[]{(byte) 0x8a, (byte) 0x80, 0, 0, 0, 0});
                    out.flush();
                }
                continue;
            }
            if (opcode == 1 || opcode == 2 || opcode == 0) {
                left = payload;
                leftAt = 0;
            }
        }
        int n = Math.min(into.length, left.length - leftAt);
        System.arraycopy(left, leftAt, into, 0, n);
        leftAt += n;
        return n;
    }

    void close() {
        tls.close();
    }
}
