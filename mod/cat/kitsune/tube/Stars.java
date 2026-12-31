/*
 * KitsuTube (GPL-3.0). Statuses bought with Telegram Stars (server/stars, docs/MOD-INTEGRATION.md).
 * The list of who has one is taken from the Worker and believed only when its signature holds.
 * While KEY is empty the whole thing is switched off.
 */
package cat.kitsune.tube;

import android.content.Context;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class Stars {

    static final String SERVER = "https://kitsutube-stars.sonic-nurali.workers.dev";
    /** The public half of the key the Worker signs with (scripts/gen-keys.mjs). Not a secret. */
    static final String KEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEZQhRg1G8OcTgmhHJP3gdhF3THrwI9nyWSYDm5BtmCo50eM7O/JZmco3ovZp1/ls3VJaq8K5DvGnH6fqf+CE3pg==";
    /** The bot's user name without "@"; with it the code can be sent by a press. */
    static final String BOT = "kitsupay1_bot";

    private static final long EVERY = 10L * 60 * 1000;

    // handle (lower case) -> the rank of its status: 1 supporter, 2 VIP, 3 premium
    private static volatile Map<String, Integer> ranks = new HashMap<>();
    private static long asked = -EVERY;

    private Stars() {
    }

    static boolean enabled() {
        return !KEY.isEmpty();
    }

    static boolean empty() {
        return ranks.isEmpty();
    }

    static int rank(String handle) {
        Integer r = ranks.get(handle);
        return r == null ? 0 : r;
    }

    /** The word shown by a channel's name: VIP and premium have one, a supporter has none. */
    static String title(String handle) {
        int r = rank(handle);
        return r >= 3 ? "Premium" : r == 2 ? "VIP" : null;
    }

    /** A channel's badges with the supporter's added when its status gives one. */
    static int[] with(String handle, int[] kinds) {
        if (rank(handle) < 1) return kinds;
        int supporter = Badges.index("supporter");
        if (kinds == null) return new int[]{supporter};
        for (int kind : kinds) if (kind == supporter) return kinds;
        if (kinds.length >= 4) return kinds;
        int[] more = java.util.Arrays.copyOf(kinds, kinds.length + 1);
        more[kinds.length] = supporter;
        return more;
    }

    static void refresh(Context c) {
        if (!enabled()) return;
        Context app = c.getApplicationContext();
        if (ranks.isEmpty()) read(Style.prefs(app).getString("stars_list", null), Style.prefs(app).getString("stars_sign", ""));
        long now = SystemClock.elapsedRealtime();
        if (now - asked < EVERY) return;
        asked = now;
        new Thread(() -> {
            try {
                HttpURLConnection link = open("/v1/badges");
                String etag = Style.prefs(app).getString("stars_etag", "");
                if (!etag.isEmpty() && !ranks.isEmpty()) link.setRequestProperty("If-None-Match", etag);
                try {
                    if (link.getResponseCode() == 304) return;
                    String text = body(link), sign = link.getHeaderField("x-signature");
                    if (read(text, sign)) {
                        Style.prefs(app).edit().putString("stars_list", text).putString("stars_sign", sign)
                                .putString("stars_etag", String.valueOf(link.getHeaderField("etag"))).apply();
                        Log.i("KitsuTube", "stars: list taken, " + ranks.size() + " channels");
                    } else {
                        Log.w("KitsuTube", "stars: the list's signature is wrong");
                    }
                } finally {
                    link.disconnect();
                }
            } catch (Exception offline) {
                Log.w("KitsuTube", "stars: " + offline.getClass().getSimpleName());
                asked = -EVERY;
            }
        }, "kitsutube-stars").start();
    }

    private static boolean read(String text, String sign) {
        if (text == null || !signed(text, sign)) return false;
        try {
            JSONArray all = new JSONObject(text).getJSONArray("badges");
            Map<String, Integer> found = new HashMap<>();
            for (int i = 0; i < all.length(); i++) {
                JSONObject one = all.getJSONObject(i);
                String tier = one.optString("tier");
                int r = "premium".equals(tier) ? 3 : "vip".equals(tier) ? 2 : "supporter".equals(tier) ? 1 : 0;
                if (r > 0) found.put(one.getString("uid").toLowerCase(Locale.ROOT), r);
            }
            ranks = found;
            return true;
        } catch (Exception broken) {
            return false;
        }
    }

    private static boolean signed(String text, String sign) {
        if (sign == null || sign.isEmpty()) return false;
        try {
            Signature check = Signature.getInstance("SHA256withECDSA");
            check.initVerify(KeyFactory.getInstance("EC")
                    .generatePublic(new X509EncodedKeySpec(Base64.decode(KEY, Base64.DEFAULT))));
            check.update(text.getBytes(StandardCharsets.UTF_8));
            return check.verify(Base64.decode(sign, Base64.DEFAULT));
        } catch (Exception broken) {
            return false;
        }
    }

    /** A one-time code for a channel, to be sent to the bot. Call off the main thread. */
    static String code(String typed) throws Exception {
        // the server writes a handle bare and in small letters: send and compare it that way
        String handle = typed.trim().replaceFirst("^.*@", "").toLowerCase(Locale.ROOT);
        HttpURLConnection link = open("/v1/link/start");
        try {
            link.setRequestMethod("POST");
            link.setDoOutput(true);
            link.setRequestProperty("Content-Type", "application/json");
            try (OutputStream out = link.getOutputStream()) {
                out.write(new JSONObject().put("uid", handle).toString().getBytes(StandardCharsets.UTF_8));
            }
            int status = link.getResponseCode();
            if (status != 200) throw new java.io.IOException("сервер ответил " + status);
            String text = body(link);
            if (!signed(text, link.getHeaderField("x-signature"))) throw new java.io.IOException("подпись не сошлась");
            JSONObject answer = new JSONObject(text);
            // an answer kept from before, or one about somebody else, is not this one
            if (!handle.equalsIgnoreCase(answer.getString("uid"))) throw new java.io.IOException("чужой ответ");
            return answer.getString("code");
        } finally {
            link.disconnect();
        }
    }

    private static HttpURLConnection open(String path) throws Exception {
        HttpURLConnection link = (HttpURLConnection) new URL(SERVER + path).openConnection();
        link.setConnectTimeout(10000);
        link.setReadTimeout(10000);
        link.setRequestProperty("User-Agent", "KitsuTube");
        return link;
    }

    private static String body(HttpURLConnection link) throws Exception {
        try (InputStream in = link.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
