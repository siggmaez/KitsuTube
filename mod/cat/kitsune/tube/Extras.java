/*
 * KitsuTube (GPL-3.0). The lock, clean links, watch statistics and the things
 * drawn over the app.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.app.Application;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.WeakHashMap;

final class Extras implements Application.ActivityLifecycleCallbacks {

    private static final long DAY = 24L * 3600 * 1000;

    private int started;
    private long since;
    private boolean changing, listening;
    static boolean locked;
    private final WeakHashMap<View, Overlay> overlays = new WeakHashMap<>();

    static void install(Application app) {
        locked = hasPin(app);
        app.registerActivityLifecycleCallbacks(new Extras());
    }

    // ----------------------------------------------------------------- lock

    static boolean hasPin(Context c) {
        return Style.prefs(c).getString("pin", null) != null;
    }

    static void setPin(Context c, String pin) {
        SharedPreferences.Editor edit = Style.prefs(c).edit();
        if (pin == null) edit.remove("pin");
        else edit.putString("pin", digest(pin));
        edit.apply();
    }

    static boolean checkPin(Context c, String pin) {
        return digest(pin).equals(Style.prefs(c).getString("pin", null));
    }

    private static String digest(String pin) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(("kitsutube:" + pin).getBytes(StandardCharsets.UTF_8));
            StringBuilder text = new StringBuilder();
            for (byte one : hash) text.append(String.format("%02x", one & 0xff));
            return text.toString();
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    // ------------------------------------------------------------ statistics

    static String day(int ago) {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(System.currentTimeMillis() - ago * DAY));
    }

    static void count(Context c, String what, int more) {
        SharedPreferences stats = c.getSharedPreferences("kitsutube_stats", Context.MODE_PRIVATE);
        String key = what + day(0);
        stats.edit().putInt(key, stats.getInt(key, 0) + more).apply();
    }

    static int total(Context c, String what, int ago) {
        return c.getSharedPreferences("kitsutube_stats", Context.MODE_PRIVATE).getInt(what + day(ago), 0);
    }

    // ----------------------------------------------------------- clean links

    private static final String[] TRACKING = {"si", "feature", "pp", "app", "source_ve_path", "embeds_referring_euri",
            "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content"};

    /** The same link without what only says who shared it; null when there was nothing to take out. */
    static String clean(String text) {
        if (text == null || !text.matches("https?://\\S+")) return null;
        Uri link = Uri.parse(text);
        String host = link.getHost();
        if (host == null || !(host.equals("youtu.be") || host.equals("youtube.com") || host.endsWith(".youtube.com"))) {
            return null;
        }
        Uri.Builder kept = link.buildUpon().clearQuery();
        boolean cut = false;
        for (String name : link.getQueryParameterNames()) {
            boolean drop = false;
            for (String tracking : TRACKING) drop |= tracking.equals(name);
            if (drop) {
                cut = true;
                continue;
            }
            for (String value : link.getQueryParameters(name)) kept.appendQueryParameter(name, value);
        }
        return cut ? kept.build().toString() : null;
    }

    private void watchClipboard(Context context) {
        if (listening) return;
        listening = true;
        ClipboardManager board = context.getSystemService(ClipboardManager.class);
        board.addPrimaryClipChangedListener(() -> {
            if (!Style.prefs(context).getBoolean("cleanlinks", true)) return;
            ClipData clip = board.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0 || clip.getItemAt(0).getText() == null) return;
            String cleaned = clean(clip.getItemAt(0).getText().toString());
            if (cleaned != null) board.setPrimaryClip(ClipData.newPlainText("link", cleaned));
        });
    }

    // ------------------------------------------------------------- lifecycle

    @Override
    public void onActivityPreCreated(Activity activity, Bundle saved) {
        Skin.attach(activity.getResources());
    }

    @Override
    public void onActivityStarted(Activity activity) {
        if (started++ == 0 && !changing) {
            since = SystemClock.elapsedRealtime();
            if (hasPin(activity)) locked = true;
        }
    }

    @Override
    public void onActivityStopped(Activity activity) {
        changing = activity.isChangingConfigurations();
        if (--started == 0) {
            count(activity, "seconds_", (int) ((SystemClock.elapsedRealtime() - since) / 1000));
            since = SystemClock.elapsedRealtime();
        }
    }

    @Override
    public void onActivityResumed(Activity activity) {
        if (activity instanceof LockActivity) return;
        Watch.context = activity.getApplicationContext();
        watchClipboard(activity.getApplicationContext());
        if (locked && hasPin(activity)) {
            activity.startActivity(new Intent(activity, LockActivity.class));
        }
        Streak.attach(activity.getWindow().getDecorView());
        Snow.attach(activity.getWindow().getDecorView(), true);
        if (activity.getClass().getName().startsWith("cat.kitsune.")) return;
        Skips.screen(activity);
        Chrome.attach(activity);
        Glow.attach(activity);
        Motion.attach(activity);
        Typing.attach(activity.getWindow().getDecorView());
        Voice.attach(activity);
        Badges.refresh(activity);
        Updates.check(activity);
        Plugins.screen(activity);
        overlay(activity);
        if (!locked) News.offer(activity);
    }

    private void overlay(Activity activity) {
        View root = activity.getWindow().getDecorView();
        if (!(root instanceof ViewGroup)) return;
        SharedPreferences own = Style.prefs(activity);
        boolean cat = own.getBoolean("cat", false), dots = own.getBoolean("dots_motion", false);
        boolean burn = own.getBoolean("burn", false);
        int style = Style.get(activity);
        boolean grid = style == Style.DOTS || style == Style.TERMINAL || style == Style.ACRYLIC;
        Overlay over = overlays.get(root);
        if (!cat && !dots && !burn && !grid) {
            if (over != null) {
                ((ViewGroup) root).removeView(over);
                overlays.remove(root);
                root.setTranslationX(0f);
            }
            return;
        }
        if (over == null) {
            over = new Overlay(activity);
            overlays.put(root, over);
            ((ViewGroup) root).addView(over, new ViewGroup.LayoutParams(-1, -1));
        }
        over.set(cat, dots, burn, grid ? style : -1);
    }

    /** Drawn above everything; touches go through it. */
    private static final class Overlay extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float unit;
        private boolean cat, dots, burn;
        private float at;
        private int minute, texture = -1;
        private Paint fill;

        Overlay(Context context) {
            super(context);
            unit = context.getResources().getDisplayMetrics().density;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        /** The style's grain over the whole app; a tiled bitmap, so it costs one draw. */
        private void texture(int style) {
            if (style == texture) return;
            texture = style;
            fill = null;
            if (style < 0) return;
            int side = Math.round((style == Style.DOTS ? 14 : style == Style.TERMINAL ? 4 : 64) * unit);
            Bitmap tile = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
            Canvas on = new Canvas(tile);
            Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
            if (style == Style.DOTS) {
                ink.setColor(0x38808080);
                on.drawCircle(side / 2f, side / 2f, 1.1f * unit, ink);
            } else if (style == Style.TERMINAL) {
                ink.setColor(0x1600FF66);
                on.drawRect(0, 0, side, unit, ink);
            } else {
                java.util.Random random = new java.util.Random(7);
                for (int i = 0; i < side * side / 6; i++) {
                    ink.setColor(random.nextBoolean() ? 0x14FFFFFF : 0x14000000);
                    on.drawPoint(random.nextInt(side), random.nextInt(side), ink);
                }
            }
            fill = new Paint();
            fill.setShader(new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        }

        void set(boolean cat, boolean dots, boolean burn, int style) {
            texture(style);
            this.cat = cat;
            this.dots = dots;
            this.burn = burn;
            bringToFront();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            // not over a video that fills a sideways screen
            if (fill != null && getHeight() > getWidth()) canvas.drawPaint(fill);
            if (dots) {
                paint.setColor(0x80808080);
                for (int i = 1; i <= 5; i++) {
                    float y = getHeight() * i / 6f;
                    canvas.drawCircle(9 * unit, y, 4 * unit, paint);
                    canvas.drawCircle(getWidth() - 9 * unit, y, 4 * unit, paint);
                }
            }
            if (cat) {
                paint.setTextSize(30 * unit);
                paint.setColor(0xFF000000);
                float way = getWidth() + 80 * unit;
                at = (at + unit * 0.9f) % (way * 2);
                boolean back = at > way;
                float x = (back ? way * 2 - at : at) - 40 * unit;
                float y = getHeight() - 110 * unit - 3 * unit * Math.abs((float) Math.sin(at / (9 * unit)));
                canvas.save();
                // the cat looks left, so it is mirrored on the way right
                if (!back) canvas.scale(-1f, 1f, x + 18 * unit, y);
                canvas.drawText("🐈", x, y, paint);
                canvas.restore();
                postInvalidateDelayed(33);
            }
            if (burn) {
                // a few pixels once a minute, so nothing sits on the same ones for hours
                int now = (int) (SystemClock.elapsedRealtime() / 60000);
                if (now != minute) {
                    minute = now;
                    getRootView().setTranslationX((now % 5 - 2) * 1.5f);
                }
                postInvalidateDelayed(30000);
            }
        }
    }

    @Override public void onActivityCreated(Activity a, Bundle b) {}
    @Override public void onActivityPaused(Activity a) { Skips.hide(); Glow.detach(a); Motion.detach(a); Voice.detach(a); }
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
    @Override public void onActivityDestroyed(Activity a) {}
}
