/*
 * KitsuTube (GPL-3.0). The badges shown beside a channel's name: the creator's,
 * a friend's, a supporter's and a tester's. The list comes from KitsuTube's server.
 */
package cat.kitsune.tube;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.BoringLayout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristic;
import android.text.TextPaint;
import android.text.style.ReplacementSpan;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class Badges {

    static final String[] KINDS = {"creator", "friend", "supporter", "tester", "helper", "player"};
    static final String[] TITLES = {"Создатель", "Друг создателя", "Саппортер", "Тестер", "Помог с разработкой", "Шах и мат"};
    static final String[] ABOUT = {
            "С короной. Только у того, кто сделал KitsuTube; получить его нельзя",
            "Красный. Друзьям создателя: выдаётся лично им",
            "Фиолетовый. Тем, кто поддерживает проект. Выдаёт создатель",
            "Зелёный. Тем, кто проверяет новые версии и присылает отчёты об ошибках. Выдаёт создатель",
            "Оранжевый. Тем, кто помог делать мод: кодом, идеями или рисунками. Выдаёт создатель",
            "За мини-игру: пройдите «Шахматы Mittens», поставьте ей мат и нажмите «Забрать бейджик»"};

    private static final long EVERY = 30L * 60 * 1000;
    private static final String SERVER = "https://kitsutube.sonic-nurali.workers.dev";

    // handle (lower case) -> its kinds, up to four, and the channel's name -> the same
    private static volatile Map<String, int[]> handles = new HashMap<>(), names = new HashMap<>();
    // the channel's name -> its handle: a status is kept by handle, a video shows the name
    private static volatile Map<String, String> owners = new HashMap<>();
    private static final Bitmap[] pictures = new Bitmap[KINDS.length];
    private static volatile boolean on = true;
    private static long asked = -EVERY;

    static boolean enabled(Context c) {
        return Style.prefs(c).getBoolean("badges", true) && Auth.allows(c);
    }

    /** Called when a screen of YouTube comes back: takes the list again if it is old. */
    static void refresh(Context c) {
        Context app = c.getApplicationContext();
        on = enabled(app);
        if (on) Stars.refresh(app);
        if (handles.isEmpty() && names.isEmpty()) read(Style.prefs(app).getString("badges_list", null));
        long now = SystemClock.elapsedRealtime();
        if (!on || now - asked < EVERY) return;
        asked = now;
        new Thread(() -> {
            try {
                HttpURLConnection link = (HttpURLConnection) new URL(SERVER + "/badges").openConnection();
                link.setConnectTimeout(10000);
                link.setReadTimeout(10000);
                link.setRequestProperty("User-Agent", "KitsuTube");
                try (InputStream in = link.getInputStream()) {
                    String text = new String(in.readAllBytes(), "UTF-8");
                    if (read(text)) Style.prefs(app).edit().putString("badges_list", text).apply();
                    android.util.Log.i("KitsuTube", "badges: list taken, " + handles.size() + " channels");
                } finally {
                    link.disconnect();
                }
            } catch (Exception offline) {
                android.util.Log.w("KitsuTube", "badges: " + offline);
                asked = -EVERY; // try again the next time
            }
        }, "kitsutube-badges").start();
    }

    private static boolean read(String text) {
        if (text == null) return false;
        try {
            JSONArray all = new JSONObject(text).getJSONArray("badges");
            Map<String, int[]> byHandle = new HashMap<>(), byName = new HashMap<>();
            Map<String, String> who = new HashMap<>();
            for (int i = 0; i < all.length(); i++) {
                JSONObject one = all.getJSONObject(i);
                int[] kind = kinds(one);
                if (kind.length == 0) continue;
                byHandle.put(one.getString("h").toLowerCase(Locale.ROOT), kind);
                String name = one.optString("n", "");
                if (name.length() >= 3) {
                    byName.put(name, kind);
                    who.put(name, one.getString("h").toLowerCase(Locale.ROOT));
                }
            }
            handles = byHandle;
            names = byName;
            owners = who;
            return true;
        } catch (Exception broken) {
            return false;
        }
    }

    /** "ks" lists all of a channel's badges; "k", the first of them, is what older lists have. */
    private static int[] kinds(JSONObject one) {
        JSONArray all = one.optJSONArray("ks");
        int[] found = new int[4];
        int n = 0;
        for (int i = 0; i < (all == null ? 1 : all.length()) && n < 4; i++) {
            int kind = index(all == null ? one.optString("k") : all.optString(i));
            if (kind >= 0) found[n++] = kind;
        }
        return java.util.Arrays.copyOf(found, n);
    }

    /** The next look at the screen takes the list again. */
    static void forget() {
        asked = -EVERY;
    }

    static int index(String kind) {
        for (int i = 0; i < KINDS.length; i++) if (KINDS[i].equals(kind)) return i;
        return -1;
    }

    /** The picture of a badge, read from the app once. */
    static Bitmap picture(Context c, int kind) {
        synchronized (pictures) {
            if (pictures[kind] == null) {
                try (InputStream in = c.getAssets().open("kitsutube/badge_" + KINDS[kind] + ".png")) {
                    pictures[kind] = BitmapFactory.decodeStream(in);
                } catch (Exception missing) {
                    return null;
                }
            }
            return pictures[kind];
        }
    }

    // ------------------------------------------------------------ in the text

    /**
     * The text with a badge after each channel it names, or null when it names none. A channel is
     * named as @handle anywhere in the text, or as its name on its own ("Blender") or at the start
     * of the feed's line ("Blender      1.2M views   3y ago": the name, then a run of spaces).
     */
    private static SpannableStringBuilder decorate(Context c, CharSequence text, int start, int end) {
        if (!on || c == null || text == null || end - start < 3 || end - start > 400
                || (handles.isEmpty() && names.isEmpty() && Stars.empty())) {
            return null;
        }
        SpannableStringBuilder with = null;
        // @handles anywhere in the text, found from the back so earlier places stay where they are
        for (int i = end - 1; i >= start; i--) {
            if (text.charAt(i) != '@') continue;
            int stop = i + 1;
            while (stop < end && isHandle(text.charAt(stop))) stop++;
            if (stop - i < 4) continue;
            String handle = text.subSequence(i + 1, stop).toString().toLowerCase(Locale.ROOT);
            int[] kind = Stars.with(handle, handles.get(handle));
            if (kind == null) continue;
            if (with == null) with = new SpannableStringBuilder(text);
            put(c, with, stop, kind);
            title(with, i, Stars.title(handle), Title.belongsBelow(text.subSequence(start, end).toString()));
        }
        if (with != null || names.isEmpty()) return with;
        String line = text.subSequence(start, end).toString();
        int gap = line.indexOf("  ");
        int stop = gap > 0 && gap <= 60 ? gap : (line.length() <= 60 ? line.length() : -1);
        if (stop < 0) return null;
        String name = line.substring(0, stop).trim();
        int[] kind = names.get(name);
        if (kind == null) return null;
        String owner = owners.get(name);
        if (owner != null) kind = Stars.with(owner, kind);
        with = new SpannableStringBuilder(text);
        int at = start + line.indexOf(name);
        put(c, with, at + name.length(), kind);
        if (owner != null) title(with, at, Stars.title(owner), Title.belongsBelow(line));
        return with;
    }

    /**
     * Stands in for StaticLayout.Builder.obtain wherever YouTube lays out text
     * (see tooling/Hook.java): a name it knows gets its badge after it.
     */
    public static StaticLayout.Builder obtain(CharSequence text, int start, int end, TextPaint paint, int width) {
        // plugins change whole texts only: a part of one cannot grow or shrink in place
        if (text != null && start == 0 && end == text.length()) {
            text = Plugins.text(text);
            end = text.length();
        }
        SpannableStringBuilder with = decorate(Watch.context, text, start, end);
        CharSequence shown = Letters.dress(with != null ? with : text);
        if (shown == text) return StaticLayout.Builder.obtain(text, start, end, paint, width);
        return StaticLayout.Builder.obtain(shown, start, end + (shown.length() - text.length()), paint, width);
    }

    /*
     * Stand-ins for BoringLayout.isBoring: a one-line text would be laid out past the call above, so
     * while texts are being changed none is called boring.
     */
    public static BoringLayout.Metrics isBoring(CharSequence text, TextPaint paint) {
        return Letters.dresses() ? null : BoringLayout.isBoring(text, paint);
    }

    public static BoringLayout.Metrics isBoring(CharSequence text, TextPaint paint, BoringLayout.Metrics into) {
        return Letters.dresses() ? null : BoringLayout.isBoring(text, paint, into);
    }

    public static BoringLayout.Metrics isBoring(CharSequence text, TextPaint paint,
            TextDirectionHeuristic direction, boolean spacing, BoringLayout.Metrics into) {
        return Letters.dresses() ? null : BoringLayout.isBoring(text, paint, direction, spacing, into);
    }

    /** Stands in for Layout.getDesiredWidth: the width of a text counts its badge too. */
    public static float getDesiredWidth(CharSequence text, TextPaint paint) {
        text = Plugins.text(text);
        SpannableStringBuilder with = text == null ? null : decorate(Watch.context, text, 0, text.length());
        return android.text.Layout.getDesiredWidth(Letters.dress(with != null ? with : text), paint);
    }

    /** Stands in for StaticLayout.getDesiredWidth(text, start, end, paint). */
    public static float getDesiredWidth(CharSequence text, int start, int end, TextPaint paint) {
        if (text != null && start == 0 && end == text.length()) {
            text = Plugins.text(text);
            end = text.length();
        }
        SpannableStringBuilder with = text == null ? null : decorate(Watch.context, text, start, end);
        CharSequence shown = Letters.dress(with != null ? with : text);
        if (shown == text) return android.text.Layout.getDesiredWidth(text, start, end, paint);
        return android.text.Layout.getDesiredWidth(shown, start, end + (shown.length() - text.length()), paint);
    }

    /** Stands in for TextView.setText(CharSequence): the same text, with a badge after a name it knows. */
    public static void setText(android.widget.TextView view, CharSequence text) {
        text = Plugins.text(text);
        if (text != null) {
            SpannableStringBuilder with = decorate(view.getContext(), text, 0, text.length());
            if (with != null) text = with;
        }
        view.setText(Letters.dress(text));
    }

    private static boolean isHandle(char c) {
        return Character.isLetterOrDigit(c) || c == '.' || c == '_' || c == '-';
    }

    private static void put(Context c, SpannableStringBuilder text, int at, int[] kinds) {
        // a no-break space, then one character for each badge to be drawn in place of
        text.insert(at, "\u00A0");
        for (int i = 0; i < kinds.length; i++) {
            text.insert(at + 1 + i, "\uFFFC");
            text.setSpan(new Badge(c, kinds[i]), at + 1 + i, at + 2 + i, SpannableStringBuilder.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    /** Puts the status's word over or under a name: the name's first letter carries it. */
    private static void title(SpannableStringBuilder text, int at, String word, boolean below) {
        if (word == null) return;
        int end = at + Character.charCount(Character.codePointAt(text, at));
        text.setSpan(new Title(word, below), at, end, SpannableStringBuilder.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Drawn in the text, a little taller than the letters. */
    private static final class Badge extends ReplacementSpan {
        private final Context context;
        private final int kind;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

        Badge(Context context, int kind) {
            this.context = context;
            this.kind = kind;
        }

        @Override
        public int getSize(Paint p, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            return Math.round(p.getTextSize() * 1.35f);
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y,
                         int bottom, Paint p) {
            Bitmap picture = picture(context, kind);
            if (picture == null) return;
            float size = p.getTextSize() * 1.25f;
            // the crown makes the creator's badge a little taller than the others
            float lift = kind == 0 ? size * 0.12f : size * 0.02f;
            RectF into = new RectF(x, y + size * 0.14f - size - lift, x + size, y + size * 0.14f - lift);
            canvas.drawBitmap(picture, null, into, paint);
        }
    }
}
