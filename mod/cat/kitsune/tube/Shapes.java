/*
 * KitsuTube (GPL-3.0).
 */
package cat.kitsune.tube;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.WeakHashMap;

/**
 * Other shapes for the round avatars of the lists. The image drawable of the lists (xnr in
 * 21.35.448) hands the calls that make its circle to this class. With "Круг" every call is
 * passed on as it was.
 */
public final class Shapes {

    static final String[] NAMES = {"Круг", "Квадрат", "Вспышка", "Треугольник", "Печенье 4", "Печенье 9",
            "Печенье 12", "Клевер", "Цветок", "Солнце", "Пятиугольник", "Ромб", "Арка", "Сердце", "Пилюля",
            "Наклонный"};

    /** With inward corners: before Android 13 such an outline cannot clip. */
    private static boolean concave(int shape) {
        return shape == 2 || shape >= 4 && shape <= 9 || shape == 13;
    }

    /** Paths that were made as a circle of an avatar's size: centre and radius. */
    private static final WeakHashMap<Path, float[]> circles = new WeakHashMap<>();
    private static final WeakHashMap<Drawable, Runnable> turning = new WeakHashMap<>();
    private static final Path shaped = new Path();
    private static final Matrix turn = new Matrix();
    private static Handler handler;

    // ---- the newer renderer of the lists: a layer clipped by an outline (PaintUnitLayer)

    /** Outlines that were made as a circle of an avatar's size: centre and radius. */
    private static final WeakHashMap<android.graphics.Outline, float[]> outlines = new WeakHashMap<>();
    /** The layers whose shape is turning, with the outline each one has. */
    private static final WeakHashMap<android.graphics.RenderNode, android.graphics.Outline> spinning =
            new WeakHashMap<>();
    private static boolean ticking, said, saidImage;

    public static void setPath(android.graphics.Outline outline, Path path) {
        float[] circle = circle(path);
        Context c = Watch.context;
        synchronized (outlines) {
            if (circle == null) outlines.remove(outline);
            else outlines.put(outline, circle);
        }
        if (circle != null && c != null && shape(c) != 0) {
            outlineOf(c, outline, circle);
        } else {
            outline.setPath(path);
        }
    }

    public static void setRoundRect(android.graphics.Outline outline, int left, int top, int right, int bottom,
            float radius) {
        Context c = Watch.context;
        float r = (right - left) / 2f;
        boolean round = Math.abs((right - left) - (bottom - top)) < 2 && radius >= r - 1 && avatar(r);
        float[] circle = round ? new float[] {left + r, top + r, r} : null;
        synchronized (outlines) {
            if (circle == null) outlines.remove(outline);
            else outlines.put(outline, circle);
        }
        if (circle != null && c != null && shape(c) != 0) {
            outlineOf(c, outline, circle);
        } else {
            outline.setRoundRect(left, top, right, bottom, radius);
        }
    }

    public static boolean setOutline(android.graphics.RenderNode node, android.graphics.Outline outline) {
        boolean changed = node.setOutline(outline);
        Context c = Watch.context;
        boolean round;
        synchronized (outlines) {
            round = outlines.containsKey(outline);
            if (round) spinning.put(node, outline);
            else spinning.remove(node);
        }
        if (round && c != null) tick();
        return changed;
    }

    /** The software drawing of the same layer. */
    public static boolean clipPath(Canvas canvas, Path path) {
        float[] circle = circle(path);
        Context c = Watch.context;
        if (circle == null || c == null || shape(c) == 0) return canvas.clipPath(path);
        synchronized (outlines) {
            make(shaped, shape(c), circle[0], circle[1], circle[2], Style.prefs(c).getBoolean("avatar_spin", false));
            return canvas.clipPath(shaped);
        }
    }

    private static void outlineOf(Context c, android.graphics.Outline outline, float[] circle) {
        int shape = shape(c);
        // before Android 13 an outline with inward corners does not clip
        if (concave(shape) && android.os.Build.VERSION.SDK_INT < 33) shape = 1;
        synchronized (outlines) {
            make(shaped, shape, circle[0], circle[1], circle[2], Style.prefs(c).getBoolean("avatar_spin", false));
            outline.setPath(shaped);
        }
        if (!said) {
            said = true;
            android.util.Log.i("KitsuTube", "avatar shape: on a layer, " + (int) (2 * circle[2]) + "px");
        }
    }

    /** A path that is a circle of an avatar's size, however it was built: centre and radius. */
    private static float[] circle(Path path) {
        RectF box = new RectF();
        path.computeBounds(box, true);
        float r = box.width() / 2;
        if (Math.abs(box.width() - box.height()) > 2 || !avatar(r)) return null;
        float round = new android.graphics.PathMeasure(path, true).getLength() / (float) (2 * Math.PI * r);
        return round > 0.97f && round < 1.03f ? new float[] {box.centerX(), box.centerY(), r} : null;
    }

    /** While shapes turn, the outlines are made again for every frame. */
    private static void tick() {
        Context c = Watch.context;
        if (ticking || c == null || shape(c) == 0 || !Style.prefs(c).getBoolean("avatar_spin", false)) return;
        ticking = true;
        if (handler == null) handler = new Handler(Looper.getMainLooper());
        handler.postDelayed(Shapes::turnAll, 32);
    }

    private static void turnAll() {
        ticking = false;
        Context c = Watch.context;
        if (c == null || shape(c) == 0 || !Style.prefs(c).getBoolean("avatar_spin", false)) return;
        boolean any = false;
        synchronized (outlines) {
            for (java.util.Map.Entry<android.graphics.RenderNode, android.graphics.Outline> one
                    : new java.util.ArrayList<>(spinning.entrySet())) {
                float[] circle = outlines.get(one.getValue());
                if (circle == null || !one.getKey().hasDisplayList()) continue;
                outlineOf(c, one.getValue(), circle);
                one.getKey().setOutline(one.getValue());
                any = true;
            }
        }
        android.app.Activity screen = Plugins.front();
        // nothing turns under a screen that is not shown
        if (!any || screen == null || !screen.getWindow().getDecorView().isShown()
                || !screen.hasWindowFocus()) return;
        screen.getWindow().getDecorView().invalidate();
        tick();
    }

    static int shape(Context c) {
        return Style.prefs(c).getInt("avatar_shape", 0);
    }

    static boolean avatar(float r) {
        Context c = Watch.context;
        if (c == null) return false;
        float side = 2 * r / c.getResources().getDisplayMetrics().density;
        return side >= 18 && side <= 100;
    }

    public static void addCircle(Path path, float x, float y, float r, Path.Direction direction) {
        path.addCircle(x, y, r, direction);
        if (avatar(r)) circles.put(path, new float[] {x, y, r});
    }

    public static void addRoundRect(Path path, RectF box, float rx, float ry, Path.Direction direction) {
        path.addRoundRect(box, rx, ry, direction);
        float r = box.width() / 2;
        // a square whose corners are half its side is a circle too
        if (Math.abs(box.width() - box.height()) < 2 && rx >= r - 1 && avatar(r)) {
            circles.put(path, new float[] {box.centerX(), box.centerY(), r});
        } else {
            circles.remove(path);
        }
    }

    public static boolean clipPath(Canvas canvas, Path path, Drawable owner) {
        float[] circle = circles.get(path);
        if (circle != null && !saidImage) {
            saidImage = true;
            android.util.Log.i("KitsuTube", "avatar shape: on an image, " + (int) (2 * circle[2]) + "px");
        }
        Context c = Watch.context;
        if (circle == null || c == null || shape(c) == 0) return canvas.clipPath(path);
        boolean spin = Style.prefs(c).getBoolean("avatar_spin", false);
        make(shaped, shape(c), circle[0], circle[1], circle[2], spin);
        if (spin) again(owner);
        return canvas.clipPath(shaped);
    }

    public static void drawCircle(Canvas canvas, float x, float y, float r, Paint paint) {
        Context c = Watch.context;
        if (c == null || shape(c) == 0 || !avatar(r)) {
            canvas.drawCircle(x, y, r, paint);
            return;
        }
        make(shaped, shape(c), x, y, r, Style.prefs(c).getBoolean("avatar_spin", false));
        canvas.drawPath(shaped, paint);
    }

    /** The next frame of a turning shape. */
    private static void again(Drawable owner) {
        if (handler == null) handler = new Handler(Looper.getMainLooper());
        Runnable next = turning.get(owner);
        if (next == null) {
            java.lang.ref.WeakReference<Drawable> weak = new java.lang.ref.WeakReference<>(owner);
            next = () -> {
                Drawable d = weak.get();
                if (d != null) d.invalidateSelf();
            };
            turning.put(owner, next);
        }
        handler.removeCallbacks(next);
        handler.postDelayed(next, 32);
    }

    /** The shape inside the circle (x, y, r), written into "shaped". */
    /** A point at a part of a turn from the top. */
    private static float[] point(float x, float y, float far, double turns) {
        double a = Math.PI * 2 * turns - Math.PI / 2;
        return new float[] {x + (float) Math.cos(a) * far, y + (float) Math.sin(a) * far};
    }

    /** Cookies (soft waves) and, with round lobes, the clover and the flower. */
    private static void wavy(Path path, float x, float y, float r, int lobes, float depth, boolean round) {
        int steps = lobes * 24;
        for (int i = 0; i < steps; i++) {
            double a = Math.PI * 2 * i / steps;
            double wave = round ? Math.sqrt(Math.abs(Math.cos(a * lobes / 2))) : (1 + Math.cos(a * lobes)) / 2;
            float[] p = point(x, y, (float) (r * (1 - depth + depth * wave)), (double) i / steps);
            if (i == 0) path.moveTo(p[0], p[1]);
            else path.lineTo(p[0], p[1]);
        }
        path.close();
    }

    /** A polygon with rounded corners. */
    private static void polygon(Path path, float[][] p, float soft) {
        int n = p.length;
        for (int i = 0; i < n; i++) {
            float[] at = p[i], before = p[(i + n - 1) % n], after = p[(i + 1) % n];
            float inX = at[0] + (before[0] - at[0]) * soft, inY = at[1] + (before[1] - at[1]) * soft;
            if (i == 0) path.moveTo(inX, inY);
            else path.lineTo(inX, inY);
            path.quadTo(at[0], at[1], at[0] + (after[0] - at[0]) * soft, at[1] + (after[1] - at[1]) * soft);
        }
        path.close();
    }

    static void make(Path shaped, int shape, float x, float y, float r, boolean spin) {
        shaped.reset();
        if (shape == 0) {
            shaped.addCircle(x, y, r, Path.Direction.CW);
        } else if (shape == 4) {
            wavy(shaped, x, y, r, 4, 0.16f, false);
        } else if (shape == 5) {
            wavy(shaped, x, y, r, 9, 0.11f, false);
        } else if (shape == 6) {
            wavy(shaped, x, y, r, 12, 0.09f, false);
        } else if (shape == 7) {
            wavy(shaped, x, y, r * 1.06f, 4, 0.36f, true);
        } else if (shape == 8) {
            wavy(shaped, x, y, r, 8, 0.22f, true);
        } else if (shape == 9) {
            float[][] p = new float[16][];
            for (int i = 0; i < 16; i++) p[i] = point(x, y, i % 2 == 0 ? r * 1.04f : r * 0.84f, i / 16.0);
            polygon(shaped, p, 0.3f);
        } else if (shape == 10) {
            float[][] p = new float[5][];
            for (int i = 0; i < 5; i++) p[i] = point(x, y + r * 0.08f, r * 1.08f, i / 5.0);
            polygon(shaped, p, 0.18f);
        } else if (shape == 11) {
            polygon(shaped, new float[][] {point(x, y, r * 1.1f, 0), point(x, y, r * 0.92f, 0.25),
                    point(x, y, r * 1.1f, 0.5), point(x, y, r * 0.92f, 0.75)}, 0.2f);
        } else if (shape == 12) {
            float half = spin ? r * 0.76f : r * 0.94f, low = r * 0.2f;
            shaped.addRoundRect(x - half, y - half, x + half, y + half,
                    new float[] {half, half, half, half, low, low, low, low}, Path.Direction.CW);
        } else if (shape == 13) {
            shaped.moveTo(x, y - r * 0.52f);
            shaped.cubicTo(x + r * 0.42f, y - r * 1.16f, x + r * 1.3f, y - r * 0.64f, x + r * 0.96f, y + r * 0.08f);
            shaped.cubicTo(x + r * 0.76f, y + r * 0.48f, x + r * 0.24f, y + r * 0.82f, x, y + r * 0.98f);
            shaped.cubicTo(x - r * 0.24f, y + r * 0.82f, x - r * 0.76f, y + r * 0.48f, x - r * 0.96f, y + r * 0.08f);
            shaped.cubicTo(x - r * 1.3f, y - r * 0.64f, x - r * 0.42f, y - r * 1.16f, x, y - r * 0.52f);
            shaped.close();
        } else if (shape == 14) {
            shaped.addRoundRect(x - r * 1.08f, y - r * 0.74f, x + r * 1.08f, y + r * 0.74f, r * 0.74f, r * 0.74f,
                    Path.Direction.CW);
            turn.setRotate(-45, x, y);
            shaped.transform(turn);
        } else if (shape == 15) {
            float k = spin ? 0.8f : 0.96f;
            polygon(shaped, new float[][] {{x - r * 0.72f * k, y - r * k}, {x + r * k, y - r * k},
                    {x + r * 0.72f * k, y + r * k}, {x - r * k, y + r * k}}, 0.2f);
        } else if (shape == 1) {
            // a turning square is smaller, so that its corners stay inside
            float half = spin ? r * 0.78f : r;
            float corner = r * 0.26f;
            shaped.addRoundRect(x - half, y - half, x + half, y + half, corner, corner, Path.Direction.CW);
        } else if (shape == 2) {
            for (int i = 0; i < 20; i++) {
                double a = Math.PI * i / 10 - Math.PI / 2;
                float far = i % 2 == 0 ? r : r * 0.76f;
                float px = x + (float) Math.cos(a) * far, py = y + (float) Math.sin(a) * far;
                if (i == 0) shaped.moveTo(px, py);
                else shaped.lineTo(px, py);
            }
            shaped.close();
        } else {
            float far = spin ? r : r * 1.15f;
            float middle = spin ? y : y + r * 0.14f;
            float[][] p = new float[3][];
            for (int i = 0; i < 3; i++) {
                double a = Math.PI * 2 * i / 3 - Math.PI / 2;
                p[i] = new float[] {x + (float) Math.cos(a) * far, middle + (float) Math.sin(a) * far};
            }
            for (int i = 0; i < 3; i++) {
                float[] at = p[i], before = p[(i + 2) % 3], after = p[(i + 1) % 3];
                float inX = at[0] + (before[0] - at[0]) * 0.14f, inY = at[1] + (before[1] - at[1]) * 0.14f;
                float outX = at[0] + (after[0] - at[0]) * 0.14f, outY = at[1] + (after[1] - at[1]) * 0.14f;
                if (i == 0) shaped.moveTo(inX, inY);
                else shaped.lineTo(inX, inY);
                shaped.quadTo(at[0], at[1], outX, outY);
            }
            shaped.close();
        }
        if (spin) {
            turn.setRotate(SystemClock.uptimeMillis() % 6000 * 0.06f, x, y);
            shaped.transform(turn);
        }
    }
}
