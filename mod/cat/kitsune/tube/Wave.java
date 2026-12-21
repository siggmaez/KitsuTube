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

/**
 * The played part of the player's bar as a Material 3 wave, in the colour the user chose.
 * The hook hands every rectangle the bar draws to this class; the grey ones are drawn as they were.
 */
public final class Wave {

    private static final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path path = new Path();
    private static boolean told;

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

    /** True when this rectangle was the played one and has been drawn as a wave. */
    private static boolean wave(Canvas canvas, float left, float top, float right, float bottom, Paint paint) {
        Context c = Watch.context;
        float height = bottom - top, width = right - left;
        seen(c, width, height, paint);
        if (c == null || height <= 0 || width < height * 2 || !Style.prefs(c).getBoolean("wave", true)
                || !played(paint)) {
            return false;
        }
        float dp = c.getResources().getDisplayMetrics().density;
        float length = 22 * dp, high = 2.2f * dp, middle = (top + bottom) / 2;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeWidth(Math.max(2.5f * dp, Math.min(height, 4 * dp)));
        line.setColor(Style.accent(c));
        path.rewind();
        // the phase comes from the place on the screen, so pieces of one bar (chapters) join up
        for (float x = left; ; x = Math.min(x + 2 * dp, right)) {
            float y = middle + high * (float) Math.sin(2 * Math.PI * x / length);
            if (x == left) path.moveTo(x, y);
            else path.lineTo(x, y);
            if (x >= right) break;
        }
        canvas.drawPath(path, line);
        if (!told) {
            told = true;
            android.util.Log.i("KitsuTube", "wave: drawn " + (int) width + "x" + (int) height);
        }
        return true;
    }

    private static final java.util.HashSet<String> kinds = new java.util.HashSet<>();

    /** For "Логи": each kind of piece the bar draws, once. */
    private static void seen(Context c, float width, float height, Paint paint) {
        if (kinds.size() >= 30) return;
        String kind = "h=" + (int) height + (width < height * 2 ? " short" : "") + (paint == null ? " drawable"
                : " colour=" + Integer.toHexString(paint.getColor()) + (paint.getShader() != null ? " shader" : ""));
        if (kinds.add(kind)) {
            android.util.Log.i("KitsuTube", "bar: " + kind + " w=" + (int) width
                    + " wave=" + (c != null && Style.prefs(c).getBoolean("wave", true)));
        }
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
