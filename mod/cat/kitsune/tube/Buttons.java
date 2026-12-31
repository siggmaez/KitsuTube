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
import android.graphics.PathMeasure;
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

    /**
     * Draws a long button (a pill) in the style: a cookie's soft waves or a burst's teeth along its
     * edge, or the style's corners. False to draw it as it was.
     */
    static boolean longer(Canvas canvas, float left, float top, float right, float bottom, float radius,
                          Paint paint) {
        Context c = Watch.context;
        float width = right - left, height = bottom - top;
        if (c == null || !solid(paint) || radius < height / 2 - 1 || width < height) return false;
        float dp = c.getResources().getDisplayMetrics().density;
        if (height < 24 * dp || height > 56 * dp) return false;
        int shape = shape(c);
        boolean cookie = shape >= 4 && shape <= 8, burst = shape == 2 || shape == 9;
        float corner = shape == 1 && corner(Style.get(c)) < 0 ? 8f : corner(Style.get(c));
        if (!cookie && !burst && corner < 0) return false;
        synchronized (shaped) {
            if (cookie || burst) {
                wavy(shaped, left, top, right, bottom, height * (burst ? 0.085f : 0.065f),
                        height * (burst ? 0.30f : 0.46f), burst);
                canvas.drawPath(shaped, paint);
            } else {
                canvas.drawRoundRect(left, top, right, bottom, corner * dp, corner * dp, paint);
            }
        }
        if (!toldLong) {
            toldLong = true;
            Log.i("KitsuTube", "button: long " + (int) (width / dp) + "x" + (int) (height / dp) + "dp, shape " + shape);
        }
        return true;
    }

    /** A pill whose edge goes in and out: softly, or in sharp teeth. It stays inside its box. */
    private static void wavy(Path into, float left, float top, float right, float bottom, float deep,
                             float length, boolean sharp) {
        Path pill = new Path();
        float half = (bottom - top) / 2 - deep / 2;
        pill.addRoundRect(left + deep / 2, top + deep / 2, right - deep / 2, bottom - deep / 2, half, half,
                Path.Direction.CW);
        PathMeasure along = new PathMeasure(pill, true);
        float whole = along.getLength();
        int waves = Math.max(6, Math.round(whole / length)), steps = waves * (sharp ? 2 : 12);
        float[] at = new float[2], way = new float[2];
        into.reset();
        for (int i = 0; i < steps; i++) {
            along.getPosTan(whole * i / steps, at, way);
            float out = sharp ? (i % 2 == 0 ? deep / 2 : -deep / 2)
                    : deep / 2 * (float) Math.cos(Math.PI * 2 * i / 12);
            // clockwise on the screen, so the outside is to the left of the way along
            float x = at[0] + way[1] * out, y = at[1] - way[0] * out;
            if (i == 0) into.moveTo(x, y);
            else into.lineTo(x, y);
        }
        into.close();
    }
}
