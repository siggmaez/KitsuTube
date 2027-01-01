/*
 * KitsuTube (GPL-3.0). What is done with each kind of SponsorBlock segment: its action, its colour on
 * the player's bar and the button for those skipped by hand.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.List;

final class Skips {

    static final int AUTO = 0, ASK = 1, SHOW = 2, OFF = 3;

    static final String[] IDS = {"sponsor", "selfpromo", "interaction", "intro", "outro", "preview",
            "music_offtopic", "filler"};
    static final String[] NAMES = {"Реклама спонсора", "Самореклама", "Лайки и подписки", "Заставка",
            "Концовка", "Нарезка и повторы", "Не музыка в клипе", "Болтовня не по теме"};
    static final String[] NOTES = {
            "Платная реклама внутри видео",
            "Свой мерч, донаты, другие каналы автора",
            "Просьбы поставить лайк, подписаться, нажать колокольчик",
            "Вступление без содержания",
            "Титры и финальные заставки",
            "Анонс того, что будет дальше, или пересказ того, что было",
            "Разговоры и сценки в музыкальном клипе",
            "Отступления и шутки не по теме. Вырезает больше всех: включайте, если нужна только суть"};
    static final String[] ACTIONS = {"Пропускать сам", "Кнопка «Пропустить»", "Только цвет на полоске", "Не трогать"};
    static final String[] ACTION_NOTES = {"Перематывает без вопросов", "Перемотает по нажатию",
            "Видно на полоске, но ничего не перематывается", "Ни на полоске, ни в плеере"};

    private static final int[] USUAL = {0xFF00D400, 0xFFFFFF00, 0xFFCC00FF, 0xFF00FFFF, 0xFF2040FF, 0xFF008FD6,
            0xFFFF9900, 0xFF7300FF};
    static final int[] PALETTE = {0xFF000000, 0xFFFFFFFF, 0xFFFF1744, 0xFFFF9900, 0xFFFFFF00, 0xFF00D400,
            0xFF00FFFF, 0xFF008FD6, 0xFF2040FF, 0xFF7300FF, 0xFFCC00FF, 0xFFFF80AB};

    static int action(Context c, int kind) {
        return Style.prefs(c).getInt("sb_a_" + IDS[kind], kind < 3 ? AUTO : OFF);
    }

    static int color(Context c, int kind) {
        return Style.prefs(c).getInt("sb_c_" + IDS[kind], USUAL[kind]);
    }

    static int kind(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
        return -1;
    }

    // ------------------------------------------------------------ the player's bar

    private static float left = Float.MAX_VALUE, right, middle, thick;
    private static final java.util.HashSet<String> said = new java.util.HashSet<>();

    /** Each different line once, for finding out why the bar has no marks; no more than forty. */
    private static void once(String line) {
        if (said.size() < 40 && said.add(line)) android.util.Log.i("KitsuTube", line);
    }
    private static final Paint paint = new Paint();

    /** Every thin rectangle of the bar, so that the whole of it is known when it is done. */
    static void bar(Canvas canvas, Context c, float l, float t, float r, float b) {
        float height = b - t;
        once("skip: piece of height " + (int) height + (r - l < height * 2 ? ", short" : ", long"));
        if (height <= 0 || height > 14 * c.getResources().getDisplayMetrics().density || r - l < height * 2) return;
        Rect clip = new Rect();
        if (canvas.getClipBounds(clip)) {
            l = Math.max(l, clip.left);
            r = Math.min(r, clip.right);
        }
        if (r <= l) return;
        left = Math.min(left, l);
        right = Math.max(right, r);
        middle = (t + b) / 2;
        thick = height;
    }

    /** The segments over the bar, in their colours; called before the knob is drawn. */
    static void marks(Canvas canvas, Context c) {
        float from = left, to = right;
        left = Float.MAX_VALUE;
        right = 0;
        once("skip: end of a pass, " + (to > from ? "width " + (int) (to - from) : "no pieces"));
        if (to - from < 40 || !Style.prefs(c).getBoolean("sponsor", false)) return;
        long whole = Watch.length();
        List<long[]> parts = Watch.segments();
        if (whole <= 0 || parts == null) return;
        once("skip: marks drawn, " + parts.size() + " parts, width " + (int) (to - from));
        float half = Math.max(thick, 3 * c.getResources().getDisplayMetrics().density) / 2;
        for (long[] part : parts) {
            int kind = (int) part[2];
            if (action(c, kind) == OFF) continue;
            paint.setColor(color(c, kind));
            float a = from + (to - from) * Math.min(1f, part[0] / (float) whole);
            float b = from + (to - from) * Math.min(1f, part[1] / (float) whole);
            canvas.drawRect(a, middle - half, Math.max(b, a + 3), middle + half, paint);
        }
    }

    // ------------------------------------------------------------ over the video

    private static WeakReference<Activity> screen = new WeakReference<>(null);
    private static TextView button;

    static void screen(Activity activity) {
        screen = new WeakReference<>(activity);
    }

    /** Where the video is, in the coordinates of the activity's content. */
    static Rect video(Activity activity) {
        View content = activity.findViewById(android.R.id.content);
        View video = Glow.find(activity.getWindow().getDecorView());
        if (video == null) return null;
        int[] at = new int[2], base = new int[2];
        video.getLocationInWindow(at);
        content.getLocationInWindow(base);
        int x = at[0] - base[0], y = at[1] - base[1];
        return new Rect(x, y, x + video.getWidth(), y + video.getHeight());
    }

    static void offer(int kind, Runnable skip) {
        Activity activity = screen.get();
        if (activity == null || activity.isFinishing()) return;
        Rect video = video(activity);
        if (video == null) {
            hide();
            return;
        }
        float dp = activity.getResources().getDisplayMetrics().density;
        if (button == null || button.getContext() != activity) {
            hide();
            button = new TextView(activity);
            button.setTextColor(0xFFFFFFFF);
            button.setTextSize(13);
            button.setPadding((int) (14 * dp), (int) (9 * dp), (int) (14 * dp), (int) (9 * dp));
            activity.addContentView(button, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT));
        }
        GradientDrawable back = new GradientDrawable();
        back.setColor(0xD9101014);
        back.setCornerRadius(20 * dp);
        back.setStroke((int) (2 * dp), color(activity, kind) | 0xFF000000);
        button.setBackground(back);
        button.setText("Пропустить: " + NAMES[kind] + "  »");
        button.setOnClickListener(v -> {
            hide();
            skip.run();
        });
        button.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        FrameLayout.LayoutParams at = (FrameLayout.LayoutParams) button.getLayoutParams();
        int x = Math.max(0, video.right - button.getMeasuredWidth() - (int) (12 * dp));
        int y = Math.max(0, video.bottom - button.getMeasuredHeight() - (int) (44 * dp));
        if (at.leftMargin != x || at.topMargin != y) {
            at.leftMargin = x;
            at.topMargin = y;
            button.setLayoutParams(at);
        }
        button.bringToFront();
    }

    static void hide() {
        if (button != null && button.getParent() instanceof ViewGroup) ((ViewGroup) button.getParent()).removeView(button);
        button = null;
    }

    /** The chosen effect over the video, after a jump over this many seconds. */
    static void effect(long seconds) {
        Activity activity = screen.get();
        if (activity == null || activity.isFinishing() || Effect.chosen(activity) == 0) return;
        Rect video = video(activity);
        if (video != null) Effect.play(activity, video, seconds, false);
    }
}
