/*
 * KitsuTube (GPL-3.0).
 */
package cat.kitsune.tube;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/** A drawn sample of what the chosen setting does, at the top of its page. */
final class Preview extends View {

    static final int AVATAR = 0, WAVE = 1, CAPTIONS = 2, TILE = 3;

    private int tile;
    private boolean chosen;

    private final int what;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float dp;

    Preview(Context context, int what) {
        super(context);
        this.what = what;
        this.dp = context.getResources().getDisplayMetrics().density;
    }

    /** One shape to pick, with its name. */
    static Preview tile(Context context, int shape, boolean chosen) {
        Preview view = new Preview(context, TILE);
        view.tile = shape;
        view.chosen = chosen;
        view.setContentDescription(Shapes.NAMES[shape]);
        return view;
    }

    private void tile(Canvas canvas, Context c, float w, float h, int accent) {
        boolean night = (getResources().getConfiguration().uiMode & 48) == 32;
        paint.setColor(chosen ? (accent & 0x00FFFFFF) | 0x33000000 : night ? 0x14FFFFFF : 0x0D000000);
        canvas.drawRoundRect(0, 0, w, h, 20 * dp, 20 * dp, paint);
        paint.setColor(chosen ? accent : night ? 0xFFC9C5D0 : 0xFF5F5B66);
        Shapes.make(path, tile, w / 2, 34 * dp, 21 * dp, false);
        canvas.drawPath(path, paint);
        paint.setTextSize(11 * dp);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(Shapes.NAMES[tile], w / 2, h - 10 * dp, paint);
    }

    @Override
    protected void onMeasure(int width, int height) {
        setMeasuredDimension(MeasureSpec.getSize(width), Math.round((what == WAVE ? 96 : what == TILE ? 84 : 132) * dp));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Context c = getContext();
        float w = getWidth(), h = getHeight();
        int accent = Style.accent(c) | 0xFF000000;
        paint.reset();
        paint.setAntiAlias(true);
        if (what == TILE) {
            tile(canvas, c, w, h, accent);
            return;
        }
        // a dark card, like the player
        paint.setColor(0xFF17161B);
        canvas.drawRoundRect(0, 0, w, h, 24 * dp, 24 * dp, paint);
        if (what == AVATAR) avatar(canvas, c, w, h, accent);
        else if (what == WAVE) wave(canvas, c, w, h, accent);
        else captions(canvas, c, w, h, accent);
    }

    /** Three round pictures in the chosen shape, one of them large. */
    private void avatar(Canvas canvas, Context c, float w, float h, int accent) {
        int shape = Shapes.shape(c);
        boolean spin = Style.prefs(c).getBoolean("avatar_spin", false) && shape != 0;
        float[][] at = {{w * 0.5f, h / 2, 46 * dp}, {w * 0.2f, h / 2, 24 * dp}, {w * 0.8f, h / 2, 24 * dp}};
        for (float[] one : at) {
            canvas.save();
            float x = one[0], y = one[1], r = one[2];
            if (shape == 0) {
                path.reset();
                path.addCircle(x, y, r, Path.Direction.CW);
            } else {
                Shapes.make(path, shape, x, y, r, spin);
            }
            canvas.clipPath(path);
            paint.setShader(new LinearGradient(x - r, y - r, x + r, y + r, accent, 0xFF4B2A8A, Shader.TileMode.CLAMP));
            canvas.drawRect(x - r, y - r, x + r, y + r, paint);
            // a head and shoulders, as on an avatar
            paint.setShader(null);
            paint.setColor(0xFFFFFFFF);
            canvas.drawCircle(x, y - r * 0.18f, r * 0.32f, paint);
            canvas.drawOval(x - r * 0.6f, y + r * 0.22f, x + r * 0.6f, y + r * 1.3f, paint);
            canvas.restore();
        }
        if (spin) postInvalidateDelayed(32);
    }

    private void wave(Canvas canvas, Context c, float w, float h, int accent) {
        boolean on = Style.prefs(c).getBoolean("wave", true);
        float left = 20 * dp, right = w - 20 * dp, middle = h / 2, played = left + (right - left) * 0.62f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(4 * dp);
        paint.setColor(0xFF6E6A74);
        canvas.drawLine(played, middle, right, middle, paint);
        paint.setColor(accent);
        path.reset();
        float length = Wave.lengthPx(c), high = on ? Wave.highPx(c) : 0;
        float moved = SystemClock.uptimeMillis() % 100000 * 0.02f * dp;
        for (float x = left; ; x = Math.min(x + dp, played)) {
            float y = middle + high * (float) Math.sin(2 * Math.PI * (x - moved) / length);
            if (x == left) path.moveTo(x, y);
            else path.lineTo(x, y);
            if (x >= played) break;
        }
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(played, middle, 7 * dp, paint);
        if (on) postInvalidateDelayed(32);
    }

    private void captions(Canvas canvas, Context c, float w, float h, int accent) {
        int choice = Subtitles.choice(c);
        int[] look = Subtitles.look(c, choice);
        String words = "Так выглядят субтитры";
        paint.setTextSize(18 * dp);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
        float half = paint.measureText(words) / 2 + 10 * dp, x = w / 2, y = h / 2 + 6 * dp;
        // a bright patch behind, to show what the style does over a picture
        paint.setShader(new LinearGradient(0, 0, w, h, 0xFF7FB7E8, 0xFF9CCB7A, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(12 * dp, 12 * dp, w - 12 * dp, h - 12 * dp, 16 * dp, 16 * dp, paint);
        paint.setShader(null);
        if (look == null) look = new int[] {0xC0000000, 0, 0xFF000000, 0, 0xFFFFFFFF};
        if ((look[0] >>> 24) != 0) {
            paint.setColor(look[0]);
            canvas.drawRoundRect(x - half, y - 22 * dp, x + half, y + 9 * dp, 4 * dp, 4 * dp, paint);
        }
        if (look[3] == 1) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3 * dp);
            paint.setColor(look[2]);
            canvas.drawText(words, x, y, paint);
            paint.setStyle(Paint.Style.FILL);
        } else if (look[3] == 2) {
            paint.setShadowLayer(3 * dp, dp, dp, look[2]);
        }
        paint.setColor(look[4]);
        canvas.drawText(words, x, y, paint);
        paint.clearShadowLayer();
    }
}
