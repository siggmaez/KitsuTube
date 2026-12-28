/*
 * KitsuTube (GPL-3.0). "What is new", shown once after an update, in the chosen style.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Outline;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class News {

    private static final String SEEN = "news_seen";
    private static boolean showing;

    /** Icon, name, what it is. Rewritten with every version that has something to tell. */
    private static final String[][] NEW = {
            {"star", "Kitsu AI", "Меняет настройки по обычным словам и просто болтает"},
            {"style", "Стили", "Новый Liquid Glass и свои стили из файла .kstyle"},
            {"font", "Шрифты и эмодзи", "Свой шрифт в ленте, Twemoji, Noto или свои эмодзи"},
            {"link", "ByeDPI", "Обход блокировки прямо в телефоне, включается сам, если сервер не отвечает"},
            {"play", "Шахматы Mittens", "Мини-игра за бейджик «Шах и мат», до 10 января"},
            {"motion", "Анимации", "Motion blur, набор текста, падающий снег, новые переключатели"},
            {"palette", "Иконки и аватарки", "Новые значки приложения и формы аватарок"},
            {"group", "Бейджики", "До четырёх у имени, какие показывать, решаете вы"},
            {"folder", "Файлы", "Плагины и стили открываются через «Открыть через»"}};

    static void offer(Activity activity) {
        if (showing || Updates.VERSION.equals(Style.prefs(activity).getString(SEEN, ""))) return;
        View decor = activity.getWindow().getDecorView();
        decor.post(() -> {
            if (showing || activity.isFinishing() || activity.isDestroyed()) return;
            try {
                show(activity);
            } catch (RuntimeException refused) {
                showing = false;
                android.util.Log.w("KitsuTube", "news: " + refused);
            }
        });
    }

    private static void show(Activity activity) {
        Context c = Style.themed(activity);
        int style = Style.get(c);
        CustomStyle own = Looks.current(c);
        float round = own != null && own.corners >= 0 ? own.corners
                : style == Style.TERMINAL ? 4 : style == Style.ACRYLIC ? 8 : style == Style.DOTS ? 18 : 28;

        Dialog window = new Dialog(activity);
        window.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(new Style.Page(c, style));
        float corner = Style.dp(c, round);
        panel.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), corner);
            }
        });
        panel.setClipToOutline(true);
        panel.setPadding(px(c, 14), px(c, 20), px(c, 14), px(c, 12));

        TextView title = words(c, "Что нового", 26, true);
        title.setPadding(px(c, 8), 0, 0, 0);
        panel.addView(title);
        TextView version = words(c, "KitsuTube " + Updates.VERSION + " «Шах и мат»", 14, false);
        version.setTextColor(Style.accent(c) | 0xFF000000);
        version.setPadding(px(c, 8), px(c, 2), 0, px(c, 12));
        panel.addView(version);

        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        for (String[] one : NEW) {
            if (one[0].equals("play") && Game.over()) continue;
            LinearLayout card = new LinearLayout(c);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(px(c, 16), px(c, 14), px(c, 14), px(c, 14));
            card.setBackground(Style.plate(c, style, 20, 20));
            ImageView icon = new ImageView(c);
            icon.setImageDrawable(new Glyph(one[0], Style.accent(c) | 0xFF000000));
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(px(c, 24), px(c, 24));
            at.rightMargin = px(c, 14);
            card.addView(icon, at);
            LinearLayout text = new LinearLayout(c);
            text.setOrientation(LinearLayout.VERTICAL);
            text.addView(words(c, one[1], 16, true));
            TextView about = words(c, one[2], 13, false);
            about.setAlpha(0.72f);
            text.addView(about);
            card.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(-1, -2);
            space.bottomMargin = px(c, style == Style.NEUMO ? 2 : 8);
            list.addView(card, space);
        }
        ScrollView scroll = new ScrollView(c);
        scroll.addView(list);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout buttons = new LinearLayout(c);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        buttons.setPadding(0, px(c, 10), 0, 0);
        TextView more = button(c, "Настройки", false, round);
        more.setOnClickListener(v -> {
            window.dismiss();
            activity.startActivity(new Intent(activity, SettingsActivity.class));
        });
        TextView fine = button(c, "Понятно", true, round);
        fine.setOnClickListener(v -> window.dismiss());
        buttons.addView(more, new LinearLayout.LayoutParams(0, px(c, 48), 1f));
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, px(c, 48), 1f);
        right.leftMargin = px(c, 10);
        buttons.addView(fine, right);
        panel.addView(buttons);

        window.setContentView(panel);
        window.setOnDismissListener(d -> {
            showing = false;
            Style.prefs(activity).edit().putString(SEEN, Updates.VERSION).apply();
        });
        showing = true;
        window.show();
        Window frame = window.getWindow();
        if (frame != null) {
            frame.setBackgroundDrawable(new ColorDrawable(0));
            android.util.DisplayMetrics screen = activity.getResources().getDisplayMetrics();
            frame.setLayout(Math.min(screen.widthPixels - px(c, 32), px(c, 440)),
                    Math.round(screen.heightPixels * 0.82f));
        }
    }

    private static TextView button(Context c, String name, boolean filled, float round) {
        TextView view = words(c, name, 15, true);
        view.setGravity(Gravity.CENTER);
        GradientDrawable plate = new GradientDrawable();
        plate.setCornerRadius(Style.dp(c, Math.min(round, 24)));
        int accent = Style.accent(c) | 0xFF000000;
        if (filled) {
            plate.setColor(accent);
            view.setTextColor(Style.onAccent(c));
        } else {
            plate.setColor(accent & 0x00FFFFFF | 0x26000000);
        }
        view.setBackground(plate);
        return view;
    }

    private static TextView words(Context c, String text, int size, boolean bold) {
        TextView view = new TextView(c);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(Style.ink(c));
        view.setTypeface(Style.font(c, bold));
        return view;
    }

    private static int px(Context c, float dp) {
        return Math.round(Style.dp(c, dp));
    }
}
