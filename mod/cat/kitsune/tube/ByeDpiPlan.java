/*
 * KitsuTube (GPL-3.0). "ByeDPI": what is decided, with nothing of Android, so that it is tested on
 * a computer (tests/ByeDpiTest.java): the presets, the command line, the choice among the results,
 * what a change of network calls for, restarts, and the check of one host through the proxy.
 *
 * The options are ByeDPI's (https://github.com/hufrea/byedpi, MIT, (c) hufrea).
 */
package cat.kitsune.tube;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

final class ByeDpiPlan {

    static final class Preset {
        final String id, name, args;

        Preset(String id, String name, String args) {
            this.id = id;
            this.name = name;
            this.args = args;
        }
    }

    /** In the order they are tried: the gentlest first. */
    static final Preset[] PRESETS = {
            new Preset("split", "Разделение", "--split 1+s"),
            new Preset("tlsrec", "Две TLS-записи", "--tlsrec 1+s"),
            new Preset("disorder", "Обратный порядок", "--disorder 1"),
            new Preset("tlsrec-disorder", "TLS-записи и порядок", "--tlsrec 1+s --disorder 1+s"),
            new Preset("oob", "Байт вне очереди", "--oob 1+s"),
            new Preset("disoob", "Вне очереди с порядком", "--disoob 1"),
            new Preset("fake", "Подставной пакет (TTL)", "--fake -1 --ttl 8"),
            new Preset("fake-disorder", "Подставной и порядок", "--disorder 1 --fake -1 --ttl 6 --tlsrec 1+s"),
            new Preset("auto", "Цепочка на случай отказа",
                    "--split 1+s --auto=torst,ssl_err --disorder 1 --auto=torst,ssl_err --tlsrec 1+s --fake -1 --ttl 8"),
    };

    private ByeDpiPlan() {
    }

    static Preset preset(String id) {
        for (Preset preset : PRESETS) {
            if (preset.id.equals(id)) return preset;
        }
        return PRESETS[0];
    }

    /** A host's name as the log has it. */
    static String brief(Target target) {
        String[] parts = target.host.split("\\.");
        return parts[parts.length - 2];
    }

    private static String cut(long got, Target target) {
        return "обрыв после " + got / 1024 + " КБ из " + target.atLeast / 1024;
    }

    /** A line of ByeDPI's own output with whatever could be an address taken out. */
    static String masked(String line) {
        return line.replaceAll("\\b\\d{1,3}(\\.\\d{1,3}){3}\\b", "x.x.x.x")
                .replaceAll("(?i)[0-9a-f]{0,4}(:[0-9a-f]{0,4}){2,7}", "x::x");
    }

    // ------------------------------------------------------- the command line

    /** Options that would change where the proxy listens, or make it write files. */
    private static final String[] TAKEN = {"ip", "port", "daemon", "pidfile", "transparent", "protect-path",
            "cache-dump"};
    private static final String TAKEN_SHORT = "ipDwEPy";
    /** ByeDPI's one-letter options that take no value, so another letter may follow in the same word. */
    private static final String FLAGS_SHORT = "NUFSZY";

    /** The words of what the user typed; IllegalArgumentException, with words for them, when not allowed. */
    static List<String> parse(String line) {
        List<String> words = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        char quote = 0;
        boolean any = false;
        for (char c : line.toCharArray()) {
            if (quote != 0) {
                if (c == quote) quote = 0;
                else word.append(c);
            } else if (c == '"' || c == '\'') {
                quote = c;
                any = true;
            } else if (Character.isWhitespace(c)) {
                if (any || word.length() > 0) words.add(word.toString());
                word.setLength(0);
                any = false;
            } else {
                word.append(c);
            }
        }
        if (quote != 0) throw new IllegalArgumentException("Не закрыта кавычка");
        if (any || word.length() > 0) words.add(word.toString());
        if (words.size() > 64) throw new IllegalArgumentException("Слишком много параметров");
        for (String one : words) check(one);
        return words;
    }

    private static void check(String word) {
        if (word.startsWith("--")) {
            String name = word.substring(2);
            int equals = name.indexOf('=');
            if (equals >= 0) name = name.substring(0, equals);
            if (name.isEmpty()) throw new IllegalArgumentException("Параметр «--» не нужен");
            // getopt takes any beginning of a long name for the name itself
            for (String taken : TAKEN) {
                if (taken.startsWith(name)) throw refused(word);
            }
        } else if (word.length() > 1 && word.charAt(0) == '-' && !Character.isDigit(word.charAt(1))) {
            for (int i = 1; i < word.length(); i++) {
                char letter = word.charAt(i);
                if (TAKEN_SHORT.indexOf(letter) >= 0) throw refused(word);
                if (FLAGS_SHORT.indexOf(letter) < 0) break;
            }
        }
    }

    private static IllegalArgumentException refused(String word) {
        return new IllegalArgumentException("«" + word + "» задаёт сам мод, уберите этот параметр");
    }

    /** The whole command: the proxy listens on this phone only, whatever the strategy says. */
    static List<String> command(String program, int port, String protect, String args) {
        List<String> out = new ArrayList<>(Arrays.asList(program, "--ip", "127.0.0.1", "--port", String.valueOf(port)));
        if (protect != null) {
            out.add("--protect-path");
            out.add(protect);
        }
        out.addAll(parse(args));
        return out;
    }

    // ------------------------------------------------------------- the choice

    static final class Score {
        final Preset preset;
        final int passed, of;
        final long millis;

        Score(Preset preset, int passed, int of, long millis) {
            this.preset = preset;
            this.passed = passed;
            this.of = of;
            this.millis = millis;
        }

        boolean full() {
            return of > 0 && passed == of;
        }
    }

    interface Prober {
        Score test(Preset preset) throws IOException;
    }

    interface Cancelled {
        boolean now();
    }

    /**
     * The presets one after another; the first that opens every host wins. Null when none opens
     * everything: a strategy that only half works would be reported as working.
     */
    static Score choose(Preset[] presets, Prober prober, Cancelled cancelled) {
        for (Preset preset : presets) {
            if (cancelled.now()) return null;
            try {
                Score score = prober.test(preset);
                if (score.full()) return score;
            } catch (IOException broken) {
                // this one did not start; the next may
            }
        }
        return null;
    }

    // ------------------------------------------------------------- the network

    static final int NOTHING = 0, RECONNECT = 1, TEST = 2;

    /**
     * What a change of network calls for. A network seen for the first time, with the choice left to
     * us, is tried; otherwise the connections are made anew with what is already known for it.
     */
    static int onNetwork(String before, String now, boolean manual, String savedForNow, boolean sameNetwork) {
        if (now == null) return NOTHING;
        if (now.equals(before) && sameNetwork) return NOTHING;
        if (!manual && savedForNow == null) return TEST;
        return RECONNECT;
    }

    /** At most {@code limit} restarts in {@code window} milliseconds. */
    static final class Restarts {
        private final int limit;
        private final long window;
        private final List<Long> at = new ArrayList<>();

        Restarts(int limit, long window) {
            this.limit = limit;
            this.window = window;
        }

        synchronized boolean allow(long now) {
            at.removeIf(then -> now - then >= window);
            if (at.size() >= limit) return false;
            at.add(now);
            return true;
        }
    }

    // ------------------------------------------------- when the server's way is shut

    /**
     * One site that has only failed for a minute. A success starts it over, and so does a pause:
     * two failures hours apart say nothing about the time between them.
     */
    static final class Stuck {
        static final long AFTER = 60_000, PAUSE = 45_000;
        static final int AT_LEAST = 3;
        private long since = -1, last;
        private int failures;

        synchronized void ok() {
            since = -1;
        }

        synchronized boolean failed(long now) {
            if (since < 0 || now - last > PAUSE) {
                since = now;
                failures = 0;
            }
            last = now;
            return ++failures >= AT_LEAST && now - since >= AFTER;
        }
    }

    // --------------------------------------------------------------- the check

    /** A host to open and how much of its answer must arrive (some filters cut after 16 KB). */
    static final class Target {
        final String host, path;
        final int atLeast;

        Target(String host, String path, int atLeast) {
            this.host = host;
            this.path = path;
            this.atLeast = atLeast;
        }
    }

    static final Target[] TARGETS = {
            new Target("www.youtube.com", "/", 48 * 1024),
            new Target("redirector.googlevideo.com", "/generate_204", 0),
            new Target("i.ytimg.com", "/generate_204", 0),
    };

    /** A TCP connection to the address through the SOCKS5 proxy on this phone. */
    static Socket socks(int proxy, InetAddress to, int port, int timeout) throws IOException {
        Socket socket = new Socket(Proxy.NO_PROXY);
        try {
            socket.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), proxy), timeout);
            socket.setSoTimeout(timeout);
            OutputStream out = socket.getOutputStream();
            DataInputStream in = new DataInputStream(socket.getInputStream());
            out.write(new byte[]{5, 1, 0});
            if (in.readByte() != 5 || in.readByte() != 0) throw new IOException("not a SOCKS5 proxy");
            byte[] address = to.getAddress();
            byte[] request = new byte[6 + address.length];
            request[0] = 5;
            request[1] = 1;
            request[3] = (byte) (address.length == 4 ? 1 : 4);
            System.arraycopy(address, 0, request, 4, address.length);
            request[4 + address.length] = (byte) (port >> 8);
            request[5 + address.length] = (byte) port;
            out.write(request);
            byte[] reply = new byte[4];
            in.readFully(reply);
            if (reply[1] != 0) throw new IOException("the proxy could not connect: " + reply[1]);
            in.readFully(new byte[(reply[3] == 4 ? 16 : 4) + 2]);
            return socket;
        } catch (IOException failed) {
            socket.close();
            throw failed;
        }
    }

    /**
     * Whether the host answers through the proxy within {@code timeout} milliseconds altogether, with a
     * certificate that is its own.
     */
    static boolean probe(int proxy, InetAddress to, Target target, int timeout) {
        return why(proxy, to, target, timeout) == null;
    }

    /** The same, saying where it stopped, for the report; null when the host answered. */
    static String why(int proxy, InetAddress to, Target target, int timeout) {
        String stage = "соединение";
        long began = System.currentTimeMillis();
        long got = 0;
        final Socket[] held = {null};
        java.util.Timer deadline = new java.util.Timer(true);
        try {
            Socket raw = socks(proxy, to, 443, timeout);
            held[0] = raw;
            deadline.schedule(new java.util.TimerTask() {
                @Override
                public void run() {
                    try {
                        held[0].close();
                    } catch (IOException closed) {
                        // it is closing either way
                    }
                }
            }, timeout);
            try (SSLSocket tls = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                    .createSocket(raw, target.host, 443, true)) {
                SSLParameters parameters = tls.getSSLParameters();
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                tls.setSSLParameters(parameters);
                stage = "TLS-рукопожатие";
                tls.startHandshake();
                stage = "ответ";
                tls.getOutputStream().write(("GET " + target.path + " HTTP/1.1\r\nHost: " + target.host
                        + "\r\nAccept-Encoding: identity\r\nConnection: close\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII));
                InputStream in = tls.getInputStream();
                byte[] buffer = new byte[16384];
                String start = "";
                for (int n; (n = in.read(buffer)) > 0; ) {
                    if (got == 0) start = new String(buffer, 0, Math.min(n, 5), StandardCharsets.US_ASCII);
                    got += n;
                    if (got >= Math.max(1, target.atLeast)) break;
                }
                if (!start.startsWith("HTTP")) return got == 0 ? "пустой ответ" : "чужой ответ";
                return got >= target.atLeast ? null : cut(got, target);
            }
        } catch (IOException | RuntimeException failed) {
            boolean late = System.currentTimeMillis() - began >= timeout;
            String how = late ? "таймаут" : failed.getClass().getSimpleName();
            return got > 0 ? cut(got, target) + " (" + how + ")" : stage + ": " + how;
        } finally {
            deadline.cancel();
            if (held[0] != null) {
                try {
                    held[0].close();
                } catch (IOException closed) {
                    // already closed
                }
            }
        }
    }
}
