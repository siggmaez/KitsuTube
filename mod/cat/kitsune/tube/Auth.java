/*
 * KitsuTube (GPL-3.0). The Telegram account, confirmed through the shared confirmation service.
 * The token stays on the phone, goes only to URL + "/tg/*", and is never written to a log.
 * While URL is empty the service is not set up and nothing is locked.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.content.SharedPreferences;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Auth {

    /** The address of the confirmation service, https, no slash at the end. Empty: not set up. */
    static final String URL = "https://kitsunet-badges.sonic-nurali.workers.dev";

    /** What the mod is called to the service. */
    static final String APP = "kitsutube";

    private static final long GIVE_UP = 10L * 60 * 1000, EVERY = 2000;

    private Auth() {
    }

    // ------------------------------------------------------------ state on the phone

    static boolean enabled() {
        return !URL.isEmpty();
    }

    static boolean verified(Context c) {
        return !Style.prefs(c).getString("tg_token", "").isEmpty();
    }

    /** Whether the functions that need KitsuTube's server are open: always, until the service is set up. */
    static boolean allows(Context c) {
        return !enabled() || verified(c);
    }

    static String who(Context c) {
        SharedPreferences p = Style.prefs(c);
        String name = p.getString("tg_name", ""), user = p.getString("tg_user", "");
        return (name.isEmpty() ? "Telegram" : name) + (user.isEmpty() ? "" : " (@" + user + ")");
    }

    static void forget(Context c) {
        Style.prefs(c).edit().remove("tg_token").remove("tg_name").remove("tg_user").apply();
    }

    /** Nothing but a wrong answer or a step that is still going, for the screen. */
    static volatile String progress = "";

    // ------------------------------------------------------------ the sign-in

    /** Opens the bot and waits until the person has pressed the buttons there. */
    static void login(Activity from, Runnable then) {
        if (!enabled() || !progress.isEmpty()) return;
        progress = "Открываю Telegram…";
        new Thread(() -> {
            try {
                String[] start = begin(URL);
                from.runOnUiThread(() -> from.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(start[0]))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
                progress = "Жду подтверждения в боте";
                long until = System.currentTimeMillis() + GIVE_UP;
                while (System.currentTimeMillis() < until) {
                    Thread.sleep(EVERY);
                    String[] done = poll(URL, start[1]);
                    if (done == null) continue;
                    Style.prefs(from).edit().putString("tg_token", done[0]).putString("tg_name", done[1])
                            .putString("tg_user", done[2]).apply();
                    progress = "";
                    from.runOnUiThread(then);
                    return;
                }
                progress = "Время вышло, попробуйте ещё раз";
            } catch (InterruptedException stop) {
                progress = "";
                return;
            } catch (IOException | RuntimeException broken) {
                progress = "Не вышло: " + broken.getMessage();
            }
            from.runOnUiThread(then);
            // the message stays for the screen to show once, then is cleared by the next try
            new Thread(() -> {
                try {
                    Thread.sleep(8000);
                } catch (InterruptedException ignored) {
                    // nothing to do
                }
                progress = "";
            }).start();
        }, "kitsutube-login").start();
    }

    /** The token for one function of the mod's own server, or null when the answer is no (sign in again). */
    static String grant(Context c, String app) throws IOException {
        String token = Style.prefs(c).getString("tg_token", "");
        if (!enabled() || token.isEmpty()) return null;
        try {
            return field(post(URL, "/tg/grant", "{\"token\":" + quote(token) + ",\"app\":" + quote(app) + "}"), "code");
        } catch (Status refused) {
            if (refused.code == 401) forget(c);
            return null;
        }
    }

    // ------------------------------------------------------------ the requests (no Android in them)

    /** {link, poll} */
    static String[] begin(String base) throws IOException {
        String body = post(base, "/tg/start", "{}");
        String link = field(body, "link"), poll = field(body, "poll");
        if (link == null || poll == null || !link.startsWith("https://")) throw new IOException("странный ответ сервиса");
        return new String[]{link, poll};
    }

    /** null while the person has not answered, otherwise {token, name, username}. */
    static String[] poll(String base, String poll) throws IOException {
        String body = post(base, "/tg/poll", "{\"poll\":" + quote(poll) + "}");
        String token = field(body, "token");
        if (token == null) return null;
        String name = field(body, "name"), user = field(body, "username");
        return new String[]{token, name == null ? "" : name, user == null ? "" : user};
    }

    static final class Status extends IOException {
        final int code;

        Status(int code) {
            super("сервис ответил " + code);
            this.code = code;
        }
    }

    private static String post(String base, String path, String json) throws IOException {
        if (!base.startsWith("https://") && !base.startsWith("http://127.0.0.1")) throw new IOException("нужен https");
        HttpURLConnection link = (HttpURLConnection) new java.net.URL(base + path).openConnection();
        try {
            link.setRequestMethod("POST");
            link.setConnectTimeout(10000);
            link.setReadTimeout(15000);
            link.setDoOutput(true);
            link.setRequestProperty("Content-Type", "application/json");
            link.setRequestProperty("User-Agent", "KitsuTube");
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = link.getOutputStream()) {
                out.write(bytes);
            }
            int code = link.getResponseCode();
            if (code / 100 != 2) throw new Status(code);
            try (InputStream in = link.getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        } finally {
            link.disconnect();
        }
    }

    private static String quote(String text) {
        StringBuilder r = new StringBuilder("\"");
        for (char ch : text.toCharArray()) {
            if (ch == '"' || ch == '\\') r.append('\\').append(ch);
            else if (ch < 0x20) r.append(String.format("\\u%04x", (int) ch));
            else r.append(ch);
        }
        return r.append('"').toString();
    }

    private static final Pattern STRING = Pattern.compile("\"%s\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    /** A string field of a flat JSON answer, or null. */
    static String field(String json, String name) {
        Matcher m = Pattern.compile(String.format(STRING.pattern(), Pattern.quote(name))).matcher(json);
        if (!m.find()) return null;
        String raw = m.group(1);
        StringBuilder r = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch != '\\' || i + 1 >= raw.length()) {
                r.append(ch);
                continue;
            }
            char next = raw.charAt(++i);
            switch (next) {
                case 'n': r.append('\n'); break;
                case 't': r.append('\t'); break;
                case 'u':
                    if (i + 4 < raw.length()) {
                        r.append((char) Integer.parseInt(raw.substring(i + 1, i + 5), 16));
                        i += 4;
                    }
                    break;
                default: r.append(next);
            }
        }
        return r.toString();
    }
}
