/*
 * KitsuTube (GPL-3.0). The weather outside, for the greeting. Asked of wttr.in, which guesses the
 * city from the address the request comes from: nothing else is sent, and only the sky and the
 * temperature are kept. At most once an hour, only while the mod's settings are open.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

final class Weather {

    private static final long HOUR = 3_600_000L;
    private static long asked;

    static boolean on(Activity activity) {
        return Style.prefs(activity).getBoolean("weather", true);
    }

    /** A line about the sky as last seen, or null when it was long ago or says nothing worth a greeting. */
    static String line(Activity activity) {
        SharedPreferences prefs = Style.prefs(activity);
        if (!on(activity) || System.currentTimeMillis() - prefs.getLong("weather_at", 0) > 3 * HOUR) return null;
        int code = prefs.getInt("weather_code", 0), degrees = prefs.getInt("weather_temp", 10);
        switch (code) {
            case 200: case 386: case 389: case 392: case 395:
                return Ai.t("За окном гроза, самое время остаться дома", "Thunder outside, a good time to stay in");
            case 176: case 263: case 266: case 281: case 284: case 293: case 296: case 299: case 302:
            case 305: case 308: case 311: case 314: case 353: case 356: case 359:
                return Ai.t("За окном дождь, уютный вечер гарантирован", "Rain outside, stay cosy");
            case 179: case 182: case 185: case 227: case 230: case 317: case 320: case 323: case 326:
            case 329: case 332: case 335: case 338: case 350: case 362: case 365: case 368: case 371:
            case 374: case 377:
                return Ai.t("За окном снег", "It is snowing outside");
            case 143: case 248: case 260:
                return Ai.t("Туманно сегодня", "Foggy today");
            default:
                if (degrees <= -15) return Ai.t("Мороз " + degrees + "°, грейтесь", degrees + "° out there, keep warm");
                if (degrees >= 28) return Ai.t("Жара +" + degrees + "°, не забудьте про воду",
                        degrees + "° and hot, drink some water");
                if (code == 113) return Ai.t("Ясная погода за окном", "Clear skies outside");
                return null;
        }
    }

    /** Asks again when the last answer is an hour old; {@code then} runs when a new one is in. */
    static void refresh(Activity activity, Runnable then) {
        SharedPreferences prefs = Style.prefs(activity);
        long now = System.currentTimeMillis();
        if (!on(activity) || now - prefs.getLong("weather_at", 0) < HOUR || now - asked < 60_000) return;
        asked = now;
        Thread thread = new Thread(() -> {
            HttpURLConnection link = null;
            try {
                link = (HttpURLConnection) new URL("https://wttr.in/?format=j1").openConnection();
                link.setConnectTimeout(5000);
                link.setReadTimeout(8000);
                link.setRequestProperty("User-Agent", "KitsuTube");
                ByteArrayOutputStream all = new ByteArrayOutputStream();
                try (InputStream in = link.getInputStream()) {
                    byte[] part = new byte[8192];
                    for (int n; (n = in.read(part)) > 0 && all.size() < 1_000_000; ) all.write(part, 0, n);
                }
                JSONObject answer = new JSONObject(all.toString("UTF-8"));
                if (answer.has("data")) answer = answer.getJSONObject("data");
                JSONObject sky = answer.getJSONArray("current_condition").getJSONObject(0);
                prefs.edit().putInt("weather_code", sky.getInt("weatherCode"))
                        .putInt("weather_temp", sky.getInt("temp_C"))
                        .putLong("weather_at", System.currentTimeMillis()).apply();
                activity.runOnUiThread(() -> {
                    if (!activity.isFinishing() && !activity.isDestroyed()) then.run();
                });
            } catch (Exception silent) { // no weather is not worth telling anyone about
                android.util.Log.w("KitsuTube", "weather: " + silent.getClass().getSimpleName());
            } finally {
                if (link != null) link.disconnect();
            }
        }, "kitsu-weather");
        thread.start();
    }
}
