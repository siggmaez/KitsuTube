/*
 * KitsuTube (GPL-3.0). Installing, loading and calling plugins.
 *
 * A plugin is a .kplugin file: a zip with plugin.json and classes.dex. It is
 * ordinary code running inside the app, so it can do whatever the app can; the
 * user picks the file and is told so before it is installed.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import dalvik.system.InMemoryDexClassLoader;

final class Plugins {

    private static final String TAG = "KitsuTubePlugin";
    static final int LIMIT = 8 * 1024 * 1024;

    /** A .kplugin that has been read but not necessarily run. */
    static final class Info {
        String id, name, version, author, about, main;
        boolean text;
        byte[] dex;
    }

    private static final class Running {
        final String id;
        final Plugin plugin;
        final boolean text;

        Running(String id, Plugin plugin, boolean text) {
            this.id = id;
            this.plugin = plugin;
            this.text = text;
        }
    }

    private static final List<Running> running = new CopyOnWriteArrayList<>();
    /** Why a plugin is not running, by its id. */
    static final java.util.Map<String, String> errors = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile boolean texts;
    private static String lastVideo;

    private Plugins() {
    }

    // -------------------------------------------------------------- installing

    static Info read(byte[] file) throws IOException {
        JSONObject manifest = null;
        byte[] dex = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                if (entry.getName().equals("plugin.json")) {
                    try {
                        manifest = new JSONObject(new String(all(zip), StandardCharsets.UTF_8));
                    } catch (org.json.JSONException bad) {
                        throw new IOException("plugin.json не читается");
                    }
                } else if (entry.getName().equals("classes.dex")) {
                    dex = all(zip);
                }
            }
        }
        if (manifest == null || dex == null) throw new IOException("в файле нет plugin.json или classes.dex");
        Info info = new Info();
        info.id = manifest.optString("id");
        info.name = manifest.optString("name", info.id);
        info.version = manifest.optString("version", "1");
        info.author = manifest.optString("author", "неизвестен");
        info.about = manifest.optString("description", "");
        info.main = manifest.optString("main");
        info.text = manifest.optBoolean("text", false);
        info.dex = dex;
        if (!info.id.matches("[a-z0-9_.-]{2,48}") || info.id.startsWith(".")) throw new IOException("плохой id");
        if (info.main.isEmpty()) throw new IOException("не указан main");
        if (manifest.optInt("api", 0) != Plugin.API) throw new IOException("плагин для другой версии API");
        return info;
    }

    static byte[] all(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        for (int n; (n = in.read(buffer)) > 0; ) {
            if (out.size() + n > LIMIT) throw new IOException("файл слишком большой");
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    private static File folder(Context c) {
        File folder = new File(c.getFilesDir(), "kitsutube_plugins");
        folder.mkdirs();
        return folder;
    }

    static void install(Context c, byte[] file, Info info) throws IOException {
        try (FileOutputStream out = new FileOutputStream(new File(folder(c), info.id + ".kplugin"))) {
            out.write(file);
        }
        store(c).edit().putBoolean(info.id, true).apply();
        errors.remove(info.id);
    }

    static void remove(Context c, String id) {
        new File(folder(c), id + ".kplugin").delete();
        store(c).edit().remove(id).apply();
        c.getSharedPreferences("kitsutube_plugin_" + id, Context.MODE_PRIVATE).edit().clear().apply();
        for (Running one : running) if (one.id.equals(id)) running.remove(one);
        errors.remove(id);
    }

    static List<Info> installed(Context c) {
        List<Info> found = new ArrayList<>();
        File[] files = folder(c).listFiles();
        if (files == null) return found;
        java.util.Arrays.sort(files);
        for (File file : files) {
            try (InputStream in = new FileInputStream(file)) {
                found.add(read(all(in)));
            } catch (IOException damaged) {
                Log.w(TAG, file.getName(), damaged);
            }
        }
        return found;
    }

    private static SharedPreferences store(Context c) {
        return c.getSharedPreferences("kitsutube_plugins", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c, String id) {
        return store(c).getBoolean(id, false);
    }

    static void enable(Context c, String id, boolean on) {
        store(c).edit().putBoolean(id, on).apply();
    }

    static Plugin running(String id) {
        for (Running one : running) if (one.id.equals(id)) return one.plugin;
        return null;
    }

    // ----------------------------------------------------------------- loading

    static void start(Context c) {
        List<Info> wanted = new ArrayList<>();
        for (Info info : installed(c)) if (enabled(c, info.id)) wanted.add(info);
        if (wanted.isEmpty()) {
            offer(c);
            return;
        }
        // two starts in a row that did not last ten seconds: the plugins are the suspects
        int unfinished = store(c).getInt("#unfinished", 0);
        if (unfinished >= 2) {
            SharedPreferences.Editor off = store(c).edit().putInt("#unfinished", 0);
            for (Info info : wanted) {
                off.putBoolean(info.id, false);
                errors.put(info.id, "выключен: приложение дважды не смогло запуститься");
            }
            off.apply();
            return;
        }
        store(c).edit().putInt("#unfinished", unfinished + 1).commit();
        new Handler(Looper.getMainLooper()).postDelayed(
                () -> store(c).edit().putInt("#unfinished", 0).apply(), 10_000);
        for (Info info : wanted) load(c, info);
        each(Plugin::onReady);
        tabs = list(Plugin::tabs);
        offer(c);
    }

    private static void load(Context c, Info info) {
        try {
            ClassLoader loader = new InMemoryDexClassLoader(ByteBuffer.wrap(info.dex), Plugin.class.getClassLoader());
            Plugin plugin = (Plugin) loader.loadClass(info.main).getDeclaredConstructor().newInstance();
            plugin.onLoad(host(c, info.id));
            running.add(new Running(info.id, plugin, info.text));
            texts |= info.text;
            Log.i(TAG, "loaded " + info.id + " " + info.version);
        } catch (Throwable broken) {
            errors.put(info.id, "не загрузился: " + broken);
            Log.w(TAG, info.id, broken);
        }
    }

    private static Host host(Context context, String id) {
        Context app = context.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        return new Host() {
            @Override public Context context() {
                return app;
            }

            @Override public SharedPreferences prefs() {
                return app.getSharedPreferences("kitsutube_plugin_" + id, Context.MODE_PRIVATE);
            }

            @Override public void toast(String words) {
                main.post(() -> Toast.makeText(app, words, Toast.LENGTH_SHORT).show());
            }

            @Override public void log(String words) {
                Log.i(TAG, id + ": " + words);
            }

            @Override public String videoId() {
                return Watch.currentId();
            }

            @Override public long positionMs() {
                return Watch.position();
            }

            @Override public void seek(long positionMs) {
                main.post(() -> Watch.follow(Watch.playing(), positionMs, 0));
            }

            @Override public String[] plugins() {
                String[] ids = new String[running.size()];
                int i = 0;
                for (Running one : running) if (i < ids.length) ids[i++] = one.id;
                return ids;
            }

            @Override public Object send(String to, Object message) {
                return Plugins.send(id, to, message);
            }

            @Override public void play() {
                main.post(() -> Watch.follow(true, Watch.position(), Long.MAX_VALUE));
            }

            @Override public void pause() {
                main.post(() -> Watch.follow(false, Watch.position(), Long.MAX_VALUE));
            }
        };
    }

    // ----------------------------------------------------------------- calling

    private interface Call {
        void to(Plugin plugin);
    }

    /** A plugin that throws is put aside until the next start; the app goes on. */
    private static void each(Call call) {
        for (Running one : running) {
            try {
                call.to(one.plugin);
            } catch (Throwable broken) {
                drop(one, broken);
            }
        }
    }

    private static void drop(Running one, Throwable broken) {
        running.remove(one);
        errors.put(one.id, "остановлен после ошибки: " + broken);
        Log.w(TAG, one.id, broken);
    }

    static void dialog(android.app.Dialog dialog) {
        if (running.isEmpty() || dialog.getWindow() == null) return;
        each(plugin -> plugin.onDialog(dialog, dialog.getWindow().getDecorView()));
    }

    /** One button of the share menu and the plugin it belongs to. */
    static final class Shared {
        final String id, label;
        final int number;

        Shared(String id, int number, String label) {
            this.id = id;
            this.number = number;
            this.label = label;
        }
    }

    /** The bottom panel's tabs, gathered once. */
    static volatile List<Shared> tabs = new ArrayList<>();

    private interface Names {
        String[] of(Plugin plugin);
    }

    static List<Shared> shareActions() {
        return list(Plugin::shareActions);
    }

    static List<Shared> menuItems() {
        return list(Plugin::menuItems);
    }

    private static List<Shared> list(Names asked) {
        List<Shared> found = new ArrayList<>();
        each(plugin -> {
            String[] names = asked.of(plugin);
            if (names == null) return;
            for (Running one : running) {
                if (one.plugin != plugin) continue;
                for (int i = 0; i < names.length; i++) found.add(new Shared(one.id, i, names[i]));
            }
        });
        return found;
    }

    static void menu(Activity activity, Shared item, android.widget.LinearLayout page) {
        one(item.id, plugin -> plugin.onMenu(activity, item.number, page));
    }

    static void tab(Activity activity, Shared item) {
        one(item.id, plugin -> plugin.onTab(activity, item.number));
    }

    private static void one(String id, Call call) {
        for (Running one : running) {
            if (!one.id.equals(id)) continue;
            try {
                call.to(one.plugin);
            } catch (Throwable broken) {
                drop(one, broken);
            }
        }
    }

    private static Object send(String from, String to, Object message) {
        for (Running one : running) {
            if (!one.id.equals(to)) continue;
            try {
                return one.plugin.onMessage(from, message);
            } catch (Throwable broken) {
                drop(one, broken);
            }
        }
        return null;
    }

    /** True when the plugin keeps the screen it was given. */
    static boolean share(Activity activity, Shared action, String text) {
        for (Running one : running) {
            if (!one.id.equals(action.id)) continue;
            try {
                return one.plugin.onShare(activity, action.number, text);
            } catch (Throwable broken) {
                drop(one, broken);
            }
        }
        return false;
    }

    /** The share menu has our entry only while there is something behind it. */
    private static void offer(Context c) {
        int state = shareActions().isEmpty()
                ? android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                : android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        android.content.ComponentName entry = new android.content.ComponentName(c.getPackageName(),
                "cat.kitsune.tube.ShareActivity");
        try {
            if (c.getPackageManager().getComponentEnabledSetting(entry) != state) {
                c.getPackageManager().setComponentEnabledSetting(entry, state,
                        android.content.pm.PackageManager.DONT_KILL_APP);
            }
        } catch (RuntimeException absent) {
            Log.w(TAG, "share entry", absent);
        }
    }

    private static java.lang.ref.WeakReference<Activity> front = new java.lang.ref.WeakReference<>(null);

    static Activity front() {
        return front.get();
    }

    static void screen(Activity activity) {
        front = new java.lang.ref.WeakReference<>(activity);
        each(plugin -> plugin.onScreen(activity));
    }

    static void playback(String id, String title, boolean playing, long position) {
        if (id == null || running.isEmpty()) return;
        if (playing && !id.equals(lastVideo)) {
            lastVideo = id;
            each(plugin -> plugin.onVideo(id, title));
        }
        each(plugin -> plugin.onPlayback(id, playing, position));
    }

    static CharSequence text(CharSequence text) {
        if (!texts || text == null) return text;
        for (Running one : running) {
            if (!one.text) continue;
            try {
                CharSequence changed = one.plugin.onText(text);
                if (changed != null) text = changed;
            } catch (Throwable broken) {
                drop(one, broken);
            }
        }
        return text;
    }
}
