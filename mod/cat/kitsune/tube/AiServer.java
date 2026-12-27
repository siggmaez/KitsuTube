/*
 * KitsuTube (GPL-3.0). "Kitsu AI"'s server: a Gradio app asked in two steps. Nothing it says is
 * trusted: an answer is taken only as the schema allows. No Android here; nothing is logged.
 */
package cat.kitsune.tube;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

final class AiServer {

    /** Where the model lives. The person can put another https server of the same kind in its place. */
    static final String ADDRESS = "https://nurbek555-kitsuai.ms.fun";
    private static final String CALL = "/gradio_api/call/ask";
    static final int SECONDS = 180, PAUSE_SECONDS = 10, MAX_REPLY = 64 * 1024, MAX_TALK = 2000;

    enum Why { OFFLINE, REFUSED, BROKEN, TIMEOUT }

    static final class Failure extends Exception {
        final Why why;

        Failure(Why why) {
            super(why.name());
            this.why = why;
        }
    }

    /** The server's answer: a plain talk, its own error, or what the settings' check let through. */
    static final class Reply {
        String chat, error;
        AiCore.Answer answer;
    }

    private AiServer() {
    }

    /** The typed address as it will be used, or null when it is not a plain https one. */
    static String address(String typed) {
        String text = typed.trim();
        while (text.endsWith("/")) text = text.substring(0, text.length() - 1);
        try {
            URI uri = new URI(text);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null
                    && uri.getQuery() == null && uri.getFragment() == null ? text : null;
        } catch (java.net.URISyntaxException odd) {
            return null;
        }
    }

    static String body(String text, Map<String, Object> state) {
        return AiJson.write(AiJson.object("data", Arrays.asList(text, AiJson.write(state))));
    }

    /**
     * The first step's answer: the id to wait for, or null when the server is still waking up (a page
     * or a 5xx in place of JSON) and is worth asking again.
     */
    static String eventId(int code, String body) throws Failure {
        if (code >= 500) return null;
        Object parsed;
        try {
            parsed = AiJson.parse(body);
        } catch (IllegalArgumentException page) {
            return null;
        }
        Object id = parsed instanceof Map ? ((Map<?, ?>) parsed).get("event_id") : null;
        if (code == 200 && id instanceof String && ((String) id).matches("[A-Za-z0-9_-]{1,80}")) return (String) id;
        throw new Failure(Why.REFUSED);
    }

    /** The second step's stream: the data line that follows "event: complete". */
    static String result(BufferedReader in, long deadline) throws IOException, Failure {
        String event = "";
        for (String line; (line = in.readLine()) != null; ) {
            if (System.currentTimeMillis() > deadline) throw new Failure(Why.TIMEOUT);
            if (line.startsWith("event:")) {
                event = line.substring(6).trim();
                if (event.equals("error")) throw new Failure(Why.BROKEN);
            } else if (line.startsWith("data:") && event.equals("complete")) {
                return line.substring(5).trim();
            }
        }
        throw new Failure(Why.BROKEN);
    }

    /** @throws IllegalArgumentException for anything the app must not act on */
    static Reply reply(AiCore core, String data) {
        Object parsed = AiJson.parse(data);
        if (!(parsed instanceof List) || ((List<?>) parsed).size() != 1
                || !(((List<?>) parsed).get(0) instanceof Map)) {
            throw new IllegalArgumentException("not one object");
        }
        Map<?, ?> map = (Map<?, ?>) ((List<?>) parsed).get(0);
        Reply out = new Reply();
        if (map.size() == 1 && map.containsKey("chat")) out.chat = talk(map.get("chat"));
        else if (map.size() == 1 && map.containsKey("error")) out.error = talk(map.get("error"));
        else out.answer = core.validate(AiJson.write(map), null);
        return out;
    }

    private static String talk(Object words) {
        if (!(words instanceof String) || ((String) words).isEmpty() || ((String) words).length() > MAX_TALK) {
            throw new IllegalArgumentException("bad text");
        }
        return (String) words;
    }

    // ---------------------------------------------------------------- the network

    /** One question on its way. cancel() may be called from any thread. */
    static final class Request {
        private volatile boolean cancelled;
        private volatile HttpURLConnection link;

        void cancel() {
            cancelled = true;
            HttpURLConnection open = link;
            // closing a connection is network work: not for the screen's thread
            if (open != null) new Thread(open::disconnect, "kitsutube-ai-cancel").start();
        }

        boolean cancelled() {
            return cancelled;
        }

        /** Asks and waits; waking runs each time the server has to be asked again. */
        String ask(String base, String agent, String body, Runnable waking) throws Failure {
            long deadline = System.currentTimeMillis() + SECONDS * 1000L;
            try {
                String id;
                while (true) {
                    HttpURLConnection post = open(base + CALL, agent, deadline);
                    post.setDoOutput(true);
                    post.setRequestProperty("Content-Type", "application/json");
                    try (OutputStream out = post.getOutputStream()) {
                        out.write(body.getBytes(StandardCharsets.UTF_8));
                    }
                    int code = post.getResponseCode();
                    id = eventId(code, text(code < 400 ? post.getInputStream() : post.getErrorStream()));
                    post.disconnect();
                    if (id != null) break;
                    waking.run();
                    for (int i = 0; i < PAUSE_SECONDS * 5 && !cancelled; i++) Thread.sleep(200);
                    if (cancelled || System.currentTimeMillis() > deadline) throw new Failure(Why.TIMEOUT);
                }
                HttpURLConnection wait = open(base + CALL + "/" + id, agent, deadline);
                if (wait.getResponseCode() != 200) throw new Failure(Why.BROKEN);
                try (BufferedReader in = new BufferedReader(new InputStreamReader(
                        limited(wait.getInputStream()), StandardCharsets.UTF_8))) {
                    return result(in, deadline);
                } finally {
                    wait.disconnect();
                }
            } catch (SocketTimeoutException slow) {
                throw new Failure(Why.TIMEOUT);
            } catch (IOException off) {
                throw new Failure(Why.OFFLINE);
            } catch (InterruptedException stopped) {
                throw new Failure(Why.TIMEOUT);
            }
        }

        private HttpURLConnection open(String address, String agent, long deadline) throws IOException, Failure {
            long left = deadline - System.currentTimeMillis();
            if (cancelled || left <= 0) throw new Failure(Why.TIMEOUT);
            HttpURLConnection made = (HttpURLConnection) new URL(address).openConnection();
            made.setInstanceFollowRedirects(false);
            made.setConnectTimeout((int) Math.min(left, 20_000));
            made.setReadTimeout((int) left);
            made.setRequestProperty("User-Agent", agent); // the server refuses the default ones
            link = made;
            return made;
        }
    }

    private static InputStream limited(InputStream in) {
        return new java.io.FilterInputStream(in) {
            private int left = MAX_REPLY;

            @Override
            public int read() throws IOException {
                int one = super.read();
                if (one >= 0 && --left < 0) throw new IOException("too long");
                return one;
            }

            @Override
            public int read(byte[] to, int from, int length) throws IOException {
                int n = super.read(to, from, length);
                if (n > 0 && (left -= n) < 0) throw new IOException("too long");
                return n;
            }
        };
    }

    /** At most the first 64 KB: enough to tell JSON from a page. */
    private static String text(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream from = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[4096];
            for (int n; out.size() < MAX_REPLY && (n = from.read(part)) > 0; ) out.write(part, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
