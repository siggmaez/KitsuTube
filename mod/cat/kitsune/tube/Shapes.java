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

    static final String[] NAMES = {"Круг", "Квадрат", "Вспышка", "Треугольник"};

    /** Paths that were made as a circle of an avatar's size: centre and radius. */
    private static final WeakHashMap<Path, float[]> circles = new WeakHashMap<>();
    private static final WeakHashMap<Drawable, Runnable> turning = new WeakHashMap<>();
    private static final Path shaped = new Path();
    private static final Matrix turn = new Matrix();
    private static Handler handler;

    static int shape(Context c) {
        return Style.prefs(c).getInt("avatar_shape", 0);
    }

    private static boolean avatar(float r) {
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
        Context c = Watch.context;
        if (circle == null || c == null || shape(c) == 0) return canvas.clipPath(path);
        boolean spin = Style.prefs(c).getBoolean("avatar_spin", false);
        make(shape(c), circle[0], circle[1], circle[2], spin);
        if (spin) again(owner);
        return canvas.clipPath(shaped);
    }

    public static void drawCircle(Canvas canvas, float x, float y, float r, Paint paint) {
        Context c = Watch.context;
        if (c == null || shape(c) == 0 || !avatar(r)) {
            canvas.drawCircle(x, y, r, paint);
            return;
        }
        make(shape(c), x, y, r, Style.prefs(c).getBoolean("avatar_spin", false));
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
    private static void make(int shape, float x, float y, float r, boolean spin) {
        shaped.reset();
        if (shape == 1) {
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
