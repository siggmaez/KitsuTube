/*
 * KitsuTube (GPL-3.0).
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.content.Context;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import java.util.HashSet;

/**
 * Every other way the app has of cutting a picture round comes through here. A call that makes a
 * circle of an avatar's size gets the chosen shape; everything else is passed on as it was. The
 * first time each place does it, "Логи" is told where, so that it is known which one draws what.
 */
public final class Circles {

    private static final Path shaped = new Path();
    private static final HashSet<String> told = new HashSet<>(), seen = new HashSet<>();

    // ------------------------------------------------------------------ clips

    public static boolean clipPath(Canvas canvas, Path path) {
        live = canvas.isHardwareAccelerated();
        float[] c = circle(path);
        return c != null && use("clip", c[2]) ? canvas.clipPath(shape(c[0], c[1], c[2])) : canvas.clipPath(path);
    }

    // ------------------------------------------- drawing with a picture as paint

    public static void drawPath(Canvas canvas, Path path, Paint paint) {
        live = canvas.isHardwareAccelerated();
        float[] c = circle(path);
        if (c != null && picture(paint) && use("path", c[2])) canvas.drawPath(shape(c[0], c[1], c[2]), paint);
        else if (c == null || picture(paint) || !Buttons.round(canvas, c[0], c[1], c[2], paint)) canvas.drawPath(path, paint);
    }

    public static void drawCircle(Canvas canvas, float x, float y, float r, Paint paint) {
        live = canvas.isHardwareAccelerated();
        // a picture as paint, or a mask: a circle that fills its own bitmap exactly
        boolean mask = x == r && y == r && canvas.getWidth() == Math.round(2 * r) && canvas.getHeight() == canvas.getWidth();
        if ((picture(paint) || mask) && use(mask ? "mask" : "circle", r)) canvas.drawPath(shape(x, y, r), paint);
        else if (picture(paint) || mask || !Buttons.round(canvas, x, y, r, paint)) canvas.drawCircle(x, y, r, paint);
    }

    public static void drawRoundRect(Canvas canvas, RectF box, float rx, float ry, Paint paint) {
        live = canvas.isHardwareAccelerated();
        float r = box.width() / 2;
        if (picture(paint) && round(box.width(), box.height(), rx) && use("round", r)) {
            canvas.drawPath(shape(box.centerX(), box.centerY(), r), paint);
        } else if (picture(paint) || !round(box.width(), box.height(), rx)
                || !Buttons.round(canvas, box.centerX(), box.centerY(), r, paint)) {
            float corner = Buttons.corner(box.width(), box.height(), rx, paint);
            canvas.drawRoundRect(box, corner, corner == rx ? ry : corner, paint);
        }
    }

    public static void drawRoundRect(Canvas canvas, float left, float top, float right, float bottom, float rx,
            float ry, Paint paint) {
        live = canvas.isHardwareAccelerated();
        float r = (right - left) / 2;
        if (picture(paint) && round(right - left, bottom - top, rx) && use("round", r)) {
            canvas.drawPath(shape(left + r, top + r, r), paint);
        } else if (picture(paint) || !round(right - left, bottom - top, rx)
                || !Buttons.round(canvas, left + r, top + r, r, paint)) {
            float corner = Buttons.corner(right - left, bottom - top, rx, paint);
            canvas.drawRoundRect(left, top, right, bottom, corner, corner == rx ? ry : corner, paint);
        }
    }

    public static void drawOval(Canvas canvas, RectF box, Paint paint) {
        live = canvas.isHardwareAccelerated();
        float r = box.width() / 2;
        boolean even = Math.abs(box.width() - box.height()) < 2;
        if (picture(paint) && even && use("oval", r)) {
            canvas.drawPath(shape(box.centerX(), box.centerY(), r), paint);
        } else if (picture(paint) || !even || !Buttons.round(canvas, box.centerX(), box.centerY(), r, paint)) {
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
        live = true;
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
        if (told.size() < 30 && seen.size() < 40 && seen.add(kind + (int) r)) {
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
        // a picture that is cut once and kept cannot turn, so it stays upright
        boolean spin = live && Style.prefs(c).getBoolean("avatar_spin", false);
        Shapes.make(shaped, Shapes.shape(c), x, y, r, spin);
        if (spin) turn();
        return shaped;
    }

    // ---------------------------------------------------------------- turning

    private static boolean live, ticking;
    private static Handler handler;

    /** While shapes turn, the views that hold pictures are drawn again for every frame. */
    private static void turn() {
        if (ticking) return;
        ticking = true;
        if (handler == null) handler = new Handler(Looper.getMainLooper());
        handler.postDelayed(Circles::frame, 32);
    }

    private static void frame() {
        ticking = false;
        Context c = Watch.context;
        if (c == null || Shapes.shape(c) == 0 || !Style.prefs(c).getBoolean("avatar_spin", false)) return;
        Activity screen = Plugins.front();
        boolean shown = screen != null && screen.hasWindowFocus();
        if (shown) {
            long now = SystemClock.uptimeMillis();
            if (now - looked > 700) {
                looked = now;
                pictures.clear();
                find(screen.getWindow().getDecorView(), pictures);
            }
            for (View view : pictures) {
                if (!view.isShown()) continue;
                view.invalidate();
                view.invalidateOutline();
            }
        }
        ticking = true;
        // nothing to turn under a screen that is not in front: look again later
        handler.postDelayed(Circles::frame, shown && !pictures.isEmpty() ? 50 : 500);
    }

    private static final java.util.ArrayList<View> pictures = new java.util.ArrayList<>();
    private static long looked;

    private static void find(View view, java.util.ArrayList<View> into) {
        if (view.getVisibility() != View.VISIBLE) return;
        int w = view.getWidth(), h = view.getHeight();
        if (w == h && Shapes.avatar(w / 2f)) into.add(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) find(group.getChildAt(i), into);
        }
    }
}
