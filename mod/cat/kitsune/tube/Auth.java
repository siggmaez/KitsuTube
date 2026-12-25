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
        if (!enabled()) return;
        if (waiting) {
            // still waiting for the answer: take the person back to the bot
            if (link != null) bot(from, link);
            return;
        }
        waiting = true;
        progress = "Открываю Telegram…";
        new Thread(() -> {
            try {
                String[] start = begin(URL);
                // kept, so that the wait can go on if Android closes the app while the person is in Telegram
                Style.prefs(from).edit().putString("tg_poll", start[1])
                        .putString("tg_poll_until", String.valueOf(System.currentTimeMillis() + GIVE_UP)).apply();
                note("link received, opening the bot");
                link = start[0];
                from.runOnUiThread(() -> bot(from, start[0]));
                await(from, then);
            } catch (IOException | RuntimeException broken) {
                finish(from, then, "Не вышло: " + broken.getMessage());
            }
        }, "kitsutube-login").start();
    }

    /** Takes up a sign-in that was started and not finished. */
    static void resume(Activity from, Runnable then) {
        if (!enabled() || waiting || verified(from) || Style.prefs(from).getString("tg_poll", "").isEmpty()) return;
        waiting = true;
        progress = "Жду подтверждения в боте";
        note("waiting again for the answer");
        new Thread(() -> await(from, then), "kitsutube-login").start();
    }

    private static volatile boolean waiting;
    private static volatile String link;

    private static void bot(Activity from, String address) {
        try {
            from.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (android.content.ActivityNotFoundException none) {
            android.widget.Toast.makeText(from, "Не нашлось, чем открыть Telegram", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private static void await(Activity from, Runnable then) {
        progress = "Жду подтверждения в боте";
        String id = Style.prefs(from).getString("tg_poll", "");
        long until;
        try {
            until = Long.parseLong(Style.prefs(from).getString("tg_poll_until", "0"));
        } catch (NumberFormatException broken) {
            until = 0;
        }
        String said = "";
        while (System.currentTimeMillis() < until) {
            try {
                Thread.sleep(EVERY);
                String[] done = poll(URL, id);
                if (done == null) {
                    said = changed(said, "not confirmed yet");
                    continue;
                }
                Style.prefs(from).edit().putString("tg_token", done[0]).putString("tg_name", done[1])
                        .putString("tg_user", done[2]).apply();
                note("confirmed");
                finish(from, then, "");
                return;
            } catch (Status answer) {
                if (answer.code == 403 || answer.code == 410) {
                    finish(from, then, answer.code == 403 ? "Вход отменён в боте" : "Ссылка устарела, попробуйте ещё раз");
                    return;
                }
                said = changed(said, "service answered " + answer.code);
            } catch (IOException network) {
                // a phone may cut the network of an app in the background: go on asking
                said = changed(said, "no connection: " + network.getClass().getSimpleName() + " " + network.getMessage());
            } catch (InterruptedException stop) {
                waiting = false;
                return;
            }
        }
        finish(from, then, "Время вышло, попробуйте ещё раз");
    }

    private static void finish(Activity from, Runnable then, String words) {
        Style.prefs(from).edit().remove("tg_poll").remove("tg_poll_until").apply();
        progress = words;
        waiting = false;
        if (!words.isEmpty()) note(words);
        from.runOnUiThread(then);
    }

    static boolean waiting() {
        return waiting;
    }

    private static String changed(String before, String now) {
        if (!now.equals(before)) note(now);
        return now;
    }

    /** A line for "Логи"; never a token, a code or a poll id. */
    private static void note(String words) {
        android.util.Log.i("KitsuTube", "telegram: " + words);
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
