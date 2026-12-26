/*
 * KitsuTube (GPL-3.0). Getting to YouTube past a filter: names looked up over
 * HTTPS, and the first TLS message sent so that a filter does not recognise it.
 *
 * Nothing of Android here, so that it can be run and tried on a computer:
 *     java mod/cat/kitsune/tube/Dpi.java           (a proxy on 127.0.0.1:18322)
 */
package cat.kitsune.tube;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Dpi {

    static final String[] WAYS = {"две TLS-записи", "два TCP-пакета", "три TLS-записи", "первый байт отдельно"};
    private static final int DIRECT = -1;

    /** DNS over HTTPS by address, so that no name has to be looked up to reach them. */
    private static final String[] RESOLVERS = {
            "https://8.8.8.8/resolve", "https://1.1.1.1/dns-query", "https://8.8.4.4/resolve",
            "https://1.0.0.1/dns-query", "https://9.9.9.9:5053/dns-query", "https://94.140.14.14/resolve"};
    private static final Pattern ADDRESS = Pattern.compile("\"data\"\\s*:\\s*\"(\\d{1,3}(?:\\.\\d{1,3}){3})\"");

    /** Connections that went through the proxy since it started. */
    static final AtomicInteger served = new AtomicInteger();

    private static final Map<String, Found> names = new ConcurrentHashMap<>();
    /** The way that worked last, by site. */
    private static final Map<String, Integer> worked = new ConcurrentHashMap<>();
    private static volatile int resolver;
    /** Only through the relay / the relay first, the ways of splitting when it does not answer. */
    static volatile boolean relayOnly, relayFallback;
    private static volatile long relayDown;
    /** Called once a run, when a site of Google's has not opened for a minute by any way we have. */
    static volatile Runnable stuck;
    private static final Map<String, ByeDpiPlan.Stuck> stuckSites = new ConcurrentHashMap<>();
    private static volatile boolean stuckSaid;

    private static void good(String host) {
        ByeDpiPlan.Stuck one = stuckSites.get(site(host));
        if (one != null) one.ok();
    }

    private static void bad(String host) {
        if (!Relay.allowed(host.toLowerCase())) return;
        if (!stuckSites.computeIfAbsent(site(host), k -> new ByeDpiPlan.Stuck()).failed(System.currentTimeMillis())) return;
        Runnable say = stuck;
        if (say == null || stuckSaid) return;
        stuckSaid = true;
        log(site(host) + " не открывается уже минуту");
        say.run();
    }

    /** Nothing was done about it (no network at all, say): it may be said again. */
    static void notStuck() {
        stuckSites.clear();
        stuckSaid = false;
    }
    private static final java.util.ArrayDeque<String> events = new java.util.ArrayDeque<>();
    private static final long STARTED = System.currentTimeMillis();

    /** The last few things that happened, for the access report. */
    static void log(String line) {
        synchronized (events) {
            events.addLast(String.format("%4d c  %s", (System.currentTimeMillis() - STARTED) / 1000, line));
            while (events.size() > 80) events.removeFirst();
        }
    }

    /** The same lines, for the "Логи" page. */
    static String journal() {
        return events().trim();
    }

    private static String events() {
        synchronized (events) {
            return events.isEmpty() ? "  пока ничего" : "  " + String.join("\n  ", events);
        }
    }
    /** When no way of splitting got through to a site, by site. */
    private static final Map<String, Long> blocked = new ConcurrentHashMap<>();
    private static ServerSocket server;
    private static ExecutorService pool;

    private static final class Found {
        final InetAddress[] addresses;
        final long until = System.currentTimeMillis() + 300_000;

        Found(InetAddress[] addresses) {
            this.addresses = addresses;
        }
    }

    private Dpi() {
    }

    // --------------------------------------------------------------- names

    static InetAddress[] resolve(String host) throws IOException {
        if (host.equals("localhost") || host.matches("[0-9.]+") || host.indexOf(':') >= 0) {
            return InetAddress.getAllByName(host);
        }
        Found found = names.get(host);
        if (found != null && found.until > System.currentTimeMillis()) return found.addresses;
        InetAddress[] addresses = overHttps(host);
        // no resolver answered: the phone's own DNS is better than nothing
        if (addresses == null) addresses = InetAddress.getAllByName(host);
        names.put(host, new Found(addresses));
        return addresses;
    }

    private static InetAddress[] overHttps(String host) {
        int first = resolver;
        for (int i = 0; i < 3; i++) {
            int at = (first + i) % RESOLVERS.length;
            try {
                HttpURLConnection link = (HttpURLConnection) new URL(RESOLVERS[at] + "?name=" + host + "&type=A")
                        .openConnection(Proxy.NO_PROXY);
                link.setRequestProperty("Accept", "application/dns-json");
                link.setConnectTimeout(3000);
                link.setReadTimeout(3000);
                String answer;
                try (InputStream in = link.getInputStream()) {
                    answer = new String(all(in), StandardCharsets.UTF_8);
                }
                List<InetAddress> out = new ArrayList<>();
                for (Matcher m = ADDRESS.matcher(answer); m.find() && out.size() < 4; ) {
                    out.add(InetAddress.getByName(m.group(1)));
                }
                if (out.isEmpty()) continue;
                resolver = at;
                return out.toArray(new InetAddress[0]);
            } catch (IOException unreachable) {
                resolver = (at + 1) % RESOLVERS.length;
            }
        }
        return null;
    }

    private static byte[] all(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        for (int n; (n = in.read(buffer)) > 0 && out.size() < 65536; ) out.write(buffer, 0, n);
        return out.toByteArray();
    }

    // ------------------------------------------------------ the first message

    /** The middle of the server name in a ClientHello, or 1 when it has none. */
    static int cut(byte[] b) {
        try {
            int at = 38;                                   // type, length, version, random
            at += 1 + (b[at] & 0xff);                      // session id
            at += 2 + ((b[at] & 0xff) << 8 | b[at + 1] & 0xff);   // cipher suites
            at += 1 + (b[at] & 0xff);                      // compression
            at += 2;                                       // length of the extensions
            while (at + 4 <= b.length) {
                int type = (b[at] & 0xff) << 8 | b[at + 1] & 0xff;
                int size = (b[at + 2] & 0xff) << 8 | b[at + 3] & 0xff;
                if (type == 0) {
                    int name = (b[at + 7] & 0xff) << 8 | b[at + 8] & 0xff;
                    int middle = at + 9 + name / 2;
                    return middle > 0 && middle < b.length ? middle : 1;
                }
                at += 4 + size;
            }
        } catch (ArrayIndexOutOfBoundsException unusual) {
            // cut at the start instead
        }
        return 1;
    }

    /** The pieces a first TLS record (5 bytes of header, then the body) is sent as, one packet each. */
    static byte[][] pieces(byte[] record, int way) {
        if (way == DIRECT || record.length < 8 || record[0] != 0x16) return new byte[][]{record};
        byte[] body = Arrays.copyOfRange(record, 5, record.length);
        int middle = cut(body);
        switch (way) {
            case 0:
                return new byte[][]{frame(record, body, 0, middle), frame(record, body, middle, body.length)};
            case 1:
                return new byte[][]{Arrays.copyOfRange(record, 0, 5 + middle),
                        Arrays.copyOfRange(record, 5 + middle, record.length)};
            case 2:
                int early = Math.max(1, Math.min(middle - 1, 3));
                if (middle <= early) return pieces(record, 0);
                return new byte[][]{frame(record, body, 0, early), frame(record, body, early, middle),
                        frame(record, body, middle, body.length)};
            default:
                return new byte[][]{Arrays.copyOfRange(record, 0, 1), Arrays.copyOfRange(record, 1, 5 + middle),
                        Arrays.copyOfRange(record, 5 + middle, record.length)};
        }
    }

    private static byte[] frame(byte[] header, byte[] body, int from, int to) {
        byte[] out = new byte[5 + to - from];
        System.arraycopy(header, 0, out, 0, 3);
        out[3] = (byte) ((to - from) >> 8);
        out[4] = (byte) (to - from);
        System.arraycopy(body, from, out, 5, to - from);
        return out;
    }

    // --------------------------------------------------------------- dialling

    /** A connection on which the server has answered, and what it has said so far. */
    private static final class Answered {
        Socket socket;
        byte[] said;
    }

    private static Socket open(String host, int port) throws IOException {
        return open(host, port, 0);
    }

    /** From the {@code offset}th address on, so that a retry does not hit the same one. */
    private static Socket open(String host, int port, int offset) throws IOException {
        IOException last = new IOException("no address for " + host);
        InetAddress[] all = resolve(host);
        for (int k = 0; k < all.length; k++) {
            InetAddress address = all[(k + offset) % all.length];
            Socket socket = new Socket(Proxy.NO_PROXY);
            try {
                socket.connect(new InetSocketAddress(address, port), 4000);
                socket.setTcpNoDelay(true);
                return socket;
            } catch (IOException no) {
                socket.close();
                last = no;
            }
        }
        throw last;
    }

    /** Send the hello one way and wait for the server's handshake. */
    private static Answered attempt(String host, int port, byte[] hello, int way, int wait, int offset)
            throws IOException {
        Socket socket = open(host, port, offset);
        try {
            OutputStream out = socket.getOutputStream();
            for (byte[] piece : pieces(hello, way)) {
                out.write(piece);
                out.flush();
                pause(12);
            }
            socket.setSoTimeout(wait);
            byte[] buffer = new byte[16384];
            int n = socket.getInputStream().read(buffer);
            // 0x16 is a handshake; silence, a reset or an alert means this way did not get through
            if (n <= 0 || buffer[0] != 0x16) throw new IOException("no handshake");
            socket.setSoTimeout(0);
            Answered answered = new Answered();
            answered.socket = socket;
            answered.said = Arrays.copyOf(buffer, n);
            return answered;
        } catch (IOException failed) {
            socket.close();
            throw failed;
        }
    }

    static void pause(int ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt();
        }
    }

    private static String site(String host) {
        int dot = host.lastIndexOf('.', host.lastIndexOf('.') - 1);
        return dot < 0 ? host : host.substring(dot + 1);
    }

    /** Try the way that worked last, then the others. */
    private static Answered dial(String host, int port, byte[] hello) throws IOException {
        String site = site(host);
        int start = worked.getOrDefault(site, 1);
        IOException last = null;
        for (int i = 0; i < WAYS.length; i++) {
            int way = (start + i) % WAYS.length;
            try {
                Answered answered = attempt(host, port, hello, way, 3500, i);
                worked.put(site, way);
                return answered;
            } catch (IOException failed) {
                last = failed;
                // the address itself may be the problem: look it up again
                names.remove(host);
            }
        }
        blocked.put(site, System.currentTimeMillis());
        log("ни один способ не прошёл к " + host + ": " + last);
        throw last;
    }

    // ------------------------------------------------------------- the check

    /** What happens on the way to each of YouTube's servers, stage by stage. Takes up to about 40 s. */
    static String check() {
        String[] hosts = {"www.youtube.com", "youtubei.googleapis.com", "redirector.googlevideo.com", "i.ytimg.com"};
        ExecutorService run = Executors.newFixedThreadPool(hosts.length);
        List<java.util.concurrent.Future<String>> parts = new ArrayList<>();
        final StringBuffer[] seen = new StringBuffer[hosts.length];
        for (int i = 0; i < hosts.length; i++) {
            final String host = hosts[i];
            final StringBuffer sb = seen[i] = new StringBuffer(host).append('\n');
            parts.add(run.submit(() -> checkHost(host, sb)));
        }
        StringBuilder report = new StringBuilder("Состояние: только через сервер=" + relayOnly + ", сервер как запасной="
                + relayFallback + ", сервер недоступен " + (relayDown == 0 ? "не было" : (System.currentTimeMillis() - relayDown) / 1000 + " с назад")
                + ", соединений через обход " + served.get() + "\n\nСервер KitsuTube\n");
        long t = System.currentTimeMillis();
        report.append("  пять соединений подряд:");
        for (int i = 0; i < 5; i++) {
            t = System.currentTimeMillis();
            try {
                Relay.open("www.youtube.com", 443).close();
                report.append(' ').append(System.currentTimeMillis() - t).append(" мс");
            } catch (IOException no) {
                report.append(" ошибка(").append(no.getMessage()).append(", ").append(System.currentTimeMillis() - t).append(" мс)");
            }
        }
        report.append('\n');
        if (!Relay.info.isEmpty()) report.append(" ").append(Relay.info).append('\n');
        report.append(throughRelay()).append('\n');
        report.append(addresses()).append('\n');
        report.append(names()).append('\n');
        report.append(download("Cloudflare, имя speed.cloudflare.com",
                "https://speed.cloudflare.com/__down?bytes=300000")).append('\n');
        report.append(download("Cloudflare, имя workers.dev",
                "https://" + Relay.HOST + "/blob?n=300000")).append('\n');
        for (int i = 0; i < hosts.length; i++) {
            try {
                report.append(parts.get(i).get(110, java.util.concurrent.TimeUnit.SECONDS));
            } catch (java.util.concurrent.TimeoutException late) {
                report.append(seen[i]).append("  … не закончилось за 110 с, дальше нет сведений\n");
            } catch (Exception broken) {
                report.append(seen[i]).append("  … сбой проверки: ").append(broken).append('\n');
            }
        }
        run.shutdownNow();
        return report.append("\nПоследние события\n").append(events()).toString().trim();
    }

    /** The relay tried at every address it can use, a hundred kilobytes each, at the same time. */
    private static String addresses() {
        StringBuilder r = new StringBuilder("Адреса сервера KitsuTube (по 100 КБ с каждого)\n");
        try {
            List<java.net.InetAddress> list = Relay.candidates();
            ExecutorService pool = Executors.newFixedThreadPool(list.size());
            List<java.util.concurrent.Future<String>> answers = new ArrayList<>();
            for (java.net.InetAddress a : list) answers.add(pool.submit(() -> Relay.probe(a, 100000)));
            for (java.util.concurrent.Future<String> answer : answers) {
                try {
                    r.append("  ").append(answer.get(20, java.util.concurrent.TimeUnit.SECONDS)).append('\n');
                } catch (Exception late) {
                    r.append("  не закончилось за 20 с\n");
                }
            }
            pool.shutdownNow();
        } catch (IOException broken) {
            r.append("  ").append(broken).append('\n');
        }
        return r.toString();
    }

    /** Three names of the same relay, each with every way of the first TLS flight and with the system's own TLS. */
    private static String names() {
        String[] names = {Relay.HOST, "lumen-assets.sonic-nurali.workers.dev", "pixelcache.sonic-nurali.workers.dev"};
        String[] ways = {"разбито", "целиком", "без хитростей"};
        int[] how = {1, 0, -1};
        StringBuilder r = new StringBuilder("Имена сервера и способы рукопожатия (по 100 КБ)\n");
        ExecutorService pool = Executors.newFixedThreadPool(12);
        List<String> labels = new ArrayList<>();
        List<java.util.concurrent.Future<String>> answers = new ArrayList<>();
        for (String name : names) {
            for (int i = 0; i < how.length; i++) {
                final String n = name;
                final int h = how[i];
                final String label = name.split("\\.")[0] + ", " + ways[i];
                labels.add(label);
                answers.add(pool.submit(() -> Relay.probe(Dpi.resolve(n)[0], n, h, 100000, label)));
            }
            labels.add(name.split("\\.")[0] + ", как в обычном приложении");
            answers.add(pool.submit(() -> download("", "https://" + name + "/blob?n=100000").trim()
                    .replace("\n", " ").replace("  ", " ")));
        }
        for (int i = 0; i < answers.size(); i++) {
            try {
                String a = answers.get(i).get(25, java.util.concurrent.TimeUnit.SECONDS);
                r.append("  ").append(a.startsWith(labels.get(i)) ? a : labels.get(i) + ": " + a).append('\n');
            } catch (Exception late) {
                r.append("  ").append(labels.get(i)).append(": не закончилось за 25 с\n");
            }
        }
        pool.shutdownNow();
        return r.toString();
    }

    /** A plain download without any bypass, to tell a blocked name from a blocked address. */
    private static String download(String what, String address) {
        long t = System.currentTimeMillis();
        long got = 0;
        try {
            HttpURLConnection link = (HttpURLConnection) new URL(address).openConnection(Proxy.NO_PROXY);
            link.setConnectTimeout(8000);
            link.setReadTimeout(8000);
            try (InputStream in = link.getInputStream()) {
                byte[] buffer = new byte[16384];
                for (int n; (n = in.read(buffer)) > 0; ) got += n;
            }
            return what + "\n  получено " + got / 1024 + " КБ за " + (System.currentTimeMillis() - t) / 1000.0 + " с\n";
        } catch (IOException broken) {
            return what + "\n  оборвалось на " + got / 1024 + " КБ через " + (System.currentTimeMillis() - t) / 1000.0
                    + " с: " + broken + "\n";
        }
    }

    /** Downloads a file of about a megabyte through the relay and says how far it got. */
    private static String throughRelay() {
        StringBuilder r = new StringBuilder("Скачивание через сервер KitsuTube\n");
        long t = System.currentTimeMillis();
        long got = 0;
        try {
            int port = listenRelay();
            HttpURLConnection link = (HttpURLConnection) new URL("https://redirector.googlevideo.com/report_mapping")
                    .openConnection(new Proxy(Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", port)));
            link.setConnectTimeout(15000);
            link.setReadTimeout(10000);
            try (InputStream in = link.getInputStream()) {
                byte[] buffer = new byte[16384];
                for (int n; (n = in.read(buffer)) > 0; ) got += n;
            }
            r.append("  получено ").append(got / 1024).append(" КБ за ")
                    .append((System.currentTimeMillis() - t) / 1000.0).append(" с\n");
        } catch (IOException broken) {
            r.append("  оборвалось на ").append(got / 1024).append(" КБ через ")
                    .append((System.currentTimeMillis() - t) / 1000.0).append(" с: ").append(broken).append('\n');
        }
        return r.toString();
    }

    private static String checkHost(String host, StringBuffer r) {
        InetAddress[] system = null;
        long t = System.currentTimeMillis();
        try {
            system = InetAddress.getAllByName(host);
            r.append("  DNS телефона: ").append(system[0].getHostAddress());
        } catch (IOException no) {
            r.append("  DNS телефона: нет ответа");
        }
        r.append(" (").append(System.currentTimeMillis() - t).append(" мс)\n");
        t = System.currentTimeMillis();
        InetAddress[] doh = overHttps(host);
        r.append("  DNS по HTTPS: ").append(doh == null ? "нет ответа" : doh[0].getHostAddress())
                .append(" (").append(System.currentTimeMillis() - t).append(" мс)\n");
        InetAddress at = doh != null ? doh[0] : system != null ? system[0] : null;
        if (at == null) return r.append("  адреса нет, дальше проверять нечем\n").toString();
        t = System.currentTimeMillis();
        try (Socket plain = new Socket(Proxy.NO_PROXY)) {
            plain.connect(new InetSocketAddress(at, 443), 4000);
            r.append("  соединение с ").append(at.getHostAddress()).append(": есть (")
                    .append(System.currentTimeMillis() - t).append(" мс)\n");
        } catch (IOException no) {
            return r.append("  соединение с ").append(at.getHostAddress()).append(": нет, адрес закрыт\n").toString();
        }
        try {
            byte[] hello = helloFor(host);
            for (int way = DIRECT; way < WAYS.length; way++) {
                String name = way == DIRECT ? "без обхода" : WAYS[way];
                try (Socket sock = new Socket(Proxy.NO_PROXY)) {
                    sock.connect(new InetSocketAddress(at, 443), 4000);
                    OutputStream out = sock.getOutputStream();
                    for (byte[] piece : pieces(hello, way)) {
                        out.write(piece);
                        out.flush();
                        pause(12);
                    }
                    sock.setSoTimeout(4000);
                    int first = sock.getInputStream().read();
                    r.append("  ").append(name).append(first == 0x16 ? ": проходит\n" : ": сброс\n");
                } catch (java.net.SocketTimeoutException silent) {
                    r.append("  ").append(name).append(": тишина\n");
                } catch (IOException no) {
                    r.append("  ").append(name).append(": обрыв\n");
                }
            }
        } catch (IOException broken) {
            r.append("  ").append(broken.getMessage()).append('\n');
        }
        requests(host, r);
        return r.toString();
    }

    /** Whole HTTPS requests, as the app makes them, by every route, three times each. */
    private static void requests(String host, StringBuffer r) {
        r.append("  запросы https://").append(host).append("/generate_204 (код любой, главное что ответ пришёл):\n");
        int relayPort, appPort;
        try {
            relayPort = listenRelay();
            appPort = listen(0);
        } catch (IOException no) {
            r.append("    локальный вход не запустился: ").append(no).append('\n');
            return;
        }
        String[] names = {"через сервер KitsuTube", "как сейчас в приложении", "напрямую"};
        int[] ports = {relayPort, appPort, -1};
        for (int k = 0; k < names.length; k++) {
            r.append("    ").append(names[k]).append(':');
            for (int i = 0; i < 3; i++) r.append(i == 0 ? " " : "; ").append(request(host, ports[k]));
            r.append('\n');
        }
    }

    private static String request(String host, int port) {
        long t = System.currentTimeMillis();
        java.util.concurrent.Future<String> one = pool.submit(() -> requestNow(host, port));
        try {
            return one.get(12, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException stuck) {
            one.cancel(true);
            return "завис больше 12 с";
        } catch (Exception broken) {
            return "сбой " + broken + " за " + (System.currentTimeMillis() - t) + " мс";
        }
    }

    private static String requestNow(String host, int port) {
        long t = System.currentTimeMillis();
        try {
            HttpURLConnection link = (HttpURLConnection) new URL("https://" + host + "/generate_204").openConnection(
                    port < 0 ? Proxy.NO_PROXY : new Proxy(Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", port)));
            link.setInstanceFollowRedirects(false);
            link.setConnectTimeout(8000);
            link.setReadTimeout(8000);
            link.setRequestProperty("Connection", "close");
            int code = link.getResponseCode();
            try (InputStream in = code >= 400 ? link.getErrorStream() : link.getInputStream()) {
                if (in != null) all(in);
            } catch (IOException ignored) {
                // the code is what counts
            }
            return code + " за " + (System.currentTimeMillis() - t) + " мс";
        } catch (IOException broken) {
            return "ошибка " + broken.getClass().getSimpleName() + " за " + (System.currentTimeMillis() - t) + " мс";
        }
    }

    /** A real ClientHello for a name, as the platform would send it. */
    private static byte[] helloFor(String host) throws IOException {
        try {
            javax.net.ssl.SSLEngine engine = javax.net.ssl.SSLContext.getDefault().createSSLEngine(host, 443);
            engine.setUseClientMode(true);
            javax.net.ssl.SSLParameters parameters = engine.getSSLParameters();
            parameters.setServerNames(java.util.Collections.singletonList(new javax.net.ssl.SNIHostName(host)));
            engine.setSSLParameters(parameters);
            java.nio.ByteBuffer out = java.nio.ByteBuffer.allocate(engine.getSession().getPacketBufferSize());
            engine.wrap(java.nio.ByteBuffer.allocate(0), out);
            return Arrays.copyOf(out.array(), out.position());
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IOException(impossible);
        }
    }

    // --------------------------------------------------------------- the proxy

    private static ServerSocket forced;

    /** A second local door that always goes through the relay, for the check. */
    private static synchronized int listenRelay() throws IOException {
        if (forced == null) {
            ServerSocket opened = new ServerSocket(0, 16, InetAddress.getByAddress(new byte[]{127, 0, 0, 1}));
            forced = opened;
            listen(0);
            pool.execute(() -> {
                while (!opened.isClosed()) {
                    try {
                        Socket client = opened.accept();
                        pool.execute(() -> serve(client, true));
                    } catch (IOException closed) {
                        return;
                    }
                }
            });
        }
        return forced.getLocalPort();
    }

    static synchronized int listen(int port) throws IOException {
        if (server == null) {
            ServerSocket opened = new ServerSocket(port, 64, InetAddress.getByAddress(new byte[]{127, 0, 0, 1}));
            server = opened;
            pool = Executors.newCachedThreadPool(work -> {
                Thread thread = new Thread(work, "kitsutube-route");
                thread.setDaemon(true);
                return thread;
            });
            pool.execute(() -> {
                while (!opened.isClosed()) {
                    try {
                        Socket client = opened.accept();
                        pool.execute(() -> serve(client, false));
                    } catch (IOException closed) {
                        return;
                    }
                }
            });
        }
        return server.getLocalPort();
    }

    private static void serve(Socket client, boolean viaRelay) {
        Socket far = null;
        long opened = 0;
        // set once the app has said its first words: a connection it merely dropped is no failure
        String asked = null;
        try (Socket near = client) {
            near.setTcpNoDelay(true);
            InputStream from = near.getInputStream();
            String head = head(from);
            String[] first = head.substring(0, head.indexOf('\r')).split(" ");
            if (first.length != 3) return;
            if (first[0].equals("CONNECT")) {
                int colon = first[1].lastIndexOf(':');
                String host = first[1].substring(0, colon).replace("[", "").replace("]", "");
                int port = Integer.parseInt(first[1].substring(colon + 1));
                near.getOutputStream().write("HTTP/1.1 200 Connection established\r\n\r\n"
                        .getBytes(StandardCharsets.US_ASCII));
                long now = System.currentTimeMillis();
                boolean splitFailed = now - blocked.getOrDefault(site(host), 0L) < 120_000;
                boolean relayLive = now - relayDown > 60_000;
                boolean google = Relay.allowed(host.toLowerCase());
                if (host.matches("[0-9.]+") || !google || host.contains("googlevideo")) {
                    log("запрос " + host + ":" + port + (google ? ", через сервер" : ", НЕ через сервер (не Google)"));
                }
                if (google && (viaRelay || relayOnly || relayFallback && splitFailed && relayLive)) {
                    long opening0 = System.currentTimeMillis();
                    // with the server as the only way, not reaching it is the failure itself
                    if (relayOnly && !viaRelay) asked = host;
                    Relay relay = openRelay(host, port, viaRelay || relayOnly);
                    if (relay != null) {
                        opened = System.currentTimeMillis() - opening0;
                        // the app speaks first: keep its first message, so a relay that stays silent can be redone
                        byte[] opening = port == 443 ? record(from) : null;
                        // from here the tunnel says itself how it went
                        asked = null;
                        if (opening != null && opening.length > 5 && opening[0] == 0x16) {
                            tunnel(near, from, relay, opening, host, true, port, opened);
                        } else {
                            tunnel(near, from, relay, opening, host, false, port, opened);
                        }
                        return;
                    }
                }
                byte[] hello = port == 443 ? record(from) : null;
                if (hello != null && !viaRelay) asked = host;
                if (hello != null && hello.length > 5 && hello[0] == 0x16) {
                    Answered answered;
                    try {
                        answered = dial(host, port, hello);
                    } catch (IOException none) {
                        Relay relay = relayFallback && relayLive && google ? openRelay(host, port, false) : null;
                        if (relay == null) throw none;
                        asked = null;
                        tunnel(near, from, relay, hello, host, false, port, 0);
                        return;
                    }
                    far = answered.socket;
                    good(host);
                    near.getOutputStream().write(answered.said);
                } else {
                    far = open(host, port);
                    if (hello != null) far.getOutputStream().write(hello);
                }
            } else {
                URI to = URI.create(first[1]);
                far = open(to.getHost(), to.getPort() < 0 ? 80 : to.getPort());
                String path = (to.getRawPath() == null || to.getRawPath().isEmpty() ? "/" : to.getRawPath())
                        + (to.getRawQuery() == null ? "" : "?" + to.getRawQuery());
                far.getOutputStream().write((first[0] + " " + path + " " + first[2]
                        + head.substring(head.indexOf('\r'))).getBytes(StandardCharsets.ISO_8859_1));
            }
            served.incrementAndGet();
            Socket other = far;
            pool.execute(() -> pipe(other, near));
            pipe(near, far);
        } catch (Exception gone) {
            // a connection that did not work out: the app retries on its own
            if (asked != null && far == null) bad(asked);
        } finally {
            if (far != null) {
                try {
                    far.close();
                } catch (IOException ignored) {
                    // going away anyway
                }
            }
        }
    }

    private static Relay openRelay(String host, int port, boolean must) throws IOException {
        try {
            return Relay.open(host, port);
        } catch (IOException none) {
            relayDown = System.currentTimeMillis();
            log("сервер KitsuTube для " + host + ": " + none);
            if (must) throw none;
            return null;
        }
    }

    private static final int SILENT_MS = 2500;

    /**
     * Sends the first message and waits for the relay's first answer. When none comes (the way back to the
     * phone sometimes swallows it), the connection is made anew, up to twice; the app would give up by itself.
     */
    private static Relay answered(Relay relay, byte[] first, String host, int port, byte[][] got) throws IOException {
        for (int attempt = 0; ; attempt++) {
            final Relay now = relay;
            relay.send(first, 0, first.length);
            java.util.concurrent.Future<byte[]> answer = pool.submit(() -> {
                byte[] buffer = new byte[16384];
                int n = now.read(buffer);
                return n <= 0 ? new byte[0] : Arrays.copyOf(buffer, n);
            });
            try {
                got[0] = answer.get(SILENT_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
                return relay;
            } catch (java.util.concurrent.TimeoutException silent) {
                answer.cancel(true);
                relay.close();
                log("сервер KitsuTube для " + host + ": тишина " + SILENT_MS + " мс, соединяюсь заново");
                if (attempt >= 2) throw new IOException("relay: silent");
                relay = Relay.open(host, port);
            } catch (InterruptedException | java.util.concurrent.ExecutionException broken) {
                relay.close();
                throw new IOException("relay: " + broken);
            }
        }
    }

    private static void tunnel(Socket near, InputStream from, Relay relay, byte[] first, String host, boolean redo,
                               int port, long opened) throws IOException {
        final long began = System.currentTimeMillis();
        final java.util.concurrent.atomic.AtomicLong down = new java.util.concurrent.atomic.AtomicLong();
        final java.util.concurrent.atomic.AtomicLong up = new java.util.concurrent.atomic.AtomicLong();
        final java.util.concurrent.atomic.AtomicLong firstAnswer = new java.util.concurrent.atomic.AtomicLong(-1);
        try {
            byte[][] got = {null};
            if (first != null && redo) {
                relay = answered(relay, first, host, port, got);
            } else if (first != null) {
                relay.send(first, 0, first.length);
            }
            final Relay live = relay;
            final byte[] already = got[0];
            if (already != null && already.length > 0) firstAnswer.set(System.currentTimeMillis() - began);
            served.incrementAndGet();
            pool.execute(() -> {
                try {
                    byte[] buffer = new byte[16384];
                    OutputStream to = near.getOutputStream();
                    if (already != null && already.length > 0) {
                        to.write(already);
                        down.addAndGet(already.length);
                    }
                    for (int n; (n = live.read(buffer)) > 0; ) {
                        firstAnswer.compareAndSet(-1, System.currentTimeMillis() - began);
                        to.write(buffer, 0, n);
                        down.addAndGet(n);
                    }
                    near.shutdownOutput();
                } catch (IOException closed) {
                    try {
                        near.close();
                    } catch (IOException ignored) {
                        // going away anyway
                    }
                }
            });
            byte[] buffer = new byte[16384];
            for (int n; (n = from.read(buffer)) > 0; ) {
                live.send(buffer, 0, n);
                up.addAndGet(n);
            }
        } finally {
            relay.close();
            if (down.get() > 4096) good(host);
            else if (down.get() == 0 && first != null && System.currentTimeMillis() - began > 4000) bad(host);
            log("через сервер " + host + ": открыто за " + opened + " мс, первый ответ через " + firstAnswer.get()
                    + " мс, ушло " + up + " Б, пришло " + down + " Б за "
                    + (System.currentTimeMillis() - began) / 1000.0 + " с");
        }
    }

    /** The request up to and with the empty line. */
    private static String head(InputStream in) throws IOException {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int end = 0;
        while (end != 0x0d0a0d0a) {
            int next = in.read();
            if (next < 0 || head.size() > 16384) throw new IOException("no request");
            head.write(next);
            end = end << 8 | next;
        }
        return new String(head.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    /** The first TLS record with its header; only the header when it is not one. */
    private static byte[] record(InputStream from) throws IOException {
        DataInputStream in = new DataInputStream(from);
        byte[] header = new byte[5];
        in.readFully(header);
        int length = (header[3] & 0xff) << 8 | header[4] & 0xff;
        if (header[0] != 0x16 || length < 2 || length > 16640) return header;
        byte[] whole = Arrays.copyOf(header, 5 + length);
        in.readFully(whole, 5, length);
        return whole;
    }

    private static void pipe(Socket from, Socket to) {
        try {
            byte[] buffer = new byte[16384];
            InputStream in = from.getInputStream();
            OutputStream out = to.getOutputStream();
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            to.shutdownOutput();
        } catch (IOException closed) {
            try {
                to.close();
                from.close();
            } catch (IOException ignored) {
                // both are going away
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("relay")) {
            relayOnly = true;
        } else if (args.length > 0) {
            System.out.println(check());
            return;
        }
        System.out.println("proxy on 127.0.0.1:" + listen(18322));
        Thread.sleep(Long.MAX_VALUE);
    }
}
