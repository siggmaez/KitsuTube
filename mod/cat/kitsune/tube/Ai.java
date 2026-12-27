/*
 * KitsuTube (GPL-3.0). "Kitsu AI" on the phone: the chat on screen, the question on its way to the
 * server, and applying what was agreed to. What is typed is neither logged nor saved.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class Ai {

    static final int MAX_TEXT = 300;
    private static final String PREFS = "kitsutube_ai";

    /** One bubble of the chat. */
    static final class Turn {
        final boolean mine;
        final String words;

        Turn(boolean mine, String words) {
            this.mine = mine;
            this.words = words;
        }
    }

    // what the screen shows; kept here so that it outlives the screen being built anew
    /** The conversation, for as long as the app runs. The server is never sent it. */
    static final List<Turn> chat = new ArrayList<>();
    static String typed = "";
    static List<AiApply.Row> rows = new ArrayList<>();
    static final Set<String> confirmed = new HashSet<>();
    static boolean busy, waking, applied;
    static long since;
    static Runnable changed;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static AiServer.Request running;
    private static AiCore core;

    private Ai() {
    }

    /** Russian for those who read it, English for everyone else. */
    static String t(String russian, String english) {
        return russian() ? russian : english;
    }

    private static boolean russian() {
        String language = Locale.getDefault().getLanguage();
        return language.equals("ru") || language.equals("kk") || language.equals("uk") || language.equals("be");
    }

    static String change(AiApply.Row one) {
        return AiApply.label(one.setting, one.before, russian()) + " → "
                + AiApply.label(one.setting, one.after, russian());
    }

    static void say(boolean mine, String words) {
        chat.add(new Turn(mine, words));
        while (chat.size() > 40) chat.remove(0);
    }

    static synchronized AiCore core(Context c) throws IOException {
        if (core == null) {
            try (InputStream in = c.getAssets().open("kitsutube/ai_settings.json")) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] part = new byte[8192];
                for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
                core = new AiCore(new String(out.toByteArray(), StandardCharsets.UTF_8));
            }
        }
        return core;
    }

    // ---------------------------------------------------------------- the server

    static String address(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("server", AiServer.ADDRESS);
    }

    /** Empty puts the usual one back; false when it is not an https address. */
    static boolean setAddress(Context c, String typed) {
        SharedPreferences.Editor edit = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        if (typed.trim().isEmpty()) {
            edit.remove("server").apply();
            return true;
        }
        String address = AiServer.address(typed);
        if (address == null) return false;
        edit.putString("server", address).apply();
        return true;
    }

    static boolean agreed(Context c) {
        return address(c).equals(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("agreed", ""));
    }

    static void agree(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("agreed", address(c)).apply();
    }

    private static void done() {
        if (changed != null) changed.run();
    }

    /** Sends the phrase and the settings as they are; the answer lands in chat and rows. */
    static void ask(Context c, String phrase) {
        say(true, phrase);
        rows = new ArrayList<>();
        confirmed.clear();
        applied = false;
        Context app = c.getApplicationContext();
        AiCore core;
        Map<String, Object> state;
        try {
            core = core(app);
            state = AiApply.state(core, store(app), Auth.allows(app));
        } catch (IOException broken) {
            say(false, t("Не удалось прочитать список настроек.", "Could not read the list of settings."));
            done();
            return;
        }
        // only what the schema names goes out: an own accent colour has no name there
        state.values().removeIf("custom"::equals);
        String body = AiServer.body(phrase, state), server = address(app);
        AiServer.Request request = running = new AiServer.Request();
        busy = true;
        waking = false;
        since = SystemClock.elapsedRealtime();
        done();
        new Thread(() -> {
            AiServer.Reply reply = null;
            String failed = null;
            try {
                String data = request.ask(server, "KitsuTube/" + Updates.VERSION + " (Android)", body,
                        () -> main.post(() -> {
                            if (running != request || waking) return;
                            waking = true;
                            done();
                        }));
                reply = AiServer.reply(core, data);
            } catch (AiServer.Failure failure) {
                failed = words(failure.why);
            } catch (IllegalArgumentException odd) {
                failed = t("Сервер ответил что-то непонятное. Ничего не менял.",
                        "The server's answer made no sense. Nothing was changed.");
            }
            AiServer.Reply got = reply;
            String problem = failed;
            main.post(() -> {
                if (running != request) return; // cancelled
                running = null;
                busy = false;
                if (got == null) say(false, problem);
                else answer(app, core, got);
                done();
            });
        }, "kitsutube-ai-ask").start();
    }

    private static String words(AiServer.Why why) {
        switch (why) {
            case OFFLINE: return t("Нет связи с сервером. Проверьте интернет.", "Cannot reach the server.");
            case REFUSED: return t("Сервер не принял запрос.", "The server refused the request.");
            case TIMEOUT: return t("Сервер не ответил вовремя. Попробуйте ещё раз.",
                    "The server did not answer in time. Try again.");
            default: return t("Сервер не смог ответить. Попробуйте ещё раз.",
                    "The server could not answer. Try again.");
        }
    }

    private static void answer(Context c, AiCore core, AiServer.Reply reply) {
        if (reply.chat != null) say(false, reply.chat);
        else if (reply.error != null) say(false, t("Ошибка сервера: ", "Server error: ") + reply.error);
        else if (reply.answer.none) say(false, t("Такой настройки у меня нет.", "I have no such setting."));
        else if (reply.answer.clarify != null) say(false, reply.answer.clarify);
        else {
            // as the settings are now, not as they were when the question left
            rows = AiApply.plan(core, AiApply.state(core, store(c), Auth.allows(c)), reply.answer.changes);
            say(false, rows.isEmpty() ? t("Так уже и настроено.", "It is already set that way.")
                    : t("Вот что изменится:", "This is what will change:"));
        }
    }

    static void cancel() {
        if (running == null) return;
        running.cancel();
        running = null;
        busy = false;
        say(false, t("Отменено.", "Cancelled."));
        done();
    }

    // ---------------------------------------------------------------- settings

    static AiApply.Store store(Context c) {
        return new AiApply.Store() {
            @Override
            public Object get(String file, String key) {
                return c.getSharedPreferences(file, Context.MODE_PRIVATE).getAll().get(key);
            }

            @Override
            public void put(String file, String key, Object value) {
                SharedPreferences.Editor edit = c.getSharedPreferences(file, Context.MODE_PRIVATE).edit();
                if (value == null) edit.remove(key);
                else if (value instanceof Boolean) edit.putBoolean(key, (Boolean) value);
                else if (value instanceof Integer) edit.putInt(key, (Integer) value);
                else edit.putString(key, (String) value);
                edit.apply();
            }
        };
    }

    /** The records of what was applied, the newest last. */
    static List<Object> history(Context c) {
        String saved = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("undo", "[]");
        List<Object> out = new ArrayList<>();
        try {
            out.addAll((List<?>) AiJson.parse(saved));
        } catch (IllegalArgumentException | ClassCastException broken) {
            android.util.Log.w("KitsuTube", "assistant: the undo history is unreadable");
        }
        return out;
    }

    static void remember(Context c, List<Object> history) {
        while (history.size() > 10) history.remove(0);
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("undo", AiJson.write(history)).apply();
    }

    /** What a screen does besides writing a setting. True when it takes a restart to be seen. */
    static boolean effects(Activity a, List<String> ids) {
        boolean again = false;
        for (String id : ids) {
            AiCore.Setting s = core.schema.get(id);
            if (s == null) continue;
            if (s.apply.equals("restart")) again = true;
            if (id.equals("theme")) Skin.theme(a);
            else if (id.equals("region")) Net.region(a, Net.region(a));
            else if (id.equals("filter_age")) Filter.set(a, Filter.age(a), Filter.words(a));
            else if (id.startsWith("snow")) Snow.attach(a.getWindow().getDecorView(), true);
            else if (id.equals("motion_blur") || id.startsWith("blur_")) Streak.attach(a.getWindow().getDecorView());
            else if (id.equals("byedpi")) {
                if (ByeDpi.on(a)) {
                    ByeDpi.send(a, ByeDpiService.START);
                    // QUIC and a proxy are settled when the app starts
                    if (ByeDpi.autostart(a) && !Net.byeDpi || Net.local != 0) again = true;
                } else if (ByeDpi.running(a)) {
                    ByeDpi.send(a, ByeDpiService.STOP);
                }
            }
        }
        return again;
    }

}
