/*
 * KitsuTube (GPL-3.0).
 */
package cat.kitsune.tube;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import java.util.ArrayList;

/**
 * The played part of the player's bar as a Material 3 wave, in the colour the user chose.
 * The hook hands every rectangle the bar draws to this class; the grey ones are drawn as they were.
 */
public final class Wave {

    private static final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path path = new Path();

    public static void drawRect(Canvas canvas, Rect r, Paint paint) {
        if (!wave(canvas, r.left, r.top, r.right, r.bottom, paint)) canvas.drawRect(r, paint);
    }

    public static void drawRect(Canvas canvas, float left, float top, float right, float bottom, Paint paint) {
        if (!wave(canvas, left, top, right, bottom, paint)) canvas.drawRect(left, top, right, bottom, paint);
    }

    public static void drawRoundRect(Canvas canvas, float left, float top, float right, float bottom,
            float rx, float ry, Paint paint) {
        if (!wave(canvas, left, top, right, bottom, paint)) {
            canvas.drawRoundRect(left, top, right, bottom, rx, ry, paint);
        }
    }

    public static void drawRect(Canvas canvas, RectF r, Paint paint) {
        if (!wave(canvas, r.left, r.top, r.right, r.bottom, paint)) canvas.drawRect(r, paint);
    }

    public static void drawRoundRect(Canvas canvas, RectF r, float rx, float ry, Paint paint) {
        if (!wave(canvas, r.left, r.top, r.right, r.bottom, paint)) canvas.drawRoundRect(r, rx, ry, paint);
    }

    /** The gradient pieces of the bar are drawables of their own: they are the played part. */
    public static void draw(Drawable piece, Canvas canvas) {
        Rect b = piece.getBounds();
        if (!wave(canvas, b.left, b.top, b.right, b.bottom, null)) piece.draw(canvas);
    }

    static final String[] LENGTHS = {"Редкие", "Обычные", "Частые", "Очень частые"};
    static final String[] HEIGHTS = {"Низкая", "Обычная", "Высокая", "Очень высокая"};
    private static final float[] LENGTH_DP = {40, 22, 14, 9};
    private static final float[] HIGH_DP = {1.4f, 2.6f, 4.2f, 6f};

    /** The played pieces seen in this pass over the bar, as left, right, middle, height. */
    private static final ArrayList<float[]> pending = new ArrayList<>();
    private static final Rect clip = new Rect();

    static float lengthPx(Context c) {
        return LENGTH_DP[length(c)] * c.getResources().getDisplayMetrics().density;
    }

    static float highPx(Context c) {
        return HIGH_DP[high(c)] * c.getResources().getDisplayMetrics().density;
    }

    static int length(Context c) {
        return Style.prefs(c).getInt("wave_length", 1);
    }

    static int high(Context c) {
        return Style.prefs(c).getInt("wave_high", 1);
    }

    /** True when this rectangle was the played one: it is kept, to be drawn as a wave above the rest. */
    private static boolean wave(Canvas canvas, float left, float top, float right, float bottom, Paint paint) {
        Context c = Watch.context;
        float height = bottom - top;
        seen++;
        if (paint != null && paint.getShader() == null && paint.getAlpha() > 0) {
            last = " " + (int) left + "," + (int) top + "-" + (int) right + "," + (int) bottom + " #"
                    + Integer.toHexString(paint.getColor());
            if (played(paint) && right - left >= height * 2) strong = last;
        }
        report(c, canvas);
        if (c != null) Skips.bar(canvas, c, left, top, right, bottom);
        if (c == null || height <= 0 || right - left < height * 2 || !Style.prefs(c).getBoolean("wave", true)
                || paint != null && paint.getXfermode() != null || !played(paint)) {
            return false;
        }
        // a gradient piece can be wider than what shows of it
        if (canvas.getClipBounds(clip)) {
            left = Math.max(left, clip.left);
            right = Math.min(right, clip.right);
        }
        kept++;
        if (right > left) pending.add(new float[] {left, right, (top + bottom) / 2, height});
        return true;
    }

    /** The knob is drawn after the bar's lines: the wave goes over the lines and under the knob. */
    public static void drawCircle(Canvas canvas, float x, float y, float radius, Paint paint) {
        flush(canvas);
        canvas.drawCircle(x, y, radius, paint);
    }

    /** The end of the bar's drawing, for when it has no knob. */
    public static void restore(Canvas canvas) {
        flush(canvas);
        canvas.restore();
    }

    private static int seen, kept, flushed;
    private static long reported;
    private static String last = "", strong = "";

    /** While the bar is being looked into: every two seconds, what has reached this class. */
    private static void report(Context c, Canvas canvas) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (c == null || now - reported < 2000) return;
        reported = now;
        android.util.Log.i("KitsuTube", "bar: pieces " + seen + ", waved " + kept + ", ends " + flushed
                + ", wave " + Style.prefs(c).getBoolean("wave", true) + ", canvas " + canvas.getWidth() + "x"
                + canvas.getHeight() + (canvas.isHardwareAccelerated() ? " hw" : " sw") + ", last" + last
                + ", strong" + strong);
    }

    private static void flush(Canvas canvas) {
        Context c = Watch.context;
        flushed++;
        report(c, canvas);
        if (c == null) return;
        if (pending.isEmpty()) {
            Skips.marks(canvas, c);
            return;
        }
        float dp = c.getResources().getDisplayMetrics().density;
        float length = LENGTH_DP[length(c)] * dp, high = HIGH_DP[high(c)] * dp;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setColor(Style.accent(c));
        for (float[] piece : pending) {
            float left = piece[0], right = piece[1], middle = piece[2];
            line.setStrokeWidth(Math.max(2.5f * dp, Math.min(piece[3], 4 * dp)));
            path.rewind();
            // the phase comes from the place on the screen, so pieces of one bar (chapters) join up
            for (float x = left; ; x = Math.min(x + dp, right)) {
                float y = middle + high * (float) Math.sin(2 * Math.PI * x / length);
                if (x == left) path.moveTo(x, y);
                else path.lineTo(x, y);
                if (x >= right) break;
            }
            canvas.drawPath(path, line);
        }
        pending.clear();
        Skips.marks(canvas, c);
    }

    /** The played part is painted in a strong colour or a gradient; the rest is grey. */
    private static boolean played(Paint paint) {
        if (paint == null) return true;
        if (paint.getShader() != null) return true;
        float[] hsv = new float[3];
        Color.colorToHSV(paint.getColor(), hsv);
        return paint.getAlpha() > 200 && hsv[1] > 0.45f && hsv[2] > 0.3f;
    }
}
