/*
 * KitsuTube (GPL-3.0). Snow falling over the interface, but not over a video that fills the screen.
 */
package cat.kitsune.tube;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import java.util.Random;
import java.util.WeakHashMap;

final class Snow extends View {

    static boolean on(Context c) { return Style.prefs(c).getBoolean("snow", false); }
    static int amount(Context c) { return Style.prefs(c).getInt("snow_amount", 80); }
    static int speed(Context c) { return Style.prefs(c).getInt("snow_speed", 100); }

    private static final int MOST = 250;
    private static final WeakHashMap<View, Snow> falls = new WeakHashMap<>();
    /** The video fills the screen: a panel opened over it gets no snow either. */
    private static boolean full;

    /** `main` is a screen's own window, the one a video can be in. */
    static void attach(View root, boolean main) {
        if (!(root instanceof ViewGroup)) return;
        Snow snow = falls.get(root);
        if (!on(root.getContext())) {
            if (snow != null) {
                ((ViewGroup) root).getOverlay().remove(snow);
                falls.remove(root);
            }
            return;
        }
        if (snow == null) {
            Snow made = new Snow(root.getContext(), main);
            falls.put(root, made);
            ((ViewGroup) root).getOverlay().add(made);
            made.layout(0, 0, root.getWidth(), root.getHeight());
            root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> made.layout(0, 0, r - l, b - t));
            snow = made;
        }
        snow.invalidate();
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[][] flakes = new float[MOST][5];
    private final float unit;
    private final boolean main;
    private long looked, last;
    private float fallen;

    private Snow(Context context, boolean main) {
        super(context);
        this.main = main;
        unit = context.getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        Random random = new Random(12);
        for (float[] flake : flakes) {
            // across, down, size, how fast, where in its sway
            flake[0] = random.nextFloat();
            flake[1] = random.nextFloat();
            flake[2] = 1.2f + random.nextFloat() * 2.3f;
            flake[3] = 0.6f + random.nextFloat() * 0.8f;
            flake[4] = random.nextFloat() * 6.28f;
        }
    }

    private boolean overVideo() {
        View root = getRootView();
        View video = Glow.find(root);
        // only the activity's own window can hold the video
        if (video != null) {
            full = video.getHeight() >= root.getHeight() * 0.75f
                    || root.getWidth() > root.getHeight() && video.getWidth() >= root.getWidth() * 0.7f;
        } else if (main) {
            full = false;
        }
        return full;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        if (now - looked > 400) {
            looked = now;
            overVideo();
        }
        if (full) {
            last = 0;
            postInvalidateDelayed(400);
            return;
        }
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        // time that passed, not frames: the fall is the same on every screen
        if (last != 0) fallen += Math.min(50, now - last) * speed(getContext()) / 100f;
        last = now;
        paint.setColor(Style.night(getContext()) ? 0xFFFFFFFF : 0xFF8FAFD6);
        int count = Math.min(MOST, amount(getContext()));
        for (int i = 0; i < count; i++) {
            float[] f = flakes[i];
            float room = h + 20 * unit;
            float y = (f[1] * room + fallen * f[3] * 0.045f * unit) % room - 10 * unit;
            float x = f[0] * w + (float) Math.sin(fallen * 0.0012f * f[3] + f[4]) * 14 * unit;
            paint.setAlpha((int) (90 + 40 * f[2]));
            canvas.drawCircle(x, y, f[2] * unit, paint);
        }
        // thirty times a second is enough for snow, and leaves the screen free to scroll
        postInvalidateDelayed(33);
    }
}
