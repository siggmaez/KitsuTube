/*
 * KitsuTube (GPL-3.0).
 */
package cat.kitsune.tube;

import android.content.Context;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.Log;
import java.util.HashSet;

/**
 * Every other way the app has of cutting a picture round comes through here. A call that makes a
 * circle of an avatar's size gets the chosen shape; everything else is passed on as it was. The
 * first time each place does it, "Логи" is told where, so that it is known which one draws what.
 */
public final class Circles {

    private static final Path shaped = new Path();
    private static final HashSet<String> told = new HashSet<>();

    // ------------------------------------------------------------------ clips

    public static boolean clipPath(Canvas canvas, Path path) {
        float[] c = circle(path);
        return c != null && use("clip", c[2]) ? canvas.clipPath(shape(c[0], c[1], c[2])) : canvas.clipPath(path);
    }

    // ------------------------------------------- drawing with a picture as paint

    public static void drawPath(Canvas canvas, Path path, Paint paint) {
        float[] c = picture(paint) ? circle(path) : null;
        if (c != null && use("path", c[2])) canvas.drawPath(shape(c[0], c[1], c[2]), paint);
        else canvas.drawPath(path, paint);
    }

    public static void drawCircle(Canvas canvas, float x, float y, float r, Paint paint) {
        // a picture as paint, or a mask: a circle that fills its own bitmap exactly
        boolean mask = x == r && y == r && canvas.getWidth() == Math.round(2 * r) && canvas.getHeight() == canvas.getWidth();
        if ((picture(paint) || mask) && use(mask ? "mask" : "circle", r)) canvas.drawPath(shape(x, y, r), paint);
        else canvas.drawCircle(x, y, r, paint);
    }

    public static void drawRoundRect(Canvas canvas, RectF box, float rx, float ry, Paint paint) {
        float r = box.width() / 2;
        if (picture(paint) && round(box.width(), box.height(), rx) && use("round", r)) {
            canvas.drawPath(shape(box.centerX(), box.centerY(), r), paint);
        } else {
            canvas.drawRoundRect(box, rx, ry, paint);
        }
    }

    public static void drawRoundRect(Canvas canvas, float left, float top, float right, float bottom, float rx,
            float ry, Paint paint) {
        float r = (right - left) / 2;
        if (picture(paint) && round(right - left, bottom - top, rx) && use("round", r)) {
            canvas.drawPath(shape(left + r, top + r, r), paint);
        } else {
            canvas.drawRoundRect(left, top, right, bottom, rx, ry, paint);
        }
    }

    public static void drawOval(Canvas canvas, RectF box, Paint paint) {
        float r = box.width() / 2;
        if (picture(paint) && Math.abs(box.width() - box.height()) < 2 && use("oval", r)) {
            canvas.drawPath(shape(box.centerX(), box.centerY(), r), paint);
        } else {
            canvas.drawOval(box, paint);
        }
    }

    // --------------------------------------------------------------- outlines

    public static void setOval(Outline outline, int left, int top, int right, int bottom) {
        float r = (right - left) / 2f;
        if (right - left == bottom - top && use("outline oval", r)) outline(outline, left + r, top + r, r);
        else outline.setOval(left, top, right, bottom);
    }

    public static void setOval(Outline outline, Rect box) {
        setOval(outline, box.left, box.top, box.right, box.bottom);
    }

    public static void setRoundRect(Outline outline, int left, int top, int right, int bottom, float radius) {
        float r = (right - left) / 2f;
        if (round(right - left, bottom - top, radius) && use("outline round", r)) {
            outline(outline, left + r, top + r, r);
        } else {
            outline.setRoundRect(left, top, right, bottom, radius);
        }
    }

    public static void setRoundRect(Outline outline, Rect box, float radius) {
        setRoundRect(outline, box.left, box.top, box.right, box.bottom, radius);
    }

    public static void setPath(Outline outline, Path path) {
        float[] c = circle(path);
        if (c != null && use("outline path", c[2])) outline(outline, c[0], c[1], c[2]);
        else outline.setPath(path);
    }

    public static void setConvexPath(Outline outline, Path path) {
        setPath(outline, path);
    }

    private static void outline(Outline outline, float x, float y, float r) {
        outline.setPath(shape(x, y, r));
    }

    // ----------------------------------------------------------------- common

    private static boolean picture(Paint paint) {
        return paint != null && paint.getShader() instanceof BitmapShader;
    }

    private static boolean round(float width, float height, float radius) {
        return Math.abs(width - height) < 2 && radius >= width / 2 - 1;
    }

    /** A path that is a circle of an avatar's size, however it was built: centre and radius. */
    static float[] circle(Path path) {
        RectF box = new RectF();
        path.computeBounds(box, true);
        float r = box.width() / 2;
        if (Math.abs(box.width() - box.height()) > 2 || !Shapes.avatar(r)) return null;
        float how = new PathMeasure(path, true).getLength() / (float) (2 * Math.PI * r);
        return how > 0.97f && how < 1.03f ? new float[] {box.centerX(), box.centerY(), r} : null;
    }

    /** Whether this circle is to be reshaped; says once where it is made. */
    private static boolean use(String kind, float r) {
        Context c = Watch.context;
        if (c == null || !Shapes.avatar(r)) return false;
        if (told.size() < 30) {
            StackTraceElement[] stack = new Throwable().getStackTrace();
            for (StackTraceElement at : stack) {
                if (at.getClassName().startsWith("cat.kitsune.")) continue;
                String where = kind + " at " + at.getClassName() + "." + at.getMethodName();
                synchronized (told) {
                    if (told.add(where)) {
                        Log.i("KitsuTube", "circle: " + where + " " + (int) (2 * r) + "px, shape " + Shapes.shape(c));
                    }
                }
                break;
            }
        }
        return Shapes.shape(c) != 0;
    }

    private static Path shape(float x, float y, float r) {
        Context c = Watch.context;
        Shapes.make(shaped, Shapes.shape(c), x, y, r, false);
        return shaped;
    }
}
