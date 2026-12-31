/*
 * KitsuTube (GPL-3.0). The style on YouTube's own buttons: the round ones take a shape (a cookie,
 * a burst, a square...), the long ones the corners of the style. They arrive here from Circles,
 * which stands in for the calls YouTube draws them with.
 */
package cat.kitsune.tube;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.Log;

final class Buttons {

    private static final Path shaped = new Path();
    private static boolean toldRound, toldLong;

    /** The shape of the round buttons, one of Shapes.NAMES; 0 leaves them round. */
    static int shape(Context c) {
        int chosen = Style.prefs(c).getInt("button_shape", -1);
        return chosen >= 0 && chosen < Shapes.NAMES.length ? chosen : usual(Style.get(c));
    }

    /** What each style does when no shape was picked. */
    static int usual(int style) {
        switch (style) {
            case Style.MATERIAL: return 5; // the nine-sided cookie
            case Style.NEUMO:
            case Style.ACRYLIC:
            case Style.TERMINAL: return 1; // a square
            default: return 0;
        }
    }

    /** The corner of the long buttons in dp; negative leaves YouTube's own. */
    private static float corner(int style) {
        switch (style) {
            case Style.NEUMO: return 12f;
            case Style.ACRYLIC: return 6f;
            case Style.TERMINAL: return 2f;
            default: return -1f;
        }
    }

    /** A solid fill: not a picture, not a ring such as a spinner's. */
    private static boolean solid(Paint paint) {
        return paint != null && paint.getStyle() == Paint.Style.FILL && paint.getShader() == null
                && paint.getAlpha() > 0;
    }

    /** Draws the circle as the chosen shape when it is a button's size; false to draw it as it was. */
    static boolean round(Canvas canvas, float x, float y, float r, Paint paint) {
        Context c = Watch.context;
        if (c == null || !solid(paint)) return false;
        float side = 2 * r / c.getResources().getDisplayMetrics().density;
        // smaller are dots and switches, larger are not buttons
        if (side < 30 || side > 80) return false;
        int shape = shape(c);
        if (shape == 0) return false;
        synchronized (shaped) {
            Shapes.make(shaped, shape, x, y, r, false);
            canvas.drawPath(shaped, paint);
        }
        if (!toldRound) {
            toldRound = true;
            Log.i("KitsuTube", "button: round " + (int) side + "dp, shape " + shape);
        }
        return true;
    }

    /** The corner a long button is to have, in px, or the one it asked for. */
    static float corner(float width, float height, float radius, Paint paint) {
        Context c = Watch.context;
        if (c == null || !solid(paint) || radius < height / 2 - 1 || width < height * 1.25f) return radius;
        float dp = c.getResources().getDisplayMetrics().density;
        if (height < 24 * dp || height > 56 * dp) return radius;
        float own = corner(Style.get(c));
        if (own < 0) return radius;
        if (!toldLong) {
            toldLong = true;
            Log.i("KitsuTube", "button: long " + (int) (width / dp) + "x" + (int) (height / dp) + "dp");
        }
        return own * dp;
    }
}
