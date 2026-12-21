/*
 * KitsuTube (GPL-3.0). Tells when a newer release is out on GitHub.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Log;

import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

final class Updates {

    static final String VERSION = "0.9.21";

    private static final String LATEST = "https://api.github.com/repos/siggmaez/KitsuTube/releases/latest";
    private static final String PAGE = "https://github.com/siggmaez/KitsuTube/releases/latest";
    private static final String STORE = "cat.narezany.kitsunetstore";
    private static final String CATALOG = "https://kitsunet-badges.sonic-nurali.workers.dev/store/catalog";
    /** KitsuTube's number in KitsuStore, used when the catalogue cannot be read. */
    private static final int STORE_ID = 2;
    private static final long OFTEN = 6 * 3600 * 1000L;
    private static boolean busy, shown;

    static final class Release {
        String version, name, notes;
        int storeId = STORE_ID;
    }

    private Updates() {
    }

    /** The latest release, or null when there is none. Not on the main thread. */
    static Release latest() throws Exception {
        JSONObject found = get(LATEST);
        if (found == null) return null;
        Release release = new Release();
        release.version = found.getString("tag_name").replaceFirst("^v", "");
        release.name = found.isNull("name") ? "" : found.optString("name").trim();
        release.notes = found.isNull("body") ? "" : found.optString("body");
        return release;
    }

    /** The JSON at an address, or null when there is nothing there. */
    private static JSONObject get(String address) throws Exception {
        HttpURLConnection link = (HttpURLConnection) new URL(address).openConnection();
        link.setRequestProperty("User-Agent", "KitsuTube");
        link.setConnectTimeout(10000);
        link.setReadTimeout(10000);
        int code = link.getResponseCode();
        if (code == 404) return null;
        if (code != 200) throw new java.io.IOException("сервер ответил " + code);
        try (InputStream in = link.getInputStream()) {
            return new JSONObject(new String(Plugins.all(in), StandardCharsets.UTF_8));
        }
    }

    private static int storeId(String packageName) {
        try {
            org.json.JSONArray apps = get(CATALOG).getJSONArray("apps");
            for (int i = 0; i < apps.length(); i++) {
                JSONObject app = apps.getJSONObject(i);
                if (packageName.equals(app.optString("pkg"))) return app.getInt("id");
            }
        } catch (Exception unread) {
            Log.w("KitsuTube", "store catalogue", unread);
        }
        return STORE_ID;
    }

    /** KitsuTube's page in KitsuStore; the release page when the store is not installed. */
    static void download(Activity activity, int id) {
        Intent store = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(STORE, STORE + ".ui.MainActivity")
                .putExtra("open", "app/" + id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        try {
            activity.startActivity(store);
        } catch (ActivityNotFoundException | SecurityException missing) {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PAGE)));
        }
    }

    /** Whether version a comes after version b: 0.10.0 is after 0.9.0. */
    static boolean newer(String a, String b) {
        String[] one = a.split("\\."), two = b.split("\\.");
        for (int i = 0; i < Math.max(one.length, two.length); i++) {
            int x = part(one, i), y = part(two, i);
            if (x != y) return x > y;
        }
        return false;
    }

    private static int part(String[] parts, int at) {
        if (at >= parts.length) return 0;
        String digits = parts[at].replaceFirst("\\D.*", "");
        return digits.isEmpty() || digits.length() > 6 ? 0 : Integer.parseInt(digits);
    }

    /** When a YouTube screen comes to the front: look now and then, ask once per run. */
    static void check(Activity activity) {
        SharedPreferences own = Style.prefs(activity);
        if (busy || shown || !own.getBoolean("updates", true)) return;
        if (System.currentTimeMillis() - own.getLong("update_checked", 0) < OFTEN) return;
        busy = true;
        new Thread(() -> {
            try {
                Release release = latest();
                own.edit().putLong("update_checked", System.currentTimeMillis()).apply();
                Log.i("KitsuTube", "update check: latest " + (release == null ? "none" : release.version) + ", have " + VERSION);
                if (release == null || !newer(release.version, VERSION)
                        || release.version.equals(own.getString("update_skipped", null))) {
                    return;
                }
                release.storeId = storeId(activity.getPackageName());
                activity.runOnUiThread(() -> offer(activity, release));
            } catch (Exception offline) {
                Log.w("KitsuTube", "update check", offline);
            } finally {
                busy = false;
            }
        }, "kitsutube-update").start();
    }

    private static void offer(Activity activity, Release release) {
        if (shown || activity.isFinishing() || activity.isDestroyed()) return;
        shown = true;
        String notes = release.notes.replaceAll("(?m)^#+\\s*", "").replace("**", "").replace("`", "").trim();
        if (!release.name.isEmpty() && notes.startsWith(release.name)) {
            notes = notes.substring(release.name.length()).trim();
        }
        if (notes.length() > 600) notes = notes.substring(0, 600).trim() + "…";
        StringBuilder words = new StringBuilder("Версия ").append(release.version);
        if (!release.name.isEmpty()) words.append('\n').append(release.name);
        words.append("\n\n").append(notes.isEmpty() ? "Описания у релиза нет." : notes);
        new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Вышло обновление KitsuTube")
                .setMessage(words)
                .setPositiveButton("Скачать", (d, w) -> download(activity, release.storeId))
                .setNegativeButton("Позже", null)
                .setNeutralButton("Пропустить версию", (d, w) -> Style.prefs(activity).edit()
                        .putString("update_skipped", release.version).apply())
                .show();
    }
}
