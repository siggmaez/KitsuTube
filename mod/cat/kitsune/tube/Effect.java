/*
 * KitsuTube (GPL-3.0). What is drawn over the video when a segment is jumped over: a fast-forward,
 * a fire or a glitch. Touches go through it.
 */
package cat.kitsune.tube;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;

import java.util.Random;

final class Effect extends View {

    static final String[] NAMES = {"Без эффекта", "Быстрая перемотка", "Сгорание", "Глитч"};

    static int chosen(Context c) {
        return Style.prefs(c).getInt("sb_effect", 0);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Random random = new Random();
    private final int which;
    private final long seconds;
    /** Played in the settings, where there is no video under it. */
    private final boolean alone;
    private float t;

    private Effect(Context context, long seconds, boolean alone) {
        super(context);
        this.which = chosen(context);
        this.seconds = seconds;
        this.alone = alone;
    }

    static void play(Activity activity, Rect at, long seconds, boolean alone) {
        Effect view = new Effect(activity, seconds, alone);
        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(at.width(), at.height(),
                Gravity.TOP | Gravity.LEFT);
        place.leftMargin = at.left;
        place.topMargin = at.top;
        activity.addContentView(view, place);
        ValueAnimator run = ValueAnimator.ofFloat(0, 1);
        run.setDuration(view.which == 2 ? 1300 : 900);
        run.setInterpolator(new LinearInterpolator());
        run.addUpdateListener(a -> {
            view.t = (float) a.getAnimatedValue();
            view.invalidate();
        });
        run.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
            }
        });
        run.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        canvas.clipRect(0, 0, w, h);
        // comes at once, leaves over the last third
        float fade = t < 0.66f ? 1f : (1f - t) / 0.34f;
        if (alone) canvas.drawColor((int) (fade * 255) << 24 | 0x202028);
        if (which == 1) forward(canvas, w, h, fade);
        else if (which == 2) fire(canvas, w, h, fade);
        else if (which == 3) glitch(canvas, w, h, fade);
    }

    private void forward(Canvas canvas, int w, int h, float fade) {
        paint.setShader(null);
        paint.setColor((int) (fade * 120) << 24);
        canvas.drawRect(0, 0, w, h, paint);
        Random lines = new Random(5);
        paint.setColor((int) (fade * 150) << 24 | 0xFFFFFF);
        for (int i = 0; i < 26; i++) {
            float length = w * (0.08f + lines.nextFloat() * 0.25f);
            float x = w - ((lines.nextFloat() + t * (2 + lines.nextFloat() * 2)) % 1f) * (w + length);
            float y = lines.nextFloat() * h;
            canvas.drawRect(x, y, x + length, y + h * 0.006f, paint);
        }
        float size = h * 0.2f;
        for (int i = 0; i < 3; i++) {
            float x = w / 2f + (i - 1.5f) * size * 0.8f + (t * 3 % 1f) * size * 0.4f;
            path.rewind();
            path.moveTo(x, h * 0.42f - size / 2);
            path.lineTo(x + size * 0.7f, h * 0.42f);
            path.lineTo(x, h * 0.42f + size / 2);
            path.close();
            paint.setColor((int) (fade * (110 + i * 70)) << 24 | 0xFFFFFF);
            canvas.drawPath(path, paint);
        }
        word(canvas, "+" + seconds + " с", w / 2f, h * 0.72f, h * 0.13f, fade);
    }

    private void fire(Canvas canvas, int w, int h, float fade) {
        int alpha = (int) (fade * 255);
        int[][] layers = {{0xB71C1C, 0}, {0xFF6D00, 1}, {0xFFD600, 2}};
        float rise = Math.min(1f, t * 1.7f);
        for (int[] layer : layers) {
            float top = h * (1.15f - rise * (1.35f - layer[1] * 0.22f));
            path.rewind();
            path.moveTo(0, h);
            for (int i = 0; i <= 40; i++) {
                float x = w * i / 40f;
                float tongue = (float) (Math.sin(i * 0.9 + t * 22 + layer[1] * 2) * 0.5
                        + Math.sin(i * 2.3 - t * 31 + layer[1]) * 0.5);
                path.lineTo(x, top + tongue * h * 0.11f - (i % 3 == 0 ? h * 0.07f : 0));
            }
            path.lineTo(w, h);
            path.close();
            paint.setShader(new LinearGradient(0, top, 0, h, alpha << 24 | layer[0],
                    (int) (alpha * 0.75f) << 24 | layer[0], Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint);
        }
        paint.setShader(null);
        Random sparks = new Random(9);
        for (int i = 0; i < 45; i++) {
            float x = sparks.nextFloat() * w + (float) Math.sin(t * 9 + i) * w * 0.02f;
            float y = h * (1.1f - ((sparks.nextFloat() + t * (0.7f + sparks.nextFloat())) % 1.2f));
            paint.setColor(alpha << 24 | (i % 2 == 0 ? 0xFFE082 : 0xFF8A65));
            canvas.drawCircle(x, y, h * (0.004f + sparks.nextFloat() * 0.01f), paint);
        }
        word(canvas, "Сгорело " + seconds + " с", w / 2f, h * 0.55f, h * 0.12f, fade);
    }

    private void glitch(Canvas canvas, int w, int h, float fade) {
        paint.setShader(null);
        int[] colors = {0x00E5FF, 0xFF1744, 0xFFFFFF, 0x000000};
        random.setSeed((long) (t * 18));
        for (int i = 0; i < 22; i++) {
            float y = random.nextFloat() * h, tall = h * (0.008f + random.nextFloat() * 0.07f);
            float x = (random.nextFloat() - 0.3f) * w;
            paint.setColor((int) (fade * (90 + random.nextInt(140))) << 24 | colors[random.nextInt(colors.length)]);
            canvas.drawRect(x, y, x + w * (0.2f + random.nextFloat()), y + tall, paint);
        }
        word(canvas, "ПРОПУСК " + seconds + " с", w / 2f + (random.nextFloat() - 0.5f) * w * 0.04f, h * 0.55f,
                h * 0.13f, fade);
    }

    private void word(Canvas canvas, String word, float x, float y, float size, float fade) {
        paint.setShader(null);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setShadowLayer(size * 0.2f, 0, 0, 0xFF000000);
        paint.setColor((int) (fade * 255) << 24 | 0xFFFFFF);
        canvas.drawText(word, x, y, paint);
        paint.clearShadowLayer();
    }
}
