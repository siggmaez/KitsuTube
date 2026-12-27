/*
 * KitsuTube (GPL-3.0). "Kitsu AI": the model in Ollama on this phone, Termux that runs it, and the
 * phone's side of applying its changes. What is typed goes to 127.0.0.1 and nowhere else; it is
 * neither logged nor kept.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class Ai {

    /** The one address the assistant talks to. */
    private static final String OLLAMA = "http://127.0.0.1:11434";
    private static final String MODEL = "kitsuai";
    static final String TERMUX = "com.termux", RUN = "com.termux.permission.RUN_COMMAND";
    private static final String BASH = "/data/data/com.termux/files/usr/bin/bash";

    private static final String FILE = "kitsuai-q4_k_m.gguf";
    private static final String SOURCE = "https://github.com/siggmaez/KitsuTube/releases/download/ai0.1.0/" + FILE;
    private static final String SHA256 = "205a98b6a31bcb38c23f03e9c09dc3f62efadfc7868193f9a2add05325c6c080";

    static final String INSTALL = "pkg update -y && pkg install -y ollama curl";
    static final String ALLOW = "mkdir -p ~/.termux && echo 'allow-external-apps=true' >> ~/.termux/termux.properties"
            + " && termux-reload-settings";
    static final String SERVE = "termux-wake-lock; ollama serve";
    /** Downloads the model, checks it and hands it to Ollama. Safe to run again after a break. */
    static final String GET_MODEL = "(\nset -e\ncd ~\n"
            + "ollama list >/dev/null 2>&1 || { nohup ollama serve >/dev/null 2>&1 & sleep 5; }\n"
            + "echo '" + SHA256 + "  " + FILE + "' | sha256sum -c --status 2>/dev/null || "
            + "curl -L --fail -C - -o " + FILE + " " + SOURCE + "\n"
            + "echo '" + SHA256 + "  " + FILE + "' | sha256sum -c\n"
            + "cat > Modelfile.kitsuai <<'END'\n"
            + "FROM ./" + FILE + "\n"
            + "PARAMETER temperature 0\n"
            + "PARAMETER num_ctx 2048\n"
            + "PARAMETER stop <|im_end|>\n"
            + "TEMPLATE \"\"\"{{ if .System }}<|im_start|>system\n"
            + "{{ .System }}<|im_end|>\n"
            + "{{ end }}<|im_start|>user\n"
            + "{{ .Prompt }}<|im_end|>\n"
            + "<|im_start|>assistant\n"
            + "\"\"\"\n"
            + "END\n"
            + "ollama create " + MODEL + " -f Modelfile.kitsuai\n"
            + "rm " + FILE + " Modelfile.kitsuai\n"
            + "echo 'Готово. Вернитесь в KitsuTube.'\n)";

    enum State { UNKNOWN, NO_SERVER, NO_MODEL, READY }

    /** One bubble of the chat. */
    static final class Turn {
        final boolean mine;
        final String words;

        Turn(boolean mine, String words) {
            this.mine = mine;
            this.words = words;
        }
    }

    /** The conversation, for as long as the app runs; it is not saved anywhere. */
    static final List<Turn> chat = new ArrayList<>();

    static void say(boolean mine, String words) {
        chat.add(new Turn(mine, words));
        while (chat.size() > 40) chat.remove(0);
    }

    // what the screen shows; kept here so that it outlives the screen being built anew
    static State server = State.READY; // the demo needs no Ollama
    static String typed = "", message = "";
    static List<AiApply.Row> rows = new ArrayList<>();
    static boolean busy, restart;
    static Runnable changed;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static AiCore core;

    private Ai() {
    }

    static synchronized AiCore core(Context c) throws IOException {
        if (core == null) {
            try (InputStream in = c.getAssets().open("kitsutube/ai_settings.json")) {
                core = new AiCore(new String(all(in), StandardCharsets.UTF_8));
            }
        }
        return core;
    }

    private static byte[] all(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] part = new byte[8192];
        for (int n; (n = in.read(part)) > 0; ) {
            if (out.size() + n > 1 << 20) throw new IOException("too long");
            out.write(part, 0, n);
        }
        return out.toByteArray();
    }

    // ---------------------------------------------------------------- Ollama

    private static Map<?, ?> call(String path, Object body, int seconds) throws IOException {
        HttpURLConnection link = (HttpURLConnection) new URL(OLLAMA + path).openConnection(Proxy.NO_PROXY);
        link.setInstanceFollowRedirects(false);
        link.setConnectTimeout(2000);
        link.setReadTimeout(seconds * 1000);
        try {
            if (body != null) {
                link.setDoOutput(true);
                link.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = link.getOutputStream()) {
                    out.write(AiJson.write(body).getBytes(StandardCharsets.UTF_8));
                }
            }
            if (link.getResponseCode() != 200) throw new IOException("Ollama: " + link.getResponseCode());
            try (InputStream in = link.getInputStream()) {
                return (Map<?, ?>) AiJson.parse(new String(all(in), StandardCharsets.UTF_8));
            }
        } catch (IllegalArgumentException | ClassCastException odd) {
            throw new IOException("Ollama: not the expected answer");
        } finally {
            link.disconnect();
        }
    }

    private static State look() {
        try {
            Object models = call("/api/tags", null, 5).get("models");
            if (models instanceof List) {
                for (Object one : (List<?>) models) {
                    if (one instanceof Map && String.valueOf(((Map<?, ?>) one).get("name")).startsWith(MODEL + ":")) {
                        return State.READY;
                    }
                }
            }
            return State.NO_MODEL;
        } catch (IOException off) {
            return State.NO_SERVER;
        }
    }

    private static void done() {
        if (changed != null) changed.run();
    }

    /** Demo: there is nothing to look for. */
    static void check(int tries) {
    }

    /** Demo: the scripted answer, after a short wait, through the same check as the model's. */
    static void ask(Context c, String phrase) {
        busy = true;
        rows = new ArrayList<>();
        message = "";
        restart = false;
        say(true, phrase);
        done();
        Context app = c.getApplicationContext();
        main.postDelayed(() -> {
            List<AiApply.Row> planned = new ArrayList<>();
            String said;
            try {
                AiCore core = core(app);
                Map<String, Object> state = AiApply.state(core, store(app), Auth.allows(app));
                AiCore.Answer answer = core.answer(AiDemo.reply(phrase), null);
                if (answer.none) said = "Такой настройки нет.";
                else if (answer.clarify != null) said = answer.clarify;
                else {
                    planned = AiApply.plan(core, state, answer.changes);
                    if (planned.isEmpty()) said = "Так уже и есть.";
                    else {
                        StringBuilder list = new StringBuilder("Вот что изменится:");
                        for (AiApply.Row one : planned) {
                            list.append("\n• ").append(one.setting.title).append(": ")
                                    .append(AiApply.label(one.setting, one.before)).append(" → ")
                                    .append(AiApply.label(one.setting, one.after));
                            if (one.setting.danger) list.append(" (опасная, спрошу отдельно)");
                        }
                        said = list.toString();
                    }
                }
            } catch (IOException broken) {
                said = "Не удалось прочитать список настроек.";
            }
            busy = false;
            rows = planned;
            say(false, said);
            done();
        }, 900);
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
        String saved = c.getSharedPreferences("kitsutube_ai", Context.MODE_PRIVATE).getString("undo", "[]");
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
        c.getSharedPreferences("kitsutube_ai", Context.MODE_PRIVATE).edit()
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

    // ---------------------------------------------------------------- Termux

    static boolean termux(Context c) {
        try {
            c.getPackageManager().getPackageInfo(TERMUX, 0);
            return true;
        } catch (PackageManager.NameNotFoundException missing) {
            return false;
        }
    }

    static boolean permitted(Context c) {
        return c.checkSelfPermission(RUN) == PackageManager.PERMISSION_GRANTED;
    }

    /** Runs a script in Termux, out of sight or in a session the person can watch. */
    static boolean run(Context c, String script, boolean hidden) {
        Intent order = new Intent("com.termux.RUN_COMMAND").setClassName(TERMUX, "com.termux.app.RunCommandService")
                .putExtra("com.termux.RUN_COMMAND_PATH", BASH)
                .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", new String[] {"-lc", script})
                .putExtra("com.termux.RUN_COMMAND_BACKGROUND", hidden)
                .putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0");
        try {
            return c.startForegroundService(order) != null;
        } catch (RuntimeException refused) {
            android.util.Log.w("KitsuTube", "assistant: Termux refused: " + refused);
            return false;
        }
    }
}
