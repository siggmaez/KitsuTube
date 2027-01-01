/*
 * KitsuTube (GPL-3.0). The settings of the mod.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

public final class SettingsActivity extends Activity {

    private static final int HOME = 0, LOOK = 1, DESIGN = 2, THEME = 3, ACCENT = 4, FONT = 5,
            DOWNLOADS = 6, ABOUT = 7, PLAYER = 8, PRIVACY = 9, FUN = 10, STATS = 11, SERVICE = 12, TOGETHER = 13,
            AMBIENT = 14, BADGES = 15, ADMIN = 16,
            NET = 17, PLUGINS = 18, LOGS = 19, ACCOUNT = 20, PREMIUM = 21, HIDE = 22, FILTER = 23, SUBS = 24, WAVE = 25, AVATARS = 26, PLUGIN_PAGE = 27, MOTION = 28, TYPING = 29, ICONS = 30,
            ALL_BADGES = 31, BYEDPI = 32, AI = 33, SPONSOR = 34, SPONSOR_KIND = 35;
    /** Which kind of segment the SPONSOR_KIND page is about. */
    private static int sponsorKind;
    private Plugins.Shared pluginItem;
    private static final int PICK_BACKUP = 1, PICK_PLUGIN = 2, ALLOW_VPN = 3, ALLOW_AI_VPN = 5,
            PICK_FONT = 6, PICK_EMOJI = 7, PICK_STYLE = 8;
    private static final String VERSION = Updates.VERSION;

    private int where = HOME;
    private LinearLayout column;
    private ScrollView scroll;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Style.themed(base));
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (getActionBar() != null) getActionBar().hide();
        where = saved != null ? saved.getInt("page") : getIntent().getIntExtra("page", HOME);
        greeting = Greetings.pick(Weather.line(this)); // one per visit, not one per redraw
        Weather.refresh(this, () -> {
            greeting = Greetings.pick(Weather.line(this));
            if (where == HOME || where == AI && Ai.chat.isEmpty()) show(false);
        });
        show(false);
        // a file sent here from another app (see PluginActivity): asked about like a picked one
        if (saved == null && where == PLUGINS && getIntent().getData() != null) picked(getIntent().getData());
        if (saved == null && where == DESIGN && getIntent().getData() != null) offered(getIntent().getData());
        if (saved == null && getIntent().getBooleanExtra("allow_byedpi", false)) {
            Intent allow = android.net.VpnService.prepare(this);
            if (allow != null) startActivityForResult(allow, ALLOW_VPN);
            else turnOnByeDpi();
        }
    }

    /** The ByeDPI page, going straight to the VPN permission (see ByeDpi.fallBack). */
    static Intent allowByeDpi(Context c) {
        return new Intent(c, SettingsActivity.class).putExtra("page", BYEDPI).putExtra("allow_byedpi", true);
    }

    /** The plugins page, asking whether to install this file. */
    static Intent installPlugin(Context c, Uri file) {
        return new Intent(c, SettingsActivity.class).putExtra("page", PLUGINS).setData(file)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }

    /** The design page with a style file to be asked about. */
    static Intent installStyle(Context c, Uri file) {
        return installPlugin(c, file).putExtra("page", DESIGN);
    }

    private void offered(android.net.Uri from) {
        CustomStyle style;
        try (java.io.InputStream in = getContentResolver().openInputStream(from)) {
            byte[] bytes = new byte[(64 << 10) + 1];
            int length = 0;
            for (int n; in != null && length < bytes.length
                    && (n = in.read(bytes, length, bytes.length - length)) > 0; ) {
                length += n;
            }
            if (length > 64 << 10) throw new IllegalArgumentException("Файл слишком большой для стиля");
            style = CustomStyle.parse(new String(bytes, 0, length, java.nio.charset.StandardCharsets.UTF_8));
        } catch (IllegalArgumentException wrong) {
            Toast.makeText(this, wrong.getMessage(), Toast.LENGTH_LONG).show();
            return;
        } catch (java.io.IOException | RuntimeException unreadable) {
            Toast.makeText(this, "Не получилось открыть этот файл", Toast.LENGTH_LONG).show();
            return;
        }
        new Sheet(this)
                .setTitle("Добавить стиль «" + style.name + "»?")
                .setMessage("На основе " + Style.NAMES[style.base] + ". Стиль меняет только цвета и формы.")
                .setPositiveButton("Добавить", (d, w) -> imported(PICK_STYLE, from))
                .setNegativeButton("Отмена", null)
                .show();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("page", where);
    }

    @Override
    public void onBackPressed() {
        if (where == HOME) super.onBackPressed();
        else open(where >= DESIGN && where <= FONT || where == HIDE || where == SUBS || where == WAVE ? LOOK
                : where == ALL_BADGES ? BADGES : where == BYEDPI ? NET : where == SPONSOR ? PLAYER
                : where == SPONSOR_KIND ? SPONSOR : HOME);
    }

    @Override
    protected void onDestroy() {
        if (where == AI) Ai.changed = null;
        super.onDestroy();
    }

    @Override
    protected void onStop() {
        adminKey = null;
        super.onStop();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (where == ADMIN && scroll != null) show(false);
    }

    private void open(int page) {
        if (page == BADGES && !Auth.allows(this)) {
            confirmed(() -> open(BADGES));
            return;
        }
        if (page != ADMIN) adminKey = null;
        if (page == BADGES) {
            myBadges = null;
            myWords = "";
        }
        where = page;
        scroll = null;
        show(Style.prefs(this).getBoolean("motion", true));
    }

    /** Build the page again, keeping the place in it. */
    private void show(boolean enter) {
        final int at = scroll == null ? 0 : scroll.getScrollY();
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(px(12), px(36), px(12), px(28));
        switch (where) {
            case LOOK: look(); break;
            case DESIGN: design(); break;
            case THEME: theme(); break;
            case ACCENT: accent(); break;
            case FONT: font(); break;
            case DOWNLOADS: downloads(); break;
            case ABOUT: about(); break;
            case PLAYER: player(); break;
            case PRIVACY: privacy(); break;
            case FUN: fun(); break;
            case STATS: stats(); break;
            case SERVICE: service(); break;
            case TOGETHER: together(); break;
            case AMBIENT: ambient(); break;
            case MOTION: motionBlur(); break;
            case TYPING: typing(); break;
            case ICONS: icons(); break;
            case BADGES: badges(); break;
            case ALL_BADGES: allBadges(); break;
            case ADMIN: admin(); break;
            case NET: net(); break;
            case BYEDPI: byeDpi(); break;
            case AI: assistant(); break;
            case PLUGINS: plugins(); break;
            case LOGS: logs(); break;
            case ACCOUNT: account(); break;
            case PREMIUM: premium(); break;
            case HIDE: hide(); break;
            case FILTER: filter(); break;
            case SUBS: subtitles(); break;
            case WAVE: wave(); break;
            case AVATARS: avatars(); break;
            case SPONSOR: sponsor(); break;
            case SPONSOR_KIND: sponsorKind(); break;
            case PLUGIN_PAGE: pluginPage(); break;
            default: home();
        }
        if (where >= LOOK && where <= FONT && Skin.signature(this) != Skin.applied) {
            group(row("motion", "Применить к YouTube", "Приложение перезапустится", null, this::restart));
        }
        scroll = new ScrollView(this);
        scroll.setFillViewport(where == AI); // the chat's field stands at the foot of the screen
        scroll.addView(column);
        scroll.setBackground(ios() ? new android.graphics.drawable.ColorDrawable(Style.iosPage(this))
                : new Style.Page(this, Style.get(this)));
        // a chat is read from its end
        if (where == AI && !Ai.chat.isEmpty()) scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        else scroll.post(() -> scroll.scrollTo(0, at));
        int page = ios() ? Style.iosPage(this) : Style.page(this, Style.get(this));
        getWindow().setStatusBarColor(page);
        getWindow().setNavigationBarColor(page);
        getWindow().getDecorView().setSystemUiVisibility(Style.night(this) ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        setContentView(scroll);
        if (!enter) return;
        for (int i = 0; i < column.getChildCount(); i++) {
            View one = column.getChildAt(i);
            one.setAlpha(0f);
            one.setTranslationY(px(14));
            one.animate().alpha(1f).translationY(0f).setStartDelay(25L * Math.min(i, 8)).setDuration(320L)
                    .setInterpolator(new DecelerateInterpolator(2f)).start();
        }
    }

    /** The look is read when the app starts, so starting it again is how it changes. */
    private void restart() {
        Intent start = getPackageManager().getLaunchIntentForPackage(getPackageName());
        startActivity(Intent.makeRestartActivityTask(start.getComponent()));
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    // ---------------------------------------------------------------- pages

    /**
     * Runs a function that needs a confirmed account; until it is confirmed, asks for that instead
     * and leads to the bot, going on by itself once the person has answered there.
     */
    private void confirmed(Runnable what) {
        if (Auth.allows(this)) {
            what.run();
            return;
        }
        new Sheet(this)
                .setTitle("Нужно подтверждение")
                .setMessage("Подтвердите свой аккаунт с помощью Telegram-бота")
                .setPositiveButton("Открыть бота", (d, w) -> Auth.login(this, () -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (Auth.verified(this)) {
                        show(false);
                        what.run();
                    } else if (!Auth.progress.isEmpty()) {
                        Toast.makeText(this, Auth.progress, Toast.LENGTH_LONG).show();
                    }
                }))
                .setNegativeButton("Отмена", null)
                .show();
    }

    /** A wide button to the mini game: Mittens on one side, the badge to be won on the other. */
    private View chess() {
        ImageView prize = new ImageView(this);
        prize.setImageBitmap(Badges.picture(this, Badges.index("player")));
        prize.setLayoutParams(new LinearLayout.LayoutParams(px(40), px(40)));
        LinearLayout button = (LinearLayout) row("play", "Шахматы Mittens", "Бейджик · до 10 января", prize,
                () -> confirmed(() -> Game.open(this)));
        button.setMinimumHeight(px(92));
        ImageView cat = (ImageView) button.getChildAt(0);
        try (java.io.InputStream in = getAssets().open("kitsutube/game_boss.png")) {
            cat.setImageBitmap(android.graphics.BitmapFactory.decodeStream(in));
            cat.setPadding(px(2), px(2), px(2), px(2));
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(px(60), px(60));
            at.rightMargin = px(16);
            cat.setLayoutParams(at);
        } catch (java.io.IOException missing) {
            android.util.Log.w("KitsuTube", "chess button: " + missing);
        }
        return button;
    }

    private void home() {
        hero("KitsuTube", "YouTube 21.35.448 · версия " + VERSION);
        if (ios()) {
            group(profile());
        } else {
            section("Аккаунт");
            group(go("group", "Telegram", telegram(), ACCOUNT));
        }
        // as a phone's settings, the list below is enough: no second way in above it
        if (!ios()) {
            section("Основные настройки");
            tiles(tile("palette", "Оформление", Style.NAMES[Style.get(this)], () -> open(LOOK)),
                    tile("download", "Скачивание", "Качество и FPS", () -> open(DOWNLOADS)));
        }
        if (!Game.over()) group(chess());
        java.util.List<Plugins.Shared> extra = Plugins.menuItems();
        if (!extra.isEmpty()) {
            section("От плагинов");
            View[] rows = new View[extra.size()];
            for (int i = 0; i < rows.length; i++) {
                Plugins.Shared item = extra.get(i);
                rows[i] = row("tune", item.label, null, null, () -> {
                    pluginItem = item;
                    open(PLUGIN_PAGE);
                });
            }
            group(rows);
        }
        section("Все разделы");
        group(go("star", "Premium", "Видео без рекламы", PREMIUM),
                go("palette", "Оформление", "Стиль интерфейса, тема, цвета и шрифт", LOOK),
                go("download", "Скачивание", "Кнопка под видео и папка", DOWNLOADS),
                go("group", "Смотреть вместе", "До четырёх человек, по коду комнаты", TOGETHER),
                go("play", "Плеер и лента", "Рекламные вставки, вкладки", PLAYER),
                go("tune", "Фильтр видео", Filter.AGES[Filter.age(this)], FILTER),
                go("link", "Регион и доступ", Net.REGIONS[Net.region(this)] + " · " + Net.ROUTES[Net.route(this)], NET),
                go("tune", "Плагины", "Установить и настроить", PLUGINS),
                go("contrast", "Амбиент-свет", Glow.MODES[Glow.mode(this)], AMBIENT),
                go("motion", "Motion blur", Streak.on(this) ? "Включён" : "Выключен", MOTION),
                go("star", "Значки", "Создатель, друзья, саппортеры, тестеры", BADGES),
                go("lock", "Приватность", "Код на вход, чистые ссылки", PRIVACY),
                go("star", "Фишки и комфорт", "Кот, защита экрана, точки", FUN),
                go("motion", "Итоги недели", "Сколько смотрели и пропустили", STATS),
                go("folder", "Служебное", "Бэкап, обновления, диагностика", SERVICE),
                go("info", "О проекте", "Версия, исходники и участники", ABOUT),
                go("tune", "Логи", "События функций и проверка доступа", LOGS));
    }

    private void pluginPage() {
        back(pluginItem == null ? "Плагин" : pluginItem.label);
        if (pluginItem == null) return;
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        column.addView(page);
        Plugins.menu(this, pluginItem, page);
    }

    private void look() {
        back("Оформление");
        section("Стиль");
        group(go("style", "Стиль интерфейса",
                        Looks.current(this) != null ? Looks.current(this).name : Style.NAMES[Style.get(this)], DESIGN),
                go("contrast", "Тема", Style.THEME_NAMES[Style.themeChoice(this)]
                        + (Style.amoled(this) ? " · AMOLED" : ""), THEME),
                go("colors", "Акцент и цвета", Style.ACCENT_NAMES[Style.accentChoice(this)], ACCENT),
                go("font", "Шрифт и эмодзи", Letters.label(this), FONT));
        section("Что показывать");
        group(go("tune", "Скрыть элементы", "Кнопки, стримы, посты, просмотры, лайки, описание", HIDE),
                go("tune", "Субтитры", Subtitles.NAMES[Subtitles.choice(this)], SUBS));
        section("Плеер");
        group(go("motion", "Волнистая полоска",
                Style.prefs(this).getBoolean("wave", true) ? "Волны: " + Wave.LENGTHS[Wave.length(this)]
                        + " · высота: " + Wave.HEIGHTS[Wave.high(this)] : "Выключена", WAVE));
        section("Кнопки YouTube");
        buttonShapes();
        section("Аватарки");
        group(go("palette", "Форма аватарок", Shapes.NAMES[Shapes.shape(this)]
                + (Style.prefs(this).getBoolean("avatar_spin", false) ? " · крутятся" : ""), AVATARS));
        section("Иконки");
        group(go("palette", "Иконка приложения", Icons.NAMES[Icons.chosen(this)], ICONS));
        section("Снег");
        group(toggle("motion", "Падающий снег", "По всему интерфейсу, кроме видео на весь экран", Snow.on(this),
                on -> {
                    Style.prefs(this).edit().putBoolean("snow", on).apply();
                    Snow.attach(getWindow().getDecorView(), true);
                    show(false);
                }));
        if (Snow.on(this)) {
            slider("Сколько снега", "snow_amount", Snow.amount(this), 20, 250, "");
            slider("Скорость", "snow_speed", Snow.speed(this), 30, 250, "%");
        }
        section("Приветствия Kitsu AI");
        group(toggle("star", "Погода в приветствиях",
                "Город определяет сервис wttr.in по IP-адресу. Время учитывается всегда", Weather.on(this),
                on -> {
                    Style.prefs(this).edit().putBoolean("weather", on).apply();
                    greeting = Greetings.pick(Weather.line(this));
                    show(false);
                }));
        section("Нижняя панель и движение");
        group(flag("tune", "Отметка активной вкладки", "Пилюля, рамка или точка — по стилю", "pill"),
                flag("motion", "Анимации", "Появление разделов в настройках", "motion"),
                go("tune", "Набор текста и голос", Typing.on(this) ? Typing.STYLES[Typing.style(this)] : "Выключена",
                        TYPING));
    }

    private void design() {
        back("Стиль интерфейса");
        section("Меняет весь YouTube после перезапуска");
        for (int i = 0; i < Style.NAMES.length; i++) {
            column.addView(preview(i), gap(-1, -2, 8));
        }
        section("Свои стили");
        CustomStyle now = Looks.current(this);
        java.util.List<View> rows = new java.util.ArrayList<>();
        for (Looks.Saved saved : Looks.list(this)) {
            View row = option("palette", saved.style.name, "на основе " + Style.NAMES[saved.style.base],
                    now != null && now.name.equals(saved.style.name), () -> {
                        Looks.use(this, saved);
                        show(false);
                    });
            row.setOnLongClickListener(v -> {
                forget("стиль «" + saved.style.name + "»", () -> Looks.remove(this, saved.file));
                return true;
            });
            rows.add(row);
        }
        rows.add(row("download", "Добавить стиль из файла", "Файл .kstyle", null, () -> pick(PICK_STYLE)));
        rows.add(web("info", "Как сделать свой стиль", "Руководство и примеры на GitHub", GUIDE));
        group(rows.toArray(new View[0]));
        note("Долгое нажатие на свой стиль удаляет его.");
    }

    private static final String GUIDE =
            "https://github.com/siggmaez/KitsuTube/blob/claude/kitsu-ai-server/docs/CUSTOMIZE.md";

    private void pick(int request) {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), request);
    }

    private void forget(String what, Runnable remove) {
        new Sheet(this)
                .setTitle("Удалить " + what + "?")
                .setPositiveButton("Удалить", (d, w) -> {
                    remove.run();
                    show(false);
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    /** Copying a font takes a moment, so it is done aside. */
    private void imported(int request, android.net.Uri from) {
        new Thread(() -> {
            String trouble = null;
            try {
                if (request == PICK_STYLE) {
                    Looks.use(this, Looks.add(this, from));
                } else if (request == PICK_FONT) {
                    Letters.choose(this, Letters.add(this, from, Letters.TEXT));
                } else {
                    Style.prefs(this).edit()
                            .putString("emoji_font", "file:" + Letters.add(this, from, Letters.EMOJI)).apply();
                }
            } catch (Exception failure) {
                trouble = failure.getMessage() == null ? "Не получилось прочитать файл" : failure.getMessage();
            }
            String said = trouble;
            runOnUiThread(() -> {
                if (said != null) Toast.makeText(this, said, Toast.LENGTH_LONG).show();
                else if (!isFinishing() && !isDestroyed()) show(false);
            });
        }).start();
    }

    private void theme() {
        back("Тема");
        section("Светлая или тёмная");
        View[] rows = new View[Style.THEME_NAMES.length];
        for (int i = 0; i < rows.length; i++) {
            final int choice = i;
            rows[i] = option("contrast", Style.THEME_NAMES[i], null, Style.themeChoice(this) == i, () -> {
                Style.put(this, "theme", choice);
                Skin.theme(this);
                recreate();
            });
        }
        group(rows);
        group(flag("contrast", "Чёрная тема (AMOLED)", "Настоящий чёрный без синевы, в тёмной теме", "amoled"));
        note("Тема действует на весь YouTube. Если в самом YouTube выбрана своя тема, поставьте там «Как на устройстве».");

        section("Готовые темы");
        group(preset("Классическая", "Красный акцент, обычный фон", 1, 0, 0),
                preset("Синяя", "Синий акцент, голубоватый фон", 4, 4, 4),
                preset("Вайс-Сити", "Розовый акцент, сливовая ночь", 6, 5, 5),
                preset("Сбросить", "Цвета из обоев и фон стиля", 0, 0, 0));
    }

    private void accent() {
        back("Акцент и цвета");
        section("Акцент · " + Style.ACCENT_NAMES[Style.accentChoice(this)]);
        LinearLayout first = dots(), second = dots();
        for (int i = 0; i < Style.ACCENT_NAMES.length; i++) {
            final int choice = i;
            (i < 4 ? first : second).addView(dot(Style.seed(this, i), Style.accentChoice(this) == i,
                    Style.ACCENT_NAMES[i], () -> {
                        Style.put(this, "accent", choice);
                        show(false);
                    }), new LinearLayout.LayoutParams(0, px(48), 1f));
        }
        LinearLayout both = new LinearLayout(this);
        both.setOrientation(LinearLayout.VERTICAL);
        both.setPadding(px(10), px(10), px(10), px(10));
        both.addView(first);
        both.addView(second);
        group(both);

        section("Свой цвет");
        LinearLayout hue = new LinearLayout(this);
        hue.setOrientation(LinearLayout.VERTICAL);
        hue.setPadding(px(12), px(16), px(12), px(16));
        SeekBar bar = new SeekBar(this);
        bar.setMax(359);
        float[] hsv = new float[3];
        Color.colorToHSV(Style.seed(this, Style.CUSTOM), hsv);
        bar.setProgress((int) hsv[0]);
        int[] wheel = new int[7];
        for (int i = 0; i < wheel.length; i++) wheel[i] = Color.HSVToColor(new float[] {i * 60 % 360, 0.85f, 0.9f});
        GradientDrawable rainbow = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, wheel);
        rainbow.setCornerRadius(px(6));
        rainbow.setSize(-1, px(12));
        bar.setProgressDrawable(rainbow);
        bar.setThumbTintList(ColorStateList.valueOf(Style.ink(this)));
        bar.setContentDescription("Оттенок своего цвета");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int value, boolean byHand) {}
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {
                Style.prefs(SettingsActivity.this).edit()
                        .putInt("accent_custom", Color.HSVToColor(new float[] {s.getProgress(), 0.85f, 0.85f}))
                        .putInt("accent", Style.CUSTOM).apply();
                show(false);
            }
        });
        hue.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        group(hue);

        backgrounds("Фон в светлой теме", "page_light", Style.LIGHT_PAGES, 0xFFEDEDED);
        backgrounds("Фон в тёмной теме", "page_dark", Style.DARK_PAGES, 0xFF2A2A2E);
    }

    private void backgrounds(String name, String key, int[] pages, int auto) {
        section(name);
        LinearLayout row = dots();
        row.setPadding(px(10), px(12), px(10), px(12));
        int chosen = Style.prefs(this).getInt(key, 0);
        for (int i = 0; i < pages.length; i++) {
            final int choice = i;
            row.addView(dot(i == 0 ? auto : pages[i], chosen == i, i == 0 ? "Фон стиля" : "Фон " + i, () -> {
                Style.put(this, key, choice);
                show(false);
            }), new LinearLayout.LayoutParams(0, px(48), 1f));
        }
        group(row);
    }

    private void font() {
        back("Шрифт и эмодзи");
        section("Предпросмотр");
        TextView sample = text("", 20, false, Style.ink(this));
        sample.setText(Letters.emojify("Съешь ещё этих булок. 0123 😀 🔥 ❤️ 👍 🦊 🎉", Letters.emoji(this)));
        sample.setPadding(px(16), px(14), px(16), px(14));
        group(sample);

        section("Шрифт");
        java.io.File own = Letters.chosen(this);
        java.util.List<View> rows = new java.util.ArrayList<>();
        for (int i = 0; i < Style.FONT_NAMES.length; i++) {
            final int choice = i;
            rows.add(option("font", Style.FONT_NAMES[i], null, own == null && Style.fontChoice(this) == i, () -> {
                Style.put(this, "font", choice);
                Style.prefs(this).edit().remove("font_file").apply();
                show(false);
            }));
        }
        for (java.io.File file : Letters.list(this, Letters.TEXT)) {
            View row = option("font", Letters.title(file), "Свой шрифт", file.equals(own), () -> {
                Letters.choose(this, file.getName());
                show(false);
            });
            row.setOnLongClickListener(v -> {
                forget("шрифт «" + Letters.title(file) + "»", file::delete);
                return true;
            });
            rows.add(row);
        }
        rows.add(row("download", "Добавить шрифт", "TTF, OTF, TTC или WOFF", null, () -> pick(PICK_FONT)));
        group(rows.toArray(new View[0]));

        section("Эмодзи");
        String chosen = Letters.emojiKey(this);
        rows = new java.util.ArrayList<>();
        for (int i = 0; i < Letters.EMOJI_NAMES.length; i++) {
            final String key = Letters.EMOJI_KEYS[i];
            rows.add(option("star", Letters.EMOJI_NAMES[i], null, chosen.equals(key), () -> emojiFont(key)));
        }
        for (java.io.File file : Letters.list(this, Letters.EMOJI)) {
            String key = "file:" + file.getName();
            View row = option("star", Letters.title(file), "Свои эмодзи", chosen.equals(key), () -> emojiFont(key));
            row.setOnLongClickListener(v -> {
                forget("эмодзи «" + Letters.title(file) + "»", () -> {
                    file.delete();
                    if (chosen.equals(key)) Style.prefs(this).edit().remove("emoji_font").apply();
                });
                return true;
            });
            rows.add(row);
        }
        rows.add(row("download", "Добавить эмодзи из файла", "Цветной шрифт TTF, OTF или TTC", null,
                () -> pick(PICK_EMOJI)));
        rows.add(web("info", "Про шрифты и эмодзи", "Руководство на GitHub", GUIDE));
        group(rows.toArray(new View[0]));
        note("Действует на YouTube после перезапуска. Поле, где вы печатаете, и часть кнопок могут остаться "
                + "с системными эмодзи. Долгое нажатие на свой файл удаляет его.");
    }

    private void emojiFont(String key) {
        Style.prefs(this).edit().putString("emoji_font", key).apply();
        show(false);
    }

    private void downloads() {
        back("Скачивание");
        section("Кнопка под видео");
        SharedPreferences morphe = getSharedPreferences("morphe_prefs", Context.MODE_PRIVATE);
        group(toggle("download", "Скачивать через KitsuTube", "Список качества и FPS по кнопке «Скачать»",
                morphe.getBoolean("morphe_external_downloader_action_button", true), on -> {
                    morphe.edit().putBoolean("morphe_external_downloader_action_button", on)
                            .putString("morphe_external_downloader_name", getPackageName()).apply();
                    Toast.makeText(this, "Перезапустите приложение", Toast.LENGTH_SHORT).show();
                }));
        section("Файлы");
        group(row("folder", "Открыть загрузки", "Загрузки/KitsuTube", null,
                () -> startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))));
    }

    private void about() {
        back("О проекте");
        if (mayAdmin == null) {
            mayAdmin = false;
            askWho(false, (open, mine) -> {
                mayAdmin = open || mine;
                bound = mine;
                if (where == ABOUT && mayAdmin) show(false);
            });
        } else if (mayAdmin) {
            section("Создатель");
            group(row("lock", "Админ-панель", "Выдача значков по юзернейму канала", null, () -> open(ADMIN)));
        }
        section("KitsuTube " + VERSION);
        group(web("link", "Исходный код", "github.com/siggmaez/KitsuTube · GPL-3.0",
                "https://github.com/siggmaez/KitsuTube"));
        section("Благодарности");
        group(web("star", "Morphe patches", "Вход через MicroG, воспроизведение, реклама, скрытие элементов",
                        "https://github.com/MorpheApp/morphe-patches"),
                web("star", "MicroG-RE", "Вход в аккаунт, Apache 2.0", "https://github.com/MorpheApp/MicroG-RE"),
                web("star", "SponsorBlock", "База рекламных вставок, CC BY-NC-SA 4.0", "https://sponsor.ajay.app"),
                web("download", "NewPipeExtractor", "Получение потоков, GPL-3.0",
                        "https://github.com/TeamNewPipe/NewPipeExtractor"),
                web("palette", "Liquid Glass JS", "Оптика стекла, MIT, Armagan Amcalar",
                        "https://github.com/dashersw/liquid-glass-js"),
                web("star", "Значки Material Symbols", "Google, Apache 2.0",
                        "https://github.com/google/material-design-icons"));
        // the patches' licence asks for their notice to reach the person who uses the app, word for word
        note("Morphe NOTICE\n\nhttps://github.com/MorpheApp/morphe-patches\n\n"
                + "GPLv3 Section 7b: Preservation of User Notices\n\nAll derivative works (source code and "
                + "binaries) must include this NOTICE text and provide it to the software user.\n\n"
                + "Portions of this software are provided \"AS IS\" by the Morphe software project. Any express "
                + "or implied warranties, including the implied warranties of merchantability and fitness for a "
                + "particular purpose, are disclaimed.\n\nGPLv3 Section 7c: Prohibiting Misrepresentation of "
                + "Origin\n\nYou are prohibited from misrepresenting the origin of the Program, and modified "
                + "versions of the Program must be identified and marked in reasonable ways as different from the "
                + "original version so as not to cause confusion regarding their origin.\n\nGPLv3 Section 7e: "
                + "Declining Grant of Trademark Rights\n\nThis License does not grant any rights or permission "
                + "under trademark law to use the name \"Morphe\" or any of the Program's trade names, "
                + "trademarks, service marks, or logos.");
    }

    private void player() {
        back("Плеер и лента");
        section("Качество");
        group(patch("play", "Запоминать качество", "Выбранное в плеере держится для следующих видео", true,
                "remember_video_quality_last_selected", "remember_shorts_quality_last_selected"));
        note("Если в видео такого качества нет, включается самое высокое из тех, что есть. "
                + "Меняется после перезапуска YouTube.");
        section("Рекламные вставки в видео");
        group(go("play", "SponsorBlock", Style.prefs(this).getBoolean("sponsor", false)
                ? "Включён · действия, цвета и эффекты" : "Выключен · действия, цвета и эффекты", SPONSOR));
        section("Нижняя панель");
        group(shortsGone(), flag("tune", "Кнопка Shorts", null, "hide_shorts"),
                flag("tune", "Убрать «Подписки»", null, "hide_subs"),
                flag("tune", "Убрать «Создать»", null, "hide_create"));
    }

    private void sponsor() {
        back("SponsorBlock");
        group(flag("play", "Пропускать вставки", "Реклама и вставки по базе SponsorBlock", "sponsor"));
        note("При включении приложение спрашивает у sponsor.ajay.app вставки для видео: уходят только 4 знака "
                + "хеша его номера. Реклама самого YouTube выключается в разделе Premium.");
        section("Виды вставок");
        View[] kinds = new View[Skips.IDS.length];
        for (int i = 0; i < kinds.length; i++) {
            final int kind = i;
            kinds[i] = row("play", Skips.NAMES[i], Skips.ACTIONS[Skips.action(this, i)],
                    dot(Skips.color(this, i), false), () -> {
                        sponsorKind = kind;
                        open(SPONSOR_KIND);
                    });
        }
        group(kinds);
        section("Эффект при пропуске");
        View[] effects = new View[Effect.NAMES.length];
        for (int i = 0; i < effects.length; i++) {
            effects[i] = choice("sb_effect", i, Effect.chosen(this), Effect.NAMES[i], null);
        }
        group(effects);
        if (Effect.chosen(this) != 0) {
            group(row("play", "Посмотреть эффект", null, null, () -> {
                int wide = getResources().getDisplayMetrics().widthPixels, high = wide * 9 / 16;
                int top = (findViewById(android.R.id.content).getHeight() - high) / 2;
                Effect.play(this, new android.graphics.Rect(0, top, wide, top + high), 34, true);
            }));
        }
    }

    private void sponsorKind() {
        int kind = sponsorKind;
        back(Skips.NAMES[kind]);
        note(Skips.NOTES[kind]);
        section("Что делать");
        View[] actions = new View[Skips.ACTIONS.length];
        for (int i = 0; i < actions.length; i++) {
            actions[i] = choice("sb_a_" + Skips.IDS[kind], i, Skips.action(this, kind), Skips.ACTIONS[i],
                    Skips.ACTION_NOTES[i]);
        }
        group(actions);
        section("Цвет на полоске");
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(px(12), px(10), px(12), px(10));
        LinearLayout line = null;
        for (int i = 0; i < Skips.PALETTE.length; i++) {
            if (i % 6 == 0) {
                line = new LinearLayout(this);
                grid.addView(line, gap(-1, -2, 0));
            }
            final int color = Skips.PALETTE[i];
            android.widget.FrameLayout cell = new android.widget.FrameLayout(this);
            cell.addView(dot(color, color == Skips.color(this, kind)),
                    new android.widget.FrameLayout.LayoutParams(px(34), px(34), Gravity.CENTER));
            cell.setOnClickListener(v -> {
                Style.put(this, "sb_c_" + Skips.IDS[kind], color);
                show(false);
            });
            line.addView(cell, new LinearLayout.LayoutParams(0, px(48), 1f));
        }
        group(grid);
    }

    private View dot(int color, boolean chosen) {
        ImageView view = new ImageView(this);
        GradientDrawable round = new GradientDrawable();
        round.setShape(GradientDrawable.OVAL);
        round.setColor(color);
        // a rim, so black shows on a dark page and white on a light one
        round.setStroke(px(chosen ? 4 : 1), chosen ? Style.accent(this) : 0x80808080);
        view.setBackground(round);
        view.setMinimumWidth(px(22));
        view.setMinimumHeight(px(22));
        return view;
    }

    private SharedPreferences morphe() {
        return getSharedPreferences("morphe_prefs", Context.MODE_PRIVATE);
    }

    /** One switch over one or several settings of the base patches, named without "morphe_". */
    private View patch(String icon, String name, String note, boolean unset, String... keys) {
        return toggle(icon, name, note, morphe().getBoolean("morphe_" + keys[0], unset), on -> {
            SharedPreferences.Editor edit = morphe().edit();
            for (String key : keys) edit.putBoolean("morphe_" + key, on);
            edit.apply();
        });
    }

    /** Every place Shorts are offered in, by one switch. */
    private View shortsGone() {
        return toggle("tune", "Убрать Shorts совсем", "Кнопка внизу, полки в ленте, поиске и подписках",
                Style.prefs(this).getBoolean("no_shorts", false), on -> {
                    AiApply.write(AiApply.shortsGone(on), Ai.store(this));
                    show(false);
                });
    }

    private void restartRow() {
        note("Меняется после перезапуска YouTube.");
        group(row("motion", "Перезапустить YouTube", null, null, this::restart));
    }

    private void premium() {
        back("Premium");
        section("Реклама YouTube");
        group(patch("play", "Без рекламы", "Ролики перед и внутри видео, баннеры и окна в ленте", true,
                "hide_video_ads", "hide_general_ads", "hide_fullscreen_ads", "hide_player_popup_ads"));
        note("GIF в комментариях сюда добавить нельзя: их принимает только сервер YouTube и только от "
                + "аккаунтов с настоящим Premium.");
        restartRow();
    }

    private void hide() {
        back("Скрыть элементы");
        section("Нижняя панель");
        group(shortsGone(), flag("tune", "Кнопка Shorts", "Убрать из нижней панели", "hide_shorts"),
                toggle("tune", "Настройки вместо профиля", "Вкладка «Вы» заменяется кнопкой настроек",
                        Style.prefs(this).getBoolean("hide_you", false),
                        on -> AiApply.write(AiApply.hideYou(on), Ai.store(this))));
        section("Лента");
        group(patch("play", "Стримы", "Скрыть прямые трансляции", false, "hide_live_streams"),
                patch("group", "Посты сообщества", "Скрыть записи каналов", false,
                        "hide_community_posts", "hide_posts_shelf"),
                patch("info", "Просмотры", "Скрыть число просмотров", false, "hide_view_count"));
        section("Под видео");
        group(patch("star", "Лайки", "Скрыть кнопки «нравится»", false, "hide_like_dislike_button",
                        "hide_quick_actions_like_button", "hide_quick_actions_dislike_button"),
                patch("info", "Описание", "Скрыть блоки внутри описания", false, "hide_attributes_section",
                        "hide_chapters_section", "hide_explore_section", "hide_featured_links_section",
                        "hide_featured_videos_section", "hide_featured_playlists_section", "hide_hashtag_section",
                        "hide_how_this_was_made_section", "hide_info_cards_section", "hide_key_concepts_section",
                        "hide_transcript_section", "hide_video_details_section", "hide_channel_links_section",
                        "hide_featured_channels_section", "hide_ai_generated_video_summary_section",
                        "hide_ask_section"));
        restartRow();
    }

    private void subtitles() {
        back("Субтитры");
        sample(Preview.CAPTIONS);
        section("Стиль");
        View[] rows = new View[Subtitles.NAMES.length];
        for (int i = 0; i < rows.length; i++) {
            final int choice = i;
            rows[i] = option("tune", Subtitles.NAMES[i], null, Subtitles.choice(this) == i, () -> {
                Style.prefs(this).edit().putInt("subs", choice).apply();
                show(false);
            });
        }
        group(rows);
        restartRow();
    }

    private void wave() {
        back("Волнистая полоска");
        sample(Preview.WAVE);
        section("Плеер");
        group(toggle("motion", "Волна", "Просмотренное — волной, цветом вашего акцента",
                Style.prefs(this).getBoolean("wave", true),
                on -> {
                    Style.prefs(this).edit().putBoolean("wave", on).apply();
                    show(false);
                }));
        section("Сколько волн");
        choices("wave_length", Wave.LENGTHS, Wave.length(this));
        section("Высота");
        choices("wave_high", Wave.HEIGHTS, Wave.high(this));
        note("Меняется сразу: вернитесь к видео.");
    }

    private void sample(int what) {
        section("Предпросмотр");
        column.addView(new Preview(this, what), gap(-1, -2, 4));
    }

    private void avatars() {
        back("Форма аватарок");
        sample(Preview.AVATAR);
        section("Форма");
        shapes();
        section("Движение");
        group(toggle("motion", "Крутить", "Фигура медленно вращается, картинка стоит на месте",
                Style.prefs(this).getBoolean("avatar_spin", false),
                on -> {
                    Style.prefs(this).edit().putBoolean("avatar_spin", on).apply();
                    show(false);
                }));
        note("Действует на аватарки в ленте, под видео и в комментариях. У круга вращения не видно. "
                + "Вернитесь в ленту и пролистайте.");
    }

    /** The shape of YouTube's own round buttons: the style's, or one picked. */
    private void buttonShapes() {
        int chosen = Style.prefs(this).getInt("button_shape", -1);
        int[] offered = {-1, 0, 1, 2, 4, 5, 6, 8};
        View[] rows = new View[offered.length];
        for (int i = 0; i < offered.length; i++) {
            final int choice = offered[i];
            String name = choice < 0 ? "Как у стиля: " + Shapes.NAMES[Buttons.usual(Style.get(this))]
                    : choice == 0 ? "Круг (как в YouTube)" : Shapes.NAMES[choice];
            rows[i] = option("palette", name, null, chosen == choice, () -> {
                Style.put(this, "button_shape", choice);
                show(false);
            });
        }
        group(rows);
        note("Меняются кнопки самого YouTube: круглые принимают форму, у длинных край идёт волной или зубцами. "
                + "Кнопки, нарисованные иначе, остаются прежними.");
    }

    private void shapes() {
        LinearLayout row = null;
        for (int i = 0; i < Shapes.NAMES.length; i++) {
            final int choice = i;
            if (i % 4 == 0) {
                row = new LinearLayout(this);
                column.addView(row, gap(-1, -2, i == 0 ? 4 : 8));
            }
            Preview tile = Preview.tile(this, i, Shapes.shape(this) == i);
            tile.setOnClickListener(view -> {
                Style.prefs(this).edit().putInt("avatar_shape", choice).apply();
                show(false);
            });
            LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, -2, 1);
            if (i % 4 != 0) cell.setMarginStart(Math.round(8 * getResources().getDisplayMetrics().density));
            row.addView(tile, cell);
        }
    }

    private void choices(String key, String[] names, int chosen) {
        View[] rows = new View[names.length];
        for (int i = 0; i < rows.length; i++) {
            final int choice = i;
            rows[i] = option("motion", names[i], null, chosen == i, () -> {
                Style.prefs(this).edit().putInt(key, choice).apply();
                show(false);
            });
        }
        group(rows);
    }

    private void filter() {
        back("Фильтр видео");
        section("По времени публикации");
        View[] rows = new View[Filter.AGES.length];
        for (int i = 0; i < rows.length; i++) {
            final int choice = i;
            rows[i] = option("motion", Filter.AGES[i], null, Filter.age(this) == i, () -> {
                Filter.set(this, choice, Filter.words(this));
                show(false);
            });
        }
        group(rows);
        section("По хештегам и словам");
        String words = Filter.words(this);
        group(row("tune", "Что скрывать", words.isEmpty() ? "Ничего" : words.replace("\n", ", "), null, () -> {
            android.widget.EditText box = new android.widget.EditText(this);
            box.setText(words);
            box.setHint("#shorts\n#реклама\nслово");
            box.setMinLines(4);
            new Sheet(this).setTitle("По одному на строке")
                    .setView(box)
                    .setPositiveButton("Сохранить", (d, w) -> {
                        Filter.set(this, Filter.age(this), box.getText().toString().trim());
                        show(false);
                    })
                    .setNegativeButton("Отмена", null).show();
        }));
        note("Работает в ленте, подписках и поиске по тексту карточки: видео скрывается, если в нём есть "
                + "это слово или подпись о возрасте.");
        restartRow();
    }

    // ------------------------------------------------------------ admin panel

    private interface Answer {
        void got(org.json.JSONObject answer, String error);
    }

    private String adminKey; // only in memory: asked for again each time the panel is opened
    private Boolean mayAdmin; // may this phone's Google account see the panel (null: not known yet)
    private boolean bound;
    private String target = "";
    private int adminKind = 1;
    private org.json.JSONArray given;

    /** Asks the server as the administrator; the answer comes back on the screen's thread. */
    private void adminCall(String what, org.json.JSONObject body, String key, Answer then) {
        new Thread(() -> {
            try {
                org.json.JSONObject answer = Cloud.call("POST", "/admin/api/" + what, body, key, "x-admin");
                runOnUiThread(() -> then.got(answer, null));
            } catch (Cloud.Refused refused) {
                String why = refused.status == 401 ? "Неверный ключ"
                        : refused.status == 400 ? "Не похоже на юзернейм канала" : "Сервер ответил " + refused.status;
                runOnUiThread(() -> then.got(null, why));
            } catch (Exception offline) {
                runOnUiThread(() -> then.got(null, "Нет связи с сервером"));
            }
        }, "kitsutube-admin").start();
    }

    private void typed(String title, String hint, boolean secret, Typed then) {
        android.widget.EditText box = new android.widget.EditText(this);
        box.setHint(hint);
        box.setSingleLine();
        box.setInputType(android.text.InputType.TYPE_CLASS_TEXT | (secret
                ? android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                : android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | android.text.InputType.TYPE_TEXT_VARIATION_URI));
        new Sheet(this).setTitle(title).setView(box)
                .setPositiveButton("Готово", (d, w) -> then.take(box.getText().toString()))
                .setNegativeButton("Отмена", null).show();
    }

    private interface Who {
        void got(boolean open, boolean mine);
    }

    /** SHA-256 of the Google accounts on this phone (the server never sees an address). */
    private String[] accounts() {
        try {
            android.accounts.Account[] all = android.accounts.AccountManager.get(this).getAccountsByType("com.google");
            java.util.List<String> out = new java.util.ArrayList<>();
            for (int i = 0; i < all.length && out.size() < 5; i++) {
                byte[] sum = java.security.MessageDigest.getInstance("SHA-256")
                        .digest(all[i].name.trim().toLowerCase(java.util.Locale.ROOT)
                                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
                StringBuilder hex = new StringBuilder();
                for (byte b : sum) hex.append(String.format("%02x", b));
                out.add(hex.toString());
            }
            return out.toArray(new String[0]);
        } catch (Exception none) {
            return new String[0];
        }
    }

    /** Asks the server whether the panel is open to anyone yet and whether this phone's account is the one. */
    private void askWho(boolean force, Who then) {
        String[] mine = accounts();
        if (mine.length == 0) {
            then.got(false, false);
            return;
        }
        new Thread(() -> {
            try {
                org.json.JSONObject answer = Cloud.call("POST", "/admin/api/me",
                        new org.json.JSONObject().put("h", new org.json.JSONArray(java.util.Arrays.asList(mine))), null);
                boolean open = answer.optBoolean("open"), admin = answer.optBoolean("admin");
                runOnUiThread(() -> then.got(open, admin));
            } catch (Exception offline) {
                runOnUiThread(() -> then.got(false, false));
            }
        }).start();
    }

    private void admin() {
        back("Админ-панель");
        Style.prefs(this).edit().remove("admin_key").apply();
        if (!Boolean.TRUE.equals(mayAdmin)) {
            note("Эта панель открыта только аккаунту создателя.");
            return;
        }
        String key = adminKey;
        if (key == null) {
            note("Только для создателя KitsuTube. Ключ спрашивается при каждом входе, нигде не сохраняется "
                    + "и уходит только на сервер KitsuTube.");
            group(row("lock", "Ввести ключ", "Ключ администратора", null,
                    () -> typed("Ключ администратора", "ключ", true, words -> {
                        String typed = words.trim();
                        if (typed.isEmpty()) return;
                        adminCall("list", new org.json.JSONObject(), typed, (answer, error) -> {
                            if (error != null) {
                                Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                                return;
                            }
                            adminKey = typed;
                            given = answer.optJSONArray("badges");
                            show(false);
                        });
                    })));
            return;
        }
        section("Аккаунт");
        group(row("lock", bound ? "Отвязать этот аккаунт" : "Привязать этот аккаунт",
                bound ? "Панель перестанет показываться с него"
                        : "Пока ни один не привязан, панель видна всем с ключом",
                null, () -> {
                    String[] mine = accounts();
                    if (mine.length == 0) {
                        Toast.makeText(this, "На телефоне нет аккаунта Google", Toast.LENGTH_LONG).show();
                        return;
                    }
                    try {
                        org.json.JSONObject body = new org.json.JSONObject()
                                .put("h", new org.json.JSONArray(java.util.Arrays.asList(mine)));
                        adminCall(bound ? "unbind" : "bind", body, key, (answer, error) -> {
                            if (error != null) {
                                Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                                if (error.equals("Неверный ключ")) leave();
                                return;
                            }
                            bound = !bound;
                            Toast.makeText(this, bound ? "Аккаунт привязан" : "Аккаунт отвязан", Toast.LENGTH_SHORT).show();
                            show(false);
                        });
                    } catch (org.json.JSONException impossible) {
                        throw new IllegalStateException(impossible);
                    }
                }));
        section("Выдать значок");
        group(row("group", "Канал", target.isEmpty() ? "Юзернейм или ссылка на канал" : "@" + target.replaceFirst("^@", ""),
                null, () -> typed("Канал", "@юзернейм или ссылка", false, words -> {
                    target = words.trim();
                    show(false);
                })));
        View[] kinds = new View[Badges.KINDS.length];
        for (int i = 0; i < kinds.length; i++) {
            final int which = i;
            ImageView picture = new ImageView(this);
            picture.setImageBitmap(Badges.picture(this, i));
            picture.setLayoutParams(new LinearLayout.LayoutParams(px(44), px(44)));
            kinds[i] = row(i == adminKind ? "check" : "star", Badges.TITLES[i],
                    i == adminKind ? "Выбрано" : null, picture, () -> {
                        adminKind = which;
                        show(false);
                    });
        }
        group(kinds);
        group(row("check", "Выдать значок", target.isEmpty() ? "Сначала укажите канал" : "Каналу @" + target.replaceFirst("^@", ""),
                null, () -> {
                    if (target.isEmpty()) {
                        Toast.makeText(this, "Сначала укажите канал", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    try {
                        org.json.JSONObject body = new org.json.JSONObject().put("handle", target)
                                .put("kind", Badges.KINDS[adminKind]);
                        adminCall("grant", body, key, (answer, error) -> {
                            if (error != null) {
                                Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                                if (error.equals("Неверный ключ")) leave();
                                return;
                            }
                            Toast.makeText(this, "Выдано: @" + answer.optString("handle"), Toast.LENGTH_SHORT).show();
                            target = "";
                            given = null;
                            show(false);
                        });
                    } catch (org.json.JSONException impossible) {
                        throw new IllegalStateException(impossible);
                    }
                }));
        section("Выданные значки");
        if (given == null) {
            note("Загружаю список…");
            adminCall("list", new org.json.JSONObject(), key, (answer, error) -> {
                if (error != null) {
                    Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                    if (error.equals("Неверный ключ")) leave();
                    return;
                }
                given = answer.optJSONArray("badges");
                if (where == ADMIN) show(false);
            });
        } else if (given.length() == 0) {
            note("Пока никому не выдано.");
        } else {
            View[] all = new View[given.length()];
            for (int i = 0; i < all.length; i++) {
                org.json.JSONObject one = given.optJSONObject(i);
                String handle = one.optString("handle"), name = one.optString("name");
                String[] worn = one.optString("kind").split(",");
                int index = Math.max(0, Badges.index(worn[0]));
                StringBuilder titles = new StringBuilder();
                for (String kind : worn) {
                    if (Badges.index(kind) < 0) continue;
                    titles.append(titles.length() == 0 ? "" : ", ").append(Badges.TITLES[Badges.index(kind)]);
                }
                ImageView picture = new ImageView(this);
                picture.setImageBitmap(Badges.picture(this, index));
                picture.setLayoutParams(new LinearLayout.LayoutParams(px(36), px(36)));
                all[i] = row("star", "@" + handle,
                        titles + (name.isEmpty() ? "" : " · " + name), picture,
                        () -> new Sheet(this).setTitle("Забрать все значки у @" + handle + "?")
                                .setPositiveButton("Забрать", (d, w) -> {
                                    try {
                                        adminCall("revoke", new org.json.JSONObject().put("handle", handle), key,
                                                (answer, error) -> {
                                                    if (error != null) {
                                                        Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                                                        return;
                                                    }
                                                    given = null;
                                                    show(false);
                                                });
                                    } catch (org.json.JSONException impossible) {
                                        throw new IllegalStateException(impossible);
                                    }
                                }).setNegativeButton("Отмена", null).show());
            }
            group(all);
        }
        note("Список значков телефоны берут раз в полчаса, поэтому новый значок появляется не сразу.");
        group(row("lock", "Выйти из панели", "Ключ придётся ввести заново", null, this::leave));
    }

    private void leave() {
        adminKey = null;
        given = null;
        show(false);
    }

    private void badges() {
        back("Значки");
        if (!Auth.allows(this)) {
            group(row("lock", "Значки закрыты", "Подтвердите Telegram, и они появятся", null,
                    () -> confirmed(() -> show(false))));
        }
        group(flag("star", "Показывать значки", "Рядом с именем канала", "badges"),
                go("info", "Все значки", "Какие бывают и за что даются", ALL_BADGES));
        if (Auth.allows(this)) worn();
    }

    /** The server's answer about one's own badges (null: not had yet), and what went wrong. */
    private org.json.JSONObject myBadges;
    private String myWords = "";
    private boolean askingMine;

    /** A code that ties this channel to the Telegram account that sends it to the bot. */
    private void starsCode(String handle) {
        Toast.makeText(this, "Получаю код…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String code = null;
            try {
                code = Stars.code(handle);
            } catch (Exception failed) {
                android.util.Log.w("KitsuTube", "stars: " + failed.getClass().getSimpleName() + " " + failed.getMessage());
            }
            final String got = code;
            runOnUiThread(() -> {
                if (got == null) {
                    Toast.makeText(this, "Не получилось, попробуйте позже", Toast.LENGTH_LONG).show();
                    return;
                }
                if (!Stars.BOT.isEmpty()) {
                    startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse("https://t.me/" + Stars.BOT + "?start=link_" + got)));
                    return;
                }
                new Sheet(this).setTitle("Код: " + got)
                        .setMessage("Отправьте боту: /link " + got + "\nКод действует 10 минут.")
                        .setPositiveButton("Понятно", null).show();
            });
        }, "kitsutube-stars-link").start();
    }

    /** Which of one's own badges are shown beside the name. */
    private void worn() {
        section("Мои значки в профиле");
        final String handle = Style.prefs(this).getString("my_handle", Style.prefs(this).getString("saga_handle", ""));
        View channel = row("group", "Мой канал", handle.isEmpty() ? "Укажите свой @юзернейм" : "@" + handle, null,
                () -> typed("Ваш @юзернейм на YouTube", "@name", false, typedText -> {
                    String name = typedText.trim().replaceFirst("^.*@", "").toLowerCase(java.util.Locale.ROOT);
                    Style.prefs(this).edit().putString("my_handle", name).apply();
                    myBadges = null;
                    myWords = "";
                    show(false);
                }));
        if (handle.isEmpty()) {
            group(channel);
            return;
        }
        if (Stars.enabled()) {
            group(row("star", "Статус за звёзды Telegram", "Получить код для привязки этого канала", null,
                    () -> starsCode(handle)));
        }
        if (myBadges == null) {
            group(channel, row("info", myWords.isEmpty() ? "Загружаю…" : myWords,
                    myWords.isEmpty() ? null : "Нажмите, чтобы повторить", null, () -> {
                        myWords = "";
                        show(false);
                    }));
            if (myWords.isEmpty()) askMine(handle, null);
            return;
        }
        final org.json.JSONArray have = myBadges.optJSONArray("have"), shown = myBadges.optJSONArray("shown");
        java.util.List<View> rows = new java.util.ArrayList<>();
        rows.add(channel);
        for (int i = 0; have != null && i < have.length(); i++) {
            final String kind = have.optString(i);
            int at = Badges.index(kind);
            if (at < 0) continue;
            boolean on = false;
            for (int j = 0; shown != null && j < shown.length(); j++) on |= kind.equals(shown.optString(j));
            rows.add(toggle("star", Badges.TITLES[at], on ? "Показывается" : "Скрыт", on, now -> {
                org.json.JSONArray keep = new org.json.JSONArray();
                for (int j = 0; shown != null && j < shown.length(); j++) {
                    if (!kind.equals(shown.optString(j))) keep.put(shown.optString(j));
                }
                if (now && keep.length() >= 4) {
                    Toast.makeText(this, "Надеть можно четыре. Сначала выключите один", Toast.LENGTH_LONG).show();
                    show(false);
                    return;
                }
                if (now) keep.put(kind);
                if (keep.length() == 0) {
                    Toast.makeText(this, "Хотя бы один значок должен остаться", Toast.LENGTH_LONG).show();
                    show(false);
                    return;
                }
                askMine(handle, keep);
            }));
        }
        if (rows.size() == 1) {
            rows.add(row("info", "У этого канала пока нет значков", "Как их получить, написано во «Все значки»",
                    null, null));
        }
        group(rows.toArray(new View[0]));
        note("Надеть можно до четырёх значков. Выбор видят все. Он закрепляется за вашим подтверждённым Telegram: другой аккаунт его не изменит. "
                + "У других пользователей обновится в течение получаса.");
    }

    /** Asks the server for one's badges, or saves which of them to show. */
    private void askMine(String handle, org.json.JSONArray keep) {
        if (askingMine) return;
        askingMine = true;
        new Thread(() -> {
            org.json.JSONObject answer = null;
            String words = "";
            try {
                String code = Auth.grant(this, Auth.APP);
                if (code == null) {
                    words = "Подтвердите Telegram заново";
                } else {
                    org.json.JSONObject send = new org.json.JSONObject().put("code", code).put("handle", handle);
                    if (keep != null) send.put("show", keep);
                    answer = Cloud.call("POST", "/mine", send, null);
                }
            } catch (Cloud.Refused no) {
                words = no.status == 403
                        ? "Этот канал настраивает другой Telegram" : "Сервер отказал, проверьте @юзернейм";
            } catch (Exception offline) {
                words = "Нет связи с сервером";
                android.util.Log.w("KitsuTube", "badges: " + offline);
            }
            final org.json.JSONObject got = answer;
            final String said = words;
            runOnUiThread(() -> {
                askingMine = false;
                if (got != null) {
                    myBadges = got;
                    if (keep != null) {
                        Badges.forget();
                        Badges.refresh(this);
                    }
                } else if (keep == null) {
                    myWords = said;
                } else {
                    Toast.makeText(this, said, Toast.LENGTH_LONG).show();
                }
                if (!isFinishing() && !isDestroyed() && where == BADGES) show(false);
            });
        }, "kitsutube-mine").start();
    }

    private void allBadges() {
        back("Все значки");
        section("Какие бывают и за что даются");
        View[] kinds = new View[Badges.KINDS.length];
        for (int i = 0; i < kinds.length; i++) {
            ImageView picture = new ImageView(this);
            picture.setImageBitmap(Badges.picture(this, i));
            picture.setLayoutParams(new LinearLayout.LayoutParams(px(44), px(44)));
            kinds[i] = row("star", Badges.TITLES[i],
                    Badges.KINDS[i].equals("player") && Game.over()
                            ? "Мини-игра закончилась 10 января. Бейджик остался у тех, кто успел"
                            : Badges.ABOUT[i], picture, null);
        }
        group(kinds);
        note("Значки выдаёт создатель по юзернейму канала (@имя). Приложение раз в полчаса берёт общий список "
                + "значков с сервера KitsuTube.");
    }

    private void icons() {
        back("Иконки");
        section("Иконка на рабочем столе");
        View[] rows = new View[Icons.NAMES.length];
        int chosen = Icons.chosen(this);
        for (int i = 0; i < rows.length; i++) {
            final int choice = i;
            ImageView picture = new ImageView(this);
            picture.setImageBitmap(Icons.picture(this, i, px(56)));
            rows[i] = row(chosen == i ? "check" : "star", Icons.NAMES[i], chosen == i ? "Выбрана" : null, picture,
                    () -> {
                        Icons.choose(this, choice);
                        show(false);
                    });
        }
        group(rows);
        note("Значок на рабочем столе сменится через несколько секунд. Если ярлык пропал, "
                + "добавьте его заново из списка приложений.");
    }

    private void typing() {
        back("Набор текста");
        section("Попробуйте");
        android.widget.EditText field = new android.widget.EditText(this);
        field.setHint("Напечатайте что-нибудь");
        field.setTextColor(Style.ink(this));
        field.setHintTextColor(Style.ink(this) & 0x00FFFFFF | 0x80000000);
        field.setTextSize(22);
        field.setSingleLine(true);
        if (ios()) {
            field.setPadding(px(16), px(14), px(16), px(14));
            group(field);
        } else {
            column.addView(field, gap(-1, -2, 4));
        }
        Typing.attach(getWindow().getDecorView());
        section("Голосовой ввод");
        group(toggle("mic", "Микрофон в комментариях и Kitsu AI",
                "Речь распознаётся на телефоне и никуда не отправляется", Voice.on(this), on -> {
            Style.prefs(this).edit().putBoolean("voice", on).apply();
            show(false);
        }));
        if (Voice.on(this)) choices("voice_lang", Voice.NAMES, Voice.lang(this));
        section("Анимация набора");
        group(toggle("tune", "Анимация", "В поиске, комментариях и других полях", Typing.on(this), on -> {
            Style.prefs(this).edit().putBoolean("typing", on).apply();
            show(false);
        }));
        if (!Typing.on(this)) return;
        section("Как появляются буквы");
        choices("typing_style", Typing.STYLES, Typing.style(this));
        slider("Длительность", "typing_time", Typing.time(this), 80, 800, " мс");
        if (Typing.style(this) != 2) {
            slider("Размах", "typing_height", Typing.height(this), 10, 150, "%");
        }
        group(toggle("palette", "Цветная вспышка", "Буква появляется цветом акцента", Typing.tinted(this),
                on -> Style.prefs(this).edit().putBoolean("typing_colour", on).apply()));
    }

    private void motionBlur() {
        back("Motion blur");
        Streak.attach(getWindow().getDecorView());
        section("Интерфейс");
        group(toggle("motion", "Размытие в движении", "Списки плавно размываются, пока листаются",
                Streak.on(this), on -> {
                    Style.prefs(this).edit().putBoolean("motion_blur", on).apply();
                    show(false);
                }));
        if (Streak.on(this)) {
            slider("Сила", "blur_strength", Streak.strength(this), 10, 150, "%");
            slider("Плавность затухания", "blur_trail", Streak.trail(this), 0, 100, "%");
            note("Полистайте эту страницу, чтобы увидеть.");
        }
        section("Видео");
        group(toggle("motion", "Шлейф у видео", "Прошлые кадры оставляют за движением мягкий след",
                Motion.on(this), on -> {
                    Style.prefs(this).edit().putBoolean("video_blur", on).apply();
                    Leak.forget(this);
                    show(false);
                }));
        if (Motion.on(this)) {
            slider("Сила", "motion_strength", Motion.strength(this), 10, 80, "%");
            slider("Длина шлейфа", "motion_trail", Motion.trail(this), 0, 100, "%");
            choices("Качество", "motion_quality", Motion.quality(this), Motion.QUALITY);
        }
        note("Шлейф работает на странице видео. Расходует батарею; если видео начало тормозить, выберите 480p. "
                + "На паузе картинка остаётся чёткой. Вернитесь к видео, чтобы увидеть изменения.");
    }

    private void slider(String name, String key, int value, int from, int to, String unit) {
        section(name);
        android.widget.TextView at = new android.widget.TextView(this);
        at.setText(value + unit);
        at.setTextColor(Style.ink(this));
        at.setGravity(android.view.Gravity.CENTER);
        Slide bar = new Slide(this, value, from, to, next -> {
            at.setText(next + unit);
            Style.prefs(this).edit().putInt(key, next).apply();
        });
        if (ios()) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(px(10), px(12), px(10), px(8));
            card.addView(at);
            card.addView(bar, gap(-1, -2, 4));
            group(card);
            return;
        }
        column.addView(at, gap(-1, -2, 4));
        column.addView(bar, gap(-1, -2, 4));
    }

    private void ambient() {
        back("Амбиент-свет");
        section("Режим");
        View[] modes = new View[Glow.MODES.length];
        for (int i = 0; i < modes.length; i++) {
            modes[i] = choice("ambient", i, Glow.mode(this), Glow.MODES[i], Glow.MODE_NOTES[i]);
        }
        group(modes);
        if (Glow.mode(this) != 0) {
            choices("Яркость", "ambient_power", Glow.power(this), Glow.POWERS);
            choices("Как далеко тянется", "ambient_size", Glow.size(this), Glow.SIZES);
            choices("Размытие", "ambient_soft", Glow.softness(this), Glow.SOFTNESS);
            choices("Качество отражения", "ambient_quality", Glow.quality(this), Glow.QUALITY);
        }
        note("Свет виден на странице видео, в комментариях и по бокам на весь экран. Лучше всего в тёмной "
                + "теме. Свой «Амбиент-режим» YouTube в настройках плеера можно выключить, чтобы они не "
                + "накладывались.");
    }

    private void choices(String title, String key, int now, String[] names) {
        section(title);
        View[] rows = new View[names.length];
        for (int i = 0; i < rows.length; i++) rows[i] = choice(key, i, now, names[i], null);
        group(rows);
    }

    private View choice(String key, int value, int now, String name, String note) {
        return option("contrast", name, note, value == now, () -> {
            Style.put(this, key, value);
            if (key.equals("ambient")) Leak.forget(this);
            show(false);
        });
    }

    private void net() {
        back("Регион и доступ");
        section("Регион YouTube");
        View[] regions = new View[Net.REGIONS.length];
        for (int i = 0; i < regions.length; i++) {
            final int choice = i;
            regions[i] = option("link", Net.REGIONS[i], null, Net.region(this) == i, () -> {
                Style.put(this, "region", choice);
                Net.region(this, choice);
                again();
            });
        }
        group(regions);
        note("Это настройка «Местоположение» самого YouTube: от неё зависят тренды, рекомендации и то, что "
                + "доступно в вашей стране. Адрес телефона она не меняет и заблокированный YouTube сама не открывает.");

        section("Если YouTube заблокирован");
        group(go("lock", "ByeDPI", ByeDpi.on(this) ? "Включён: настройки ниже пока не действуют"
                : "Обход DPI-блокировок прямо на телефоне, без серверов", BYEDPI));
        View[] routes = new View[Net.ORDER.length];
        for (int i = 0; i < routes.length; i++) {
            final int choice = Net.ORDER[i];
            final boolean shut = choice == Net.RELAY && !Auth.allows(this);
            routes[i] = option("lock", Net.ROUTES[choice], Net.ROUTE_NOTES[choice] + (shut ? " · нужно подтвердить Telegram" : ""),
                    Net.route(this) == choice, () -> {
                if (shut) {
                    confirmed(this::again);
                    return;
                }
                if (choice == Net.OWN && Net.address(Net.proxy(this)) == null) {
                    askProxy();
                    return;
                }
                Style.put(this, "route", choice);
                again();
            });
        }
        group(routes);
        note("«Авто» включает обход сама с российской SIM или сетью, иначе работает как обычный YouTube. "
                + "«Через сервер KitsuTube» пускает весь трафик YouTube через наш сервер. Вход в аккаунт идёт через "
                + "MicroG и обход не использует. Проверка доступа лежит в «Логи»."
                + (Dpi.served.get() > 0 ? "\nСоединений через обход с запуска: " + Dpi.served.get() : ""));
    }

    /** "Регион и доступ" → "ByeDPI". */
    private void byeDpi() {
        back("ByeDPI");
        if (!ByeDpi.supported(this)) {
            note("В этой сборке или на этом телефоне ByeDPI недоступен: нужны arm64 или arm (32 бита).");
            return;
        }
        final java.util.Properties status = ByeDpi.status(this);
        final String state = status.getProperty("state", "off");
        final boolean on = ByeDpi.on(this);
        String words;
        switch (state) {
            case "working": words = "Работает"; break;
            case "starting": words = "Запускается…"; break;
            case "searching": words = "Ищет стратегию…"; break;
            case "failed": words = "Не работает"; break;
            case "paused": words = "На паузе"; break;
            case "error": words = "Не работает"; break;
            default: words = on ? "Включится при открытии YouTube" : "Выключен";
        }
        String detail = status.getProperty("detail", "");
        String using = status.getProperty("preset", "");

        section("Состояние");
        group(toggle("lock", "ByeDPI", "Только трафик YouTube, остальные приложения не затрагиваются", on, value -> {
                    if (value) askByeDpi();
                    else turnOffByeDpi();
                }),
                row("info", words, detail.isEmpty() ? (using.isEmpty() ? "" : "Стратегия «" + using + "»")
                        : detail, null, null),
                row("check", "Проверить заново", ByeDpi.manual(this) ? "Проверить выбранные параметры"
                        : "Перебрать стратегии для нынешней сети", null, () -> {
                    ByeDpi.send(this, ByeDpiService.TEST);
                    column.postDelayed(() -> watchByeDpi(""), 700);
                }),
                toggle("check", "Запускать вместе с YouTube", "Без этого ByeDPI включается вручную",
                        ByeDpi.autostart(this), value ->
                                Style.prefs(this).edit().putBoolean("byedpi_auto_start", value).apply()));
        String wifi = status.getProperty("wifi", ""), mobile = status.getProperty("mobile", "");
        if (!wifi.isEmpty() || !mobile.isEmpty()) {
            note("Найдено раньше. Wi-Fi: " + (wifi.isEmpty() ? "ещё не проверялась" : "«" + wifi + "»")
                    + ". Мобильная сеть: " + (mobile.isEmpty() ? "ещё не проверялась" : "«" + mobile + "»") + ".");
        }

        section("Стратегия");
        boolean manual = ByeDpi.manual(this);
        group(option("tune", "Авто", "Сама подбирает рабочую стратегию, для Wi-Fi и мобильной сети отдельно",
                        !manual, () -> byeDpiChoice(false, ByeDpi.preset(this))),
                option("tune", "Вручную", "Выбрать стратегию или свои параметры", manual,
                        () -> byeDpiChoice(true, ByeDpi.preset(this))));
        if (manual) {
            String chosen = ByeDpi.preset(this);
            View[] rows = new View[ByeDpiPlan.PRESETS.length + 1];
            for (int i = 0; i < ByeDpiPlan.PRESETS.length; i++) {
                ByeDpiPlan.Preset one = ByeDpiPlan.PRESETS[i];
                rows[i] = option("tune", one.name, one.args, chosen.equals(one.id),
                        () -> byeDpiChoice(true, one.id));
            }
            String custom = ByeDpi.custom(this);
            rows[ByeDpiPlan.PRESETS.length] = option("tune", "Свои параметры",
                    custom.isEmpty() ? "Командная строка ByeDPI, для опытных" : custom, chosen.equals("custom"),
                    this::askByeDpiOptions);
            group(rows);
        }
        group(row("back", "Сбросить", "Вернуть «Авто» и забыть свои параметры", null, () -> {
            Style.prefs(this).edit().remove("byedpi_manual").remove("byedpi_preset").remove("byedpi_custom").apply();
            byeDpiChanged();
        }));

        section("Отчёт");
        group(row("info", "Показать отчёт", "Телефон, сеть и лог проверок, без адресов сайтов и личных данных", null,
                () -> {
                    // the service adds how things stand right now
                    if (ByeDpi.running(this)) ByeDpi.send(this, ByeDpiService.REPORT);
                    column.postDelayed(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        String report = ByeDpi.report(this);
                        new Sheet(this).setTitle("Отчёт ByeDPI").setMessage(report)
                                .setPositiveButton("Скопировать", (d, w) -> copy(report))
                                .setNegativeButton("Закрыть", null).show();
                    }, 500);
                }));
        note("ByeDPI меняет то, как уходят первые пакеты, чтобы фильтр провайдера не узнал сайт. Трафик идёт "
                + "только к YouTube и Google, чужих серверов нет. Это помогает не везде: при блокировке по "
                + "IP-адресу и у части провайдеров не сработает ни одна стратегия, тогда нужен свой прокси "
                + "или VPN. Вход в аккаунт идёт через MicroG и через ByeDPI не проходит.\n"
                + "ByeDPI (MIT, hufrea), hev-socks5-tunnel (MIT, hev), lwIP (BSD).");
        if (on || state.equals("searching")) {
            final String seen = status.getProperty("at", "");
            column.postDelayed(() -> watchByeDpi(seen), 1500);
        }
    }

    /** Redraws the page when the service has written something new. */
    private void watchByeDpi(String seen) {
        if (where != BYEDPI || isFinishing() || isDestroyed()) return;
        if (!ByeDpi.status(this).getProperty("at", "").equals(seen)) show(false);
        else {
            final LinearLayout page = column;
            page.postDelayed(() -> {
                if (page == column) watchByeDpi(seen);
            }, 1500);
        }
    }

    private void askByeDpi() {
        Runnable go = () -> {
            Intent allow = android.net.VpnService.prepare(this);
            if (allow != null) startActivityForResult(allow, ALLOW_VPN);
            else turnOnByeDpi();
        };
        boolean other = !ByeDpi.up(this) && ByeDpi.otherVpn(this);
        new Sheet(this).setTitle(other ? "Сейчас работает другой VPN" : "Зачем нужно разрешение на VPN")
                .setMessage((other ? "Android держит только один VPN: если продолжить, другой отключится.\n\n" : "")
                        + "Android попросит разрешить VPN. Это VPN внутри телефона и только для YouTube: он "
                        + "нужен, чтобы пропустить трафик приложения через ByeDPI. Никаких серверов KitsuTube "
                        + "или чужих, другие приложения не затрагиваются.")
                .setPositiveButton("Продолжить", (d, w) -> go.run())
                .setNegativeButton("Отмена", (d, w) -> show(false)).show();
        show(false);
    }

    private void turnOnByeDpi() {
        SharedPreferences.Editor prefs = Style.prefs(this).edit().putBoolean("byedpi_on", true);
        // asked for from the window of a shut server: it has to come back by itself after the restart
        if (getIntent().getBooleanExtra("allow_byedpi", false)) prefs.putBoolean("byedpi_auto_start", true);
        prefs.apply();
        ByeDpi.send(this, ByeDpiService.START);
        show(false);
        // QUIC and a proxy are settled when the app starts: both change only with a restart
        if (ByeDpi.autostart(this) && !Net.byeDpi
                || Net.local != 0 || System.getProperty("https.proxyHost") != null) again();
        else column.postDelayed(() -> watchByeDpi(""), 700);
    }

    private void turnOffByeDpi() {
        Style.prefs(this).edit().putBoolean("byedpi_on", false).apply();
        if (ByeDpi.running(this)) ByeDpi.send(this, ByeDpiService.STOP);
        column.postDelayed(() -> show(false), 600);
    }

    private void byeDpiChoice(boolean manual, String preset) {
        Style.prefs(this).edit().putBoolean("byedpi_manual", manual).putString("byedpi_preset", preset).apply();
        byeDpiChanged();
    }

    private void byeDpiChanged() {
        if (ByeDpi.on(this)) ByeDpi.send(this, ByeDpiService.START);
        show(false);
    }

    private void askByeDpiOptions() {
        typed("Параметры ByeDPI", "--split 1+s --disorder 1", false, words -> {
            try {
                if (ByeDpiPlan.parse(words).isEmpty()) return;
            } catch (IllegalArgumentException no) {
                Toast.makeText(this, no.getMessage(), Toast.LENGTH_LONG).show();
                return;
            }
            Style.prefs(this).edit().putString("byedpi_custom", words.trim()).apply();
            byeDpiChoice(true, "custom");
        });
    }

    /** One line for the home page and the report. */
    private String telegram() {
        if (!Auth.enabled()) return "Сервис подтверждения пока не подключён";
        return Auth.verified(this) ? "Подтверждён: " + Auth.who(this) : "Не подтверждён: серверные функции закрыты";
    }

    private void account() {
        back("Telegram");
        section("Подтверждение аккаунта");
        if (!Auth.enabled()) {
            group(row("info", "Сервис не подключён", "Пока всё открыто без подтверждения", null, null));
        } else if (Auth.verified(this)) {
            group(row("group", "Подтверждён", Auth.who(this), null, null),
                    row("lock", "Выйти", "Токен будет стёрт с телефона", null, () -> {
                        Auth.forget(this);
                        show(false);
                    }));
        } else {
            Runnable redraw = () -> {
                if (!isFinishing() && !isDestroyed() && where == ACCOUNT) show(false);
            };
            Auth.resume(this, redraw);
            String words = Auth.progress;
            group(row("group", "Подтвердить через Telegram",
                    words.isEmpty() ? "Откроется бот: нажмите Start и «Да, это я»" : words, null,
                    () -> {
                        Auth.login(this, redraw);
                        show(false);
                    }));
            // while the answer is awaited the page looks again by itself
            if (Auth.waiting()) column.postDelayed(redraw, 2500);
        }
        section("Что открывается подтверждением");
        group(row("star", "Значки", "Значки каналов рядом с именем", null, null),
                row("lock", "Через сервер KitsuTube", "Трафик YouTube через наш сервер", null, null));
        note("Токен хранится только на этом телефоне, уходит только сервису подтверждения и в журналы не пишется. "
                + "Бот узнаёт ваш Telegram-имя и id, пароль или номер телефона ему не нужны.");
    }

    private void logs() {
        back("Логи");
        section("Проверка доступа");
        group(row("info", "Проверить доступ", "Какие серверы YouTube отвечают и каким способом", null,
                this::checkAccess));
        final String events = Dpi.journal();
        final String app = Journal.app();
        section("События обхода");
        column.addView(mono(events), gap(-1, -2, 4));
        section("Журнал приложения");
        note("Записи мода, ошибки и предупреждения YouTube, последние строки");
        column.addView(mono(app), gap(-1, -2, 4));
        group(row("tune", "Скопировать всё", "Отчёт о телефоне, события обхода и журнал", null,
                        () -> copy("KitsuTube " + VERSION + "\n" + environment() + "\nСобытия обхода\n" + events
                                + "\n\nЖурнал приложения\n" + app)),
                row("motion", "Обновить", null, null, () -> show(false)));
    }

    private TextView mono(String words) {
        TextView view = text(words, 11, false, Style.ink(this));
        view.setTypeface(android.graphics.Typeface.MONOSPACE);
        view.setTextIsSelectable(true);
        view.setPadding(px(16), px(8), px(16), px(8));
        return view;
    }

    /** What the report needs to know about the phone and the network, nothing personal. */
    private String environment() {
        StringBuilder r = new StringBuilder("Telegram: ").append(!Auth.enabled() ? "сервис не подключён"
                : Auth.verified(this) ? "подтверждён" : "не подтверждён").append('\n')
                .append("Телефон: Android ").append(android.os.Build.VERSION.RELEASE)
                .append(", режим «").append(Net.ROUTES[Net.route(this)]).append("», пояс ")
                .append(java.util.TimeZone.getDefault().getID()).append('\n');
        try {
            android.telephony.TelephonyManager phone = getSystemService(android.telephony.TelephonyManager.class);
            r.append("SIM: ").append(phone.getSimCountryIso()).append(", сеть: ").append(phone.getNetworkCountryIso())
                    .append(" ").append(phone.getNetworkOperatorName()).append('\n');
        } catch (RuntimeException none) {
            r.append("SIM: нет сведений\n");
        }
        try {
            android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
            android.net.NetworkCapabilities caps = cm.getNetworkCapabilities(cm.getActiveNetwork());
            r.append("Подключение:");
            if (caps == null) r.append(" нет");
            else {
                if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) r.append(" Wi-Fi");
                if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)) r.append(" мобильная сеть");
                if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) r.append(" VPN включён");
                else r.append(", VPN нет");
            }
            r.append('\n');
        } catch (RuntimeException none) {
            r.append("Подключение: нет сведений\n");
        }
        return r.toString();
    }

    private void checkAccess() {
        Toast.makeText(this, "Проверяю, это может занять пару минут…", Toast.LENGTH_LONG).show();
        new Thread(() -> {
            String report = "KitsuTube " + VERSION + "\n" + environment() + "\n" + Dpi.check();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                new Sheet(this).setTitle("Проверка доступа").setMessage(report)
                        .setPositiveButton("Скопировать", (d, w) -> copy(report))
                        .setNegativeButton("Закрыть", null).show();
            });
        }, "kitsutube-check").start();
    }

    private void askProxy() {
        typed("Прокси: адрес:порт", "192.168.1.10:8080", false, typedText -> {
            if (Net.address(typedText) == null) {
                Toast.makeText(this, "Нужен адрес и порт, без пароля", Toast.LENGTH_LONG).show();
                return;
            }
            Style.prefs(this).edit().putString("proxy", typedText.trim()).putInt("route", Net.OWN).apply();
            again();
        });
    }

    /** Region and route are read when the app starts. */
    private void again() {
        show(false);
        new Sheet(this).setTitle("Перезапустить YouTube?")
                .setMessage("Изменение заработает после перезапуска.")
                .setPositiveButton("Перезапустить", (d, w) -> restart())
                .setNegativeButton("Позже", null).show();
    }

    private void plugins() {
        back("Плагины");
        section("Установка");
        group(row("folder", "Установить из файла", "Файл .kplugin", null, () -> startActivityForResult(
                        new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                .setType("*/*"), PICK_PLUGIN)),
                web("info", "Как написать плагин", "Руководство на GitHub",
                        "https://github.com/siggmaez/KitsuTube#плагины"));
        java.util.List<Plugins.Info> found = Plugins.installed(this);
        section(found.isEmpty() ? "Плагинов пока нет" : "Установленные");
        for (Plugins.Info info : found) {
            String broken = Plugins.errors.get(info.id);
            group(toggle("tune", info.name + " " + info.version, broken != null ? broken
                                    : info.author + (info.about.isEmpty() ? "" : " · " + info.about),
                            Plugins.enabled(this, info.id), on -> {
                                Plugins.enable(this, info.id, on);
                                again();
                            }),
                    row("style", "Настройки плагина", null, null, () -> {
                        Plugin plugin = Plugins.running(info.id);
                        boolean opened = false;
                        try {
                            opened = plugin != null && plugin.onSettings(this);
                        } catch (Throwable failed) {
                            Plugins.errors.put(info.id, "ошибка в настройках: " + failed);
                        }
                        if (!opened) {
                            Toast.makeText(this, plugin == null ? "Плагин не запущен: включите и перезапустите"
                                    : "У плагина нет настроек", Toast.LENGTH_SHORT).show();
                        }
                    }),
                    row("back", "Удалить", null, null, () -> new Sheet(this)
                            .setTitle("Удалить «" + info.name + "»?").setMessage("Файл и настройки плагина сотрутся.")
                            .setPositiveButton("Удалить", (d, w) -> {
                                Plugins.remove(this, info.id);
                                again();
                            })
                            .setNegativeButton("Отмена", null).show()));
        }
        note("Плагин — это программа внутри YouTube: ей доступно всё, что доступно приложению, включая ваш "
                + "аккаунт. Ставьте только от тех, кому доверяете.");
    }

    private void picked(Uri from) {
        try (java.io.InputStream in = getContentResolver().openInputStream(from)) {
            byte[] file = Plugins.all(in);
            Plugins.Info info = Plugins.read(file);
            new Sheet(this)
                    .setTitle("Установить «" + info.name + "»?")
                    .setMessage("Версия " + info.version + ", автор: " + info.author + "\n\n" + info.about
                            + "\n\nПлагин получит тот же доступ, что и приложение, включая ваш аккаунт. "
                            + "Ставьте его, только если доверяете автору.")
                    .setPositiveButton("Установить", (d, w) -> {
                        try {
                            Plugins.install(this, file, info);
                            again();
                        } catch (java.io.IOException failed) {
                            Toast.makeText(this, "Не установилось: " + failed.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    })
                    .setNegativeButton("Отмена", null).show();
        } catch (Exception broken) {
            Toast.makeText(this, "Это не плагин: " + broken.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void together() {
        back("Смотреть вместе");
        Runnable again = () -> {
            if (where == TOGETHER && !isFinishing()) show(false);
        };
        if (Together.code == null) {
            section("Комната на двоих, троих или четверых");
            group(row("play", "Создать комнату", "Вы ведущий: остальные смотрят то же, что и вы", null,
                            () -> Together.host(this, again)),
                    row("link", "Войти по коду", null, null,
                            () -> ask("Код комнаты", "", typed -> Together.join(this, typed, again))));
        } else {
            section(Together.hosting() ? "Вы ведущий" : "Вы гость");
            group(row("group", "Код: " + Together.code, Together.status + " · нажмите, чтобы скопировать", null,
                            () -> copy(Together.code)),
                    row("check", "Обновить", null, null, again),
                    row("back", Together.hosting() ? "Закрыть комнату" : "Выйти", null, null,
                            () -> Together.leave(again)));
        }
        note("Серверу KitsuTube уходят номер видео, место и пауза — без имён и аккаунтов. "
                + "Свернутое приложение видео не играет, поэтому держите его открытым.");
    }

    private interface Typed {
        void take(String words);
    }

    private void ask(String title, String hint, Typed then) {
        android.widget.EditText box = new android.widget.EditText(this);
        box.setHint(hint);
        box.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        new Sheet(this).setTitle(title).setView(box)
                .setPositiveButton("Готово", (d, w) -> then.take(box.getText().toString()))
                .setNegativeButton("Отмена", null).show();
    }

    private void copy(String words) {
        getSystemService(android.content.ClipboardManager.class)
                .setPrimaryClip(android.content.ClipData.newPlainText("KitsuTube", words));
        Toast.makeText(this, "Скопировано", Toast.LENGTH_SHORT).show();
    }

    /** The mod's switches, without the lock code. */
    private org.json.JSONObject switches() throws org.json.JSONException {
        org.json.JSONObject all = new org.json.JSONObject();
        for (java.util.Map.Entry<String, ?> one : Style.prefs(this).getAll().entrySet()) {
            // only the switches: not the lock code, a key, or the badge list
            if (!one.getKey().equals("pin") && (one.getValue() instanceof Boolean || one.getValue() instanceof Integer)) {
                all.put(one.getKey(), one.getValue());
            }
        }
        return all;
    }

    private void apply(org.json.JSONObject all) throws org.json.JSONException {
        SharedPreferences.Editor edit = Style.prefs(this).edit();
        java.util.Iterator<String> keys = all.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            Object value = all.get(key);
            if (key.equals("pin")) continue;
            if (value instanceof Boolean) edit.putBoolean(key, (Boolean) value);
            else if (value instanceof Integer) edit.putInt(key, (Integer) value);
        }
        edit.apply();
        Toast.makeText(this, "Настройки восстановлены", Toast.LENGTH_SHORT).show();
        recreate();
    }

    private void send() {
        new Thread(() -> {
            try {
                String code = Cloud.call("POST", "/settings", switches(), null).getString("code");
                runOnUiThread(() -> new Sheet(this).setTitle("Код: " + code)
                        .setMessage("Введите его на другом телефоне в течение 7 дней.")
                        .setPositiveButton("Скопировать", (d, w) -> copy(code))
                        .setNegativeButton("Закрыть", null).show());
            } catch (Exception failed) {
                runOnUiThread(() -> Toast.makeText(this, "Не отправилось", Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void receive(String typed) {
        String code = typed.trim().toUpperCase(java.util.Locale.ROOT);
        if (!code.matches("[A-Z2-9]{8}")) {
            Toast.makeText(this, "В коде 8 знаков", Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(() -> {
            try {
                org.json.JSONObject all = Cloud.call("GET", "/settings/" + code, null, null);
                runOnUiThread(() -> {
                    try {
                        apply(all);
                    } catch (org.json.JSONException broken) {
                        Toast.makeText(this, "Не разобрать ответ", Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Exception failed) {
                runOnUiThread(() -> Toast.makeText(this, "Такого кода нет", Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void privacy() {
        back("Приватность");
        section("Вход");
        boolean set = Extras.hasPin(this);
        group(row("lock", set ? "Сменить код" : "Поставить код", "Спрашивается при каждом входе в приложение",
                        null, this::askPin),
                row("check", "Убрать код", set ? "Сейчас включён" : "Сейчас выключен", null, () -> {
                    Extras.setPin(this, null);
                    Extras.locked = false;
                    show(false);
                }));
        section("Ссылки");
        group(flag("link", "Чистые ссылки", "Из копируемых ссылок убираются метки слежки", "cleanlinks"));
    }

    private void askPin() {
        android.widget.EditText code = new android.widget.EditText(this);
        code.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        new Sheet(this).setTitle("Новый код: от 4 до 8 цифр").setView(code)
                .setPositiveButton("Сохранить", (d, w) -> {
                    String typed = code.getText().toString();
                    if (typed.length() < 4 || typed.length() > 8) {
                        Toast.makeText(this, "Нужно от 4 до 8 цифр", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Extras.setPin(this, typed);
                    Extras.locked = false;
                    show(false);
                })
                .setNegativeButton("Отмена", null).show();
    }

    private void fun() {
        back("Фишки и комфорт");
        section("Развлечения");
        group(flag("star", "Кот", "Гуляет над нижней панелью", "cat"));
        section("Комфорт");
        group(patch("play", "Фоновый режим", "Звук играет при выключенном экране и в других приложениях",
                        true, "remove_background_playback_restrictions"),
                flag("contrast", "Защита от выгорания", "Раз в минуту сдвигает картинку на пару точек", "burn"),
                flag("motion", "Точки против укачивания", "Неподвижные точки по краям экрана", "dots_motion"));
        note("Фоновый режим меняется после перезапуска, остальное — после возврата на экран YouTube.");
        group(row("motion", "Перезапустить YouTube", null, null, this::restart));
    }

    private void stats() {
        back("Итоги недели");
        int seconds = 0, videos = 0, skipped = 0;
        for (int i = 0; i < 7; i++) {
            seconds += Extras.total(this, "seconds_", i);
            videos += Extras.total(this, "videos_", i);
            skipped += Extras.total(this, "skipped_", i);
        }
        section("За 7 дней");
        group(row("motion", time(seconds), "в приложении", null, null),
                row("play", String.valueOf(videos), "видео запущено", null, null),
                row("check", time(skipped), "рекламных вставок пропущено", null, null));
        section("По дням");
        View[] days = new View[7];
        for (int i = 0; i < 7; i++) {
            String when = i == 0 ? "Сегодня" : i == 1 ? "Вчера" : i + " дн. назад";
            days[i] = row("info", when, time(Extras.total(this, "seconds_", i)) + " · видео: "
                    + Extras.total(this, "videos_", i), null, null);
        }
        group(days);
        note("Считается только на этом телефоне и никуда не отправляется.");
    }

    private static String time(int seconds) {
        if (seconds < 60) return seconds + " сек";
        if (seconds < 3600) return seconds / 60 + " мин";
        return seconds / 3600 + " ч " + seconds / 60 % 60 + " мин";
    }

    private void service() {
        back("Служебное");
        section("Настройки");
        group(row("folder", "Сохранить настройки", "Файл в Загрузки/KitsuTube, код в него не попадает",
                        null, this::backup),
                row("download", "Восстановить из файла", null, null, () -> startActivityForResult(
                        new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                .setType("*/*"), PICK_BACKUP)));
        section("Перенос на другой телефон");
        group(row("link", "Отправить по коду", "Настройки без кода входа, хранятся 7 дней", null, this::send),
                row("download", "Получить по коду", null, null, () -> ask("Код настроек", "", this::receive)));
        section("Обновления");
        group(toggle("info", "Сообщать о новых версиях", "Окно, когда на GitHub выходит релиз",
                        Style.prefs(this).getBoolean("updates", true),
                        on -> Style.prefs(this).edit().putBoolean("updates", on).apply()),
                row("download", "Проверить сейчас", "Релизы на GitHub", null, this::update));
        section("Диагностика");
        String report = diagnostics();
        group(row("tune", "Скопировать отчёт", report, null, () -> {
            getSystemService(android.content.ClipboardManager.class)
                    .setPrimaryClip(android.content.ClipData.newPlainText("KitsuTube", report));
            Toast.makeText(this, "Скопировано", Toast.LENGTH_SHORT).show();
        }));
    }

    private String diagnostics() {
        String microg = "нет";
        try {
            microg = getPackageManager().getPackageInfo("app.revanced.android.gms", 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException missing) {
            // said as it is
        }
        return "KitsuTube " + VERSION + " · YouTube 21.35.448\nAndroid " + android.os.Build.VERSION.RELEASE
                + " · " + android.os.Build.MODEL + " · " + android.os.Build.SUPPORTED_ABIS[0]
                + "\nMicroG: " + microg + "\n" + Watch.report();
    }

    private void backup() {
        try {
            Files.publish(this, new java.io.ByteArrayInputStream(switches().toString(1)
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)), "kitsutube-settings.json",
                    "application/json");
            Toast.makeText(this, "Сохранено в Загрузки/KitsuTube", Toast.LENGTH_SHORT).show();
        } catch (Exception broken) {
            Toast.makeText(this, "Не сохранилось: " + broken.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == ALLOW_AI_VPN) {
            if (aiRows != null && result != RESULT_OK) {
                aiConfirmed.remove("byedpi");
                Toast.makeText(this, "Без разрешения на VPN ByeDPI не включится", Toast.LENGTH_LONG).show();
                aiRows.removeIf(one -> one.setting.id.equals("byedpi"));
            }
            aiWrite();
            return;
        }
        if (request == ALLOW_VPN) {
            if (result == RESULT_OK) turnOnByeDpi();
            else Toast.makeText(this, "Без разрешения на VPN ByeDPI не работает", Toast.LENGTH_LONG).show();
            return;
        }
        if (result != RESULT_OK || data == null) return;
        if (request == PICK_FONT || request == PICK_EMOJI || request == PICK_STYLE) {
            imported(request, data.getData());
            return;
        }
        if (request == PICK_PLUGIN) {
            picked(data.getData());
            return;
        }
        if (request != PICK_BACKUP) return;
        try (java.io.InputStream in = getContentResolver().openInputStream(data.getData())) {
            byte[] bytes = new byte[1 << 16];
            int length = 0;
            for (int n; length < bytes.length && (n = in.read(bytes, length, bytes.length - length)) > 0; ) {
                length += n;
            }
            apply(new org.json.JSONObject(
                    new String(bytes, 0, length, java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception broken) {
            Toast.makeText(this, "Это не файл настроек KitsuTube", Toast.LENGTH_LONG).show();
        }
    }

    private void update() {
        Toast.makeText(this, "Проверяю…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String words;
            try {
                Updates.Release release = Updates.latest();
                words = release == null ? "Релизов пока нет" : Updates.newer(release.version, VERSION)
                        ? "Вышла версия " + release.version : "У вас последняя версия";
            } catch (Exception offline) {
                words = "Не получилось проверить";
            }
            String said = words;
            runOnUiThread(() -> {
                Toast.makeText(this, said, Toast.LENGTH_LONG).show();
                if (said.startsWith("Вышла")) Updates.download(this, 2);
            });
        }, "kitsutube-update").start();
    }

    // ------------------------------------------------------------ Kitsu AI

    private static java.util.List<AiApply.Row> aiRows;
    private static java.util.Set<String> aiConfirmed;

    /** The way into the assistant, above everything else. */
    private String greeting;

    /** The way to Kitsu: a round button with a star, in the top right corner of the mod's first page. */
    private View kitsuAi(int plate, int star) {
        ImageView button = new ImageView(this);
        button.setImageDrawable(new Glyph("star", star));
        button.setPadding(px(13), px(13), px(13), px(13));
        android.graphics.drawable.GradientDrawable circle = new android.graphics.drawable.GradientDrawable();
        circle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        circle.setColor(plate);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33808080), circle, null));
        button.setContentDescription("Kitsu AI");
        button.setOnClickListener(v -> open(AI));
        return button;
    }

    /** Over an empty chat: a greeting in the middle of the screen. */
    private void welcome() {
        column.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        TextView hello = text(greeting, 28, false, Style.ink(this));
        if (Letters.chosen(this) == null && Style.fontChoice(this) == 0 && Style.get(this) != Style.TERMINAL) {
            hello.setTypeface(android.graphics.Typeface.SERIF);
        }
        hello.setGravity(Gravity.CENTER);
        ImageView mark = new ImageView(this);
        mark.setImageDrawable(new Glyph("star", Style.accent(this) | 0xFF000000));
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.VERTICAL);
        line.setGravity(Gravity.CENTER);
        line.addView(mark, new LinearLayout.LayoutParams(px(40), px(40)));
        line.addView(hello, gap(-1, -2, 10));
        TextView hint = text(Ai.t("Напишите, что поменять в настройках, или просто поболтаем",
                "Tell me what to change in the settings, or just chat"), 14, false, Style.ink(this));
        hint.setAlpha(0.6f);
        hint.setGravity(Gravity.CENTER);
        line.addView(hint, gap(-1, -2, 6));
        column.addView(line, gap(-1, -2, 8));
    }

    /** "Kitsu AI" as a chat. The model only proposes: nothing changes until "Применить". */
    private void assistant() {
        back("Kitsu AI");
        Ai.changed = () -> {
            if (where == AI && !isFinishing() && !isDestroyed()) show(false);
        };
        if (Ai.chat.isEmpty() && !Ai.busy && Ai.rows.isEmpty()) welcome();
        for (Ai.Turn turn : Ai.chat) bubble(turn.mine, turn.words);
        if (Ai.busy) aiThinking();
        if (!Ai.rows.isEmpty()) aiCard();
        else if (!Ai.history(this).isEmpty()) {
            group(row("back", Ai.t("Вернуть как было", "Undo"), null, null, this::aiUndo));
        }

        column.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        String[] hints = {Ai.t("Убери шортсы", "Remove Shorts"), Ai.t("Включи снег", "Turn on snow"),
                Ai.t("Сделай тёмную тему", "Make the theme dark"), Ai.t("Что ты умеешь?", "What can you do?")};
        for (int pair = 0; pair < hints.length; pair += 2) {
            LinearLayout chips = new LinearLayout(this);
            for (int i = pair; i < pair + 2; i++) {
                String words = hints[i];
                TextView chip = text(words, 14, false, Style.ink(this));
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(px(10), px(10), px(10), px(10));
                chip.setBackground(rounded(Style.accent(this) & 0x00FFFFFF | 0x2A000000, 20));
                chip.setOnClickListener(v -> aiSend(words));
                LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(0, -1, 1f);
                if (i > pair) space.leftMargin = px(8);
                chips.addView(chip, space);
            }
            column.addView(chips, gap(-1, -2, pair == 0 ? 16 : 8));
        }
        column.addView(aiInput(), gap(-1, -2, 8));
    }

    private View aiInput() {
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.EditText box = new android.widget.EditText(this);
        box.setText(Ai.typed);
        box.setHint(Ai.t("Напишите сообщение", "Write a message"));
        box.setMaxLines(4);
        box.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(Ai.MAX_TEXT)});
        box.setTextColor(Style.ink(this));
        box.setHintTextColor(Style.ink(this) & 0x00FFFFFF | 0x80000000);
        box.setBackground(rounded(ios() ? Style.iosCard(this) : Style.ink(this) & 0x00FFFFFF | 0x14000000, 26));
        box.setPadding(px(18), px(13), px(18), px(13));
        box.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                Ai.typed = s.toString();
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        line.addView(box, new LinearLayout.LayoutParams(0, -2, 1f));
        if (Voice.on(this)) {
            ImageView mic = new ImageView(this);
            mic.setImageDrawable(new Glyph("mic", Style.onAccent(this)));
            mic.setPadding(px(13), px(13), px(13), px(13));
            mic.setBackground(rounded(Style.accent(this) | 0xFF000000, 26));
            mic.setContentDescription(Ai.t("Голосовой ввод", "Voice input"));
            mic.setOnClickListener(v -> Voice.toggle(this, box, mic));
            LinearLayout.LayoutParams by = new LinearLayout.LayoutParams(px(52), px(52));
            by.leftMargin = px(8);
            line.addView(mic, by);
        }
        ImageView send = new ImageView(this);
        send.setImageDrawable(new Glyph("back", Style.onAccent(this)));
        send.setRotation(90); // the arrow back, turned to point up
        send.setPadding(px(13), px(13), px(13), px(13));
        send.setBackground(rounded(Style.accent(this) | 0xFF000000, 26));
        send.setContentDescription(Ai.t("Отправить", "Send"));
        send.setEnabled(!Ai.busy);
        send.setAlpha(Ai.busy ? 0.35f : 1f);
        send.setOnClickListener(v -> {
            Voice.stop();
            aiSend(Ai.typed);
        });
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(px(52), px(52));
        at.leftMargin = px(8);
        line.addView(send, at);
        return line;
    }

    private void aiThinking() {
        String thinking = Ai.waking ? Ai.t("Сервер просыпается…", "The server is waking up…")
                : Ai.t("Кицу думает…", "Kitsu is thinking…");
        String patience = Ai.t("\nСервер бесплатный, это может занять до минуты",
                "\nThe server is free, this can take up to a minute");
        TextView view = (TextView) bubble(false, thinking);
        view.postDelayed(() -> view.setText(thinking + patience),
                Math.max(0, Ai.since + 15_000 - android.os.SystemClock.elapsedRealtime()));
        android.animation.ObjectAnimator blink = android.animation.ObjectAnimator.ofFloat(view, "alpha", 1f, .45f);
        blink.setDuration(600);
        blink.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        blink.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        blink.start();
        group(row("back", Ai.t("Отмена", "Cancel"), null, null, Ai::cancel));
    }

    /** "was → becomes"; a dangerous change has a box of its own, unticked. */
    private void aiCard() {
        View[] list = new View[Ai.rows.size()];
        for (int i = 0; i < list.length; i++) {
            AiApply.Row one = Ai.rows.get(i);
            String words = Ai.change(one);
            android.widget.CheckBox agree = null;
            if (one.setting.danger) {
                words += "\n⚠ " + Ai.t(one.setting.warning, one.setting.warningEn);
                if (one.setting.id.equals("byedpi") && Boolean.TRUE.equals(one.after)
                        && !ByeDpi.up(this) && ByeDpi.otherVpn(this)) {
                    words += Ai.t("\nСейчас работает другой VPN: он отключится.",
                            "\nAnother VPN is on: it will be turned off.");
                }
                agree = new android.widget.CheckBox(this);
                agree.setChecked(Ai.confirmed.contains(one.setting.id));
                agree.setContentDescription(Ai.t("Понимаю и согласен", "I understand and agree"));
                agree.setOnCheckedChangeListener((box, on) -> {
                    if (on) Ai.confirmed.add(one.setting.id);
                    else Ai.confirmed.remove(one.setting.id);
                });
            }
            android.widget.CheckBox box = agree;
            list[i] = row(one.setting.danger ? "lock" : "tune", Ai.t(one.setting.title, one.setting.titleEn), words,
                    box, box == null ? null : box::toggle);
        }
        group(list);
        group(row("check", Ai.t("Применить", "Apply"), null, null, this::aiApply),
                row("back", Ai.t("Отмена", "Cancel"), null, null, () -> {
                    Ai.rows = new java.util.ArrayList<>();
                    Ai.say(false, Ai.t("Отменил, ничего не менял.", "Cancelled, nothing changed."));
                    show(false);
                }));
    }

    /** Nothing leaves the phone before the person has agreed to it, once for each server. */
    private void aiSend(String words) {
        String phrase = words.trim();
        if (Ai.busy || phrase.isEmpty()) return;
        if (!Ai.agreed(this)) {
            String server = Ai.address(this);
            String to = server.equals(AiServer.ADDRESS) ? "ModelScope (Alibaba)" : Uri.parse(server).getHost();
            new Sheet(this).setTitle("Kitsu AI")
                    .setMessage(Ai.t("Ваши сообщения и текущие настройки KitsuTube отправляются на сервер " + to
                                    + ". Не пишите личные данные.",
                            "Your messages and current KitsuTube settings are sent to the " + to
                                    + " server. Do not write personal data."))
                    .setPositiveButton(Ai.t("Понятно", "Got it"), (d, w) -> {
                        Ai.agree(this);
                        aiSend(phrase);
                    })
                    .setNegativeButton(Ai.t("Отмена", "Cancel"), null).show();
            return;
        }
        Ai.typed = "";
        Ai.ask(this, phrase);
    }

    private android.graphics.drawable.Drawable rounded(int colour, int radius) {
        android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(colour);
        shape.setCornerRadius(px(radius));
        return shape;
    }

    /** One message: the person's on the right, the assistant's on the left. */
    private View bubble(boolean mine, String words) {
        TextView view = text(words, 15, false, Style.ink(this));
        view.setPadding(px(16), px(11), px(16), px(11));
        view.setBackground(rounded(mine ? Style.accent(this) & 0x00FFFFFF | 0x55000000
                : ios() ? Style.iosCard(this) : Style.ink(this) & 0x00FFFFFF | 0x18000000, 20));
        view.setMaxWidth(Math.round(getResources().getDisplayMetrics().widthPixels * .8f));
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(-2, -2);
        place.gravity = mine ? Gravity.END : Gravity.START;
        place.topMargin = px(8);
        column.addView(view, place);
        return view;
    }

    private void aiApply() {
        aiRows = new java.util.ArrayList<>(Ai.rows);
        aiConfirmed = new java.util.HashSet<>(Ai.confirmed);
        // what needs the confirmed account is not changed around it
        if (!Auth.allows(this) && aiRows.removeIf(one -> one.setting.id.equals("badges")
                || one.setting.id.equals("route") && "server".equals(one.after))) {
            Toast.makeText(this, Ai.t("Значки и путь через сервер требуют подтверждения Telegram",
                    "Badges and the server route need the Telegram confirmation"), Toast.LENGTH_LONG).show();
        }
        if (!ByeDpi.supported(this)) aiRows.removeIf(one -> one.setting.id.equals("byedpi"));
        if (aiConfirmed.contains("byedpi")
                && aiRows.stream().anyMatch(o -> o.setting.id.equals("byedpi") && Boolean.TRUE.equals(o.after))) {
            Intent allow = android.net.VpnService.prepare(this);
            if (allow != null) {
                startActivityForResult(allow, ALLOW_AI_VPN);
                return;
            }
        }
        aiWrite();
    }

    private void aiWrite() {
        if (aiRows == null) return;
        java.util.List<AiApply.Row> wanted = aiRows;
        aiRows = null;
        String record = AiApply.apply(wanted, aiConfirmed, Ai.store(this), getPackageName());
        Ai.rows = new java.util.ArrayList<>();
        if (record == null) {
            Ai.say(false, Ai.t("Ничего не изменено: галочка у опасной настройки не стоит.",
                    "Nothing changed: the box of the risky setting is not ticked."));
            show(false);
            return;
        }
        java.util.List<Object> history = Ai.history(this);
        history.add(record);
        Ai.remember(this, history);
        java.util.List<String> ids = new java.util.ArrayList<>();
        for (Object id : (java.util.List<?>) ((java.util.Map<?, ?>) AiJson.parse(record)).get("ids")) {
            ids.add((String) id);
        }
        StringBuilder done = new StringBuilder(Ai.t("Применено:", "Applied:"));
        for (AiApply.Row one : wanted) {
            if (!ids.contains(one.setting.id)) continue;
            done.append("\n• ").append(Ai.t(one.setting.title, one.setting.titleEn)).append(": ").append(Ai.change(one));
        }
        Ai.say(false, done.toString());
        boolean restart = Ai.effects(this, ids);
        show(false);
        if (restart) aiRestart();
    }

    private void aiUndo() {
        java.util.List<Object> history = Ai.history(this);
        if (history.isEmpty()) return;
        try {
            Ai.core(this);
        } catch (java.io.IOException broken) {
            return;
        }
        java.util.List<String> ids = AiApply.undo((String) history.remove(history.size() - 1), Ai.store(this));
        Ai.remember(this, history);
        Ai.rows = new java.util.ArrayList<>();
        Ai.say(false, Ai.t("Вернул, как было.", "Put back as it was."));
        boolean restart = Ai.effects(this, ids);
        show(false);
        if (restart) aiRestart();
    }

    private void aiRestart() {
        new Sheet(this).setTitle(Ai.t("Перезапустить YouTube?", "Restart YouTube?"))
                .setMessage(Ai.t("Изменение заработает после перезапуска.", "The change needs a restart."))
                .setPositiveButton(Ai.t("Перезапустить", "Restart"), (d, w) -> restart())
                .setNegativeButton(Ai.t("Позже", "Later"), null).show();
    }

    // ---------------------------------------------------------------- pieces

    /** A style shown as itself: its page, a plate of its own and its mark. */
    private View preview(int style) {
        boolean on = Style.get(this) == style && Looks.current(this) == null;
        FrameLayout stage = new FrameLayout(this);
        stage.setBackground(new Style.Page(this, style));
        stage.setPadding(px(8), px(8), px(8), px(8));
        stage.setClipToOutline(true);
        stage.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), px(24));
            }
        });
        LinearLayout plate = new LinearLayout(this);
        plate.setGravity(Gravity.CENTER_VERTICAL);
        plate.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        plate.setPadding(px(20), px(18), px(20), px(18));
        plate.setBackground(on ? Style.chosen(this, style) : Style.plate(this, style, 26, 26));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(text(Style.NAMES[style], 17, true, Style.ink(this)));
        TextView small = text(Style.ABOUT[style], 13, false, Style.ink(this));
        small.setAlpha(0.72f);
        words.addView(small);
        plate.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        if (on) {
            ImageView tick = new ImageView(this);
            tick.setImageDrawable(new Glyph("check", Style.accent(this)));
            plate.addView(tick, new LinearLayout.LayoutParams(px(28), px(28)));
        }
        stage.addView(plate, new FrameLayout.LayoutParams(-1, -2));
        plate.setOnClickListener(v -> {
            Style.put(this, "style", style);
            Looks.drop(this);
            show(false);
        });
        return stage;
    }

    /** Liquid Glass lays its settings out the way a phone's own settings are: see the rows below. */
    private boolean ios() {
        return Style.get(this) == Style.GLASS;
    }

    private View profile() {
        LinearLayout card = (LinearLayout) go("group", "Telegram", telegram(), ACCOUNT);
        card.setMinimumHeight(px(84));
        ImageView face = (ImageView) card.getChildAt(0);
        GradientDrawable round = new GradientDrawable();
        round.setShape(GradientDrawable.OVAL);
        round.setColor(0xFF8E8E93);
        face.setBackground(round);
        face.setPadding(px(13), px(13), px(13), px(13));
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(px(58), px(58));
        at.rightMargin = px(14);
        face.setLayoutParams(at);
        return card;
    }

    /** Each icon's square has a colour of its own. */
    private static int tint(String icon) {
        switch (icon) {
            case "download": case "link": case "group": return 0xFF007AFF;
            case "check": case "lock": return 0xFF34C759;
            case "star": case "colors": return 0xFFFF9500;
            case "play": return 0xFFFF3B30;
            case "palette": return 0xFFFF2D55;
            case "contrast": case "motion": return 0xFF5856D6;
            case "style": return 0xFFAF52DE;
            case "folder": return 0xFF30B0C7;
            default: return 0xFF8E8E93;
        }
    }

    private void hero(String name, String note) {
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        LinearLayout hero = new LinearLayout(this);
        hero.setGravity(Gravity.TOP);
        hero.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams corner = new LinearLayout.LayoutParams(px(52), px(52));
        corner.leftMargin = px(12);
        if (ios()) {
            TextView title = text(name, 34, true, Style.ink(this));
            words.addView(title);
            TextView small = text(note, 13, false, Style.ink(this));
            small.setAlpha(0.5f);
            words.addView(small);
            TextView hello = text(greeting, 15, false, Style.accent(this) | 0xFF000000);
            hello.setPadding(0, px(6), 0, 0);
            words.addView(hello);
            hero.addView(kitsuAi(Style.accent(this) & 0x00FFFFFF | 0x2A000000, Style.accent(this) | 0xFF000000),
                    corner);
            hero.setPadding(px(8), px(8), px(4), px(8));
            column.addView(hero);
            return;
        }
        hero.setPadding(px(24), px(22), px(16), px(26));
        boolean night = Style.night(this);
        int base = Style.mix(Style.accent(this), 0xFF000000, night ? 0.55f : 0.08f);
        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {base, Style.mix(base, 0xFF000000, 0.3f)});
        fill.setCornerRadius(px(Style.get(this) == Style.TERMINAL ? 3 : Style.get(this) == Style.ACRYLIC ? 8 : 32));
        hero.setBackground(fill);
        words.setPadding(0, px(6), 0, 0);
        words.addView(text(name, 34, true, 0xFFFFFFFF));
        words.addView(text(note, 14, false, 0xD9FFFFFF));
        TextView hello = text(greeting, 16, false, 0xFFFFFFFF);
        hello.setPadding(0, px(12), 0, 0);
        words.addView(hello);
        hero.addView(kitsuAi(0x33FFFFFF, 0xFFFFFFFF), corner);
        column.addView(hero);
    }

    private void back(String name) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView arrow = new ImageView(this);
        arrow.setImageDrawable(new Glyph("back", Style.ink(this)));
        arrow.setPadding(px(11), px(11), px(11), px(11));
        arrow.setContentDescription("Назад");
        arrow.setOnClickListener(v -> onBackPressed());
        if (ios()) {
            // the way back above, the page's name large under it
            TextView way = text("‹ Назад", 17, false, Style.accent(this));
            way.setPadding(px(8), px(8), px(16), px(8));
            way.setOnClickListener(v -> onBackPressed());
            column.addView(way, new LinearLayout.LayoutParams(-2, -2));
            TextView title = text(name, 32, true, Style.ink(this));
            title.setPadding(px(8), 0, 0, px(4));
            column.addView(title);
            return;
        }
        bar.addView(arrow, new LinearLayout.LayoutParams(px(46), px(46)));
        TextView title = text(name, 24, true, Style.ink(this));
        title.setPadding(px(8), 0, 0, 0);
        bar.addView(title);
        column.addView(bar);
    }

    private void section(String name) {
        TextView view = ios() ? text(name, 13, false, Style.ink(this)) : text(name, 14, true, Style.accent(this));
        if (ios()) view.setAlpha(0.55f);
        view.setPadding(px(20), px(20), px(16), px(8));
        column.addView(view);
    }

    private void note(String words) {
        TextView view = text(words, 12, false, Style.ink(this));
        view.setAlpha(0.65f);
        view.setPadding(px(20), px(8), px(16), 0);
        column.addView(view);
    }

    private void tiles(View left, View right) {
        if (ios()) {
            group(left, right);
            return;
        }
        LinearLayout pair = new LinearLayout(this);
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, px(132), 1f);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, px(132), 1f);
        a.rightMargin = px(2);
        b.leftMargin = px(2);
        pair.addView(left, a);
        pair.addView(right, b);
        column.addView(pair);
    }

    private View tile(String icon, String name, String note, Runnable tap) {
        if (ios()) return row(icon, name, note, null, tap);
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(px(18), px(14), px(16), px(14));
        dress(tile, 28, 28);
        FrameLayout top = new FrameLayout(this);
        ImageView glyph = new ImageView(this);
        glyph.setImageDrawable(new Glyph(icon, Style.accent(this)));
        top.addView(glyph, new FrameLayout.LayoutParams(px(30), px(30), Gravity.END));
        tile.addView(top);
        tile.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        tile.addView(text(name, 17, true, Style.ink(this)));
        TextView small = text(note, 12, false, Style.ink(this));
        small.setAlpha(0.7f);
        small.setSingleLine(true);
        tile.addView(small);
        tile.setOnClickListener(v -> tap.run());
        return tile;
    }

    private interface Flip {
        void to(boolean on);
    }

    private View toggle(String icon, String name, String note, boolean on, Flip flip) {
        Toggle control = new Toggle(this, on);
        boolean[] state = {on};
        View row = row(icon, name, note, control, () -> {
            state[0] = !state[0];
            control.set(state[0]);
            flip.to(state[0]);
        });
        control.setOnClickListener(v -> row.performClick());
        // the knob answers the finger, on the switch and anywhere on its row
        View.OnTouchListener finger = (v, event) -> {
            control.hold(event);
            return false;
        };
        control.setOnTouchListener(finger);
        row.setOnTouchListener(finger);
        return row;
    }

    /** A switch over one of the mod's own yes-or-no settings. */
    private View flag(String icon, String name, String note, String key) {
        // the looks are on unless switched off; everything added to them waits to be asked
        boolean fallback = key.equals("pill") || key.equals("motion") || key.equals("cleanlinks")
                || key.equals("badges");
        return toggle(icon, name, note, Style.prefs(this).getBoolean(key, fallback), on -> {
            Style.prefs(this).edit().putBoolean(key, on).apply();
            if (key.equals("amoled")) column.postDelayed(() -> show(false), 240);
        });
    }

    private View go(String icon, String name, String note, int page) {
        return row(icon, name, note, null, () -> open(page));
    }

    private View web(String icon, String name, String note, String url) {
        return row(icon, name, note, null, () -> visit(url));
    }

    private View option(String icon, String name, String note, boolean on, Runnable tap) {
        ImageView tick = new ImageView(this);
        if (on) tick.setImageDrawable(new Glyph("check", Style.accent(this)));
        tick.setMinimumWidth(px(26));
        tick.setMinimumHeight(px(26));
        View row = row(on ? "check" : icon, name, note, tick, tap);
        if (ios()) ((LinearLayout) row).removeViewAt(0);
        row.setSelected(on);
        return row;
    }

    private View preset(String name, String note, int accent, int light, int dark) {
        return row("palette", name, note, null, () -> {
            Style.prefs(this).edit().putInt("accent", accent).putInt("page_light", light)
                    .putInt("page_dark", dark).apply();
            show(false);
        });
    }

    private View row(String icon, String name, String note, View end, Runnable tap) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(16), px(14), px(18), px(14));
        row.setMinimumHeight(px(64));
        boolean ios = ios();
        if (ios) {
            row.setPadding(px(14), px(8), px(14), px(8));
            row.setMinimumHeight(px(52));
        }

        ImageView badge = new ImageView(this);
        GradientDrawable round = new GradientDrawable();
        if (Style.get(this) == Style.TERMINAL) round.setCornerRadius(px(3));
        else round.setShape(GradientDrawable.OVAL);
        round.setColor(Style.container(this));
        badge.setBackground(round);
        badge.setImageDrawable(new Glyph(icon, Style.night(this) ? 0xFFFFFFFF : Style.accent(this)));
        badge.setPadding(px(9), px(9), px(9), px(9));
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(px(40), px(40));
        at.rightMargin = px(16);
        if (ios) {
            GradientDrawable square = new GradientDrawable();
            square.setCornerRadius(px(7));
            square.setColor(tint(icon));
            badge.setBackground(square);
            badge.setImageDrawable(new Glyph(icon, 0xFFFFFFFF));
            badge.setPadding(px(5), px(5), px(5), px(5));
            at = new LinearLayout.LayoutParams(px(30), px(30));
            at.rightMargin = px(14);
        }
        row.addView(badge, at);

        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(text(name, 16, false, Style.ink(this)));
        // a few words are a value and stand at the right; more are an explanation under the name
        boolean value = ios && end == null && tap != null && note != null && note.length() <= 14;
        if (note != null && !value) {
            TextView small = text(note, 13, false, Style.ink(this));
            small.setAlpha(0.7f);
            words.addView(small);
        }
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        if (value) {
            TextView now = text(note, 15, false, Style.ink(this));
            now.setAlpha(0.5f);
            row.addView(now);
        }
        if (ios && end == null && tap != null) {
            TextView arrow = text("›", 22, false, Style.ink(this));
            arrow.setAlpha(0.3f);
            arrow.setPadding(px(8), 0, 0, px(2));
            row.addView(arrow);
        }
        if (end != null) {
            LinearLayout.LayoutParams edge = new LinearLayout.LayoutParams(-2, -2);
            edge.leftMargin = px(12);
            row.addView(end, edge);
        }
        if (tap != null) row.setOnClickListener(v -> tap.run());
        return row;
    }

    private LinearLayout dots() {
        return new LinearLayout(this);
    }

    private View dot(int colour, boolean on, String name, Runnable tap) {
        ImageView dot = new ImageView(this);
        GradientDrawable fill = new GradientDrawable();
        fill.setShape(GradientDrawable.OVAL);
        fill.setColor(colour);
        fill.setStroke(px(1), 0x55808080);
        dot.setBackground(fill);
        if (on) {
            boolean pale = Color.luminance(colour) > 0.5f;
            dot.setImageDrawable(new Glyph("check", pale ? 0xFF000000 : 0xFFFFFFFF));
            dot.setPadding(px(9), px(9), px(9), px(9));
        }
        dot.setContentDescription(name);
        dot.setOnClickListener(v -> tap.run());
        FrameLayout cell = new FrameLayout(this);
        cell.addView(dot, new FrameLayout.LayoutParams(px(40), px(40), Gravity.CENTER));
        return cell;
    }

    /** Rows of one card: round outside, small corners where they meet. */
    private void group(View... rows) {
        if (ios()) {
            for (int i = 0; i < rows.length; i++) {
                dress(rows[i], i == 0 ? 24 : 6, i == rows.length - 1 ? 24 : 6);
                column.addView(rows[i], gap(-1, -2, i == 0 ? 10 : 0));
                if (i == rows.length - 1) break;
                // a hairline between the rows of a card, starting where their names do
                FrameLayout between = new FrameLayout(this);
                between.setBackgroundColor(Style.iosCard(this));
                View line = new View(this);
                line.setBackgroundColor(Style.night(this) ? 0x66545458 : 0x223C3C43);
                FrameLayout.LayoutParams from = new FrameLayout.LayoutParams(-1, Math.max(1, px(0.5f)));
                boolean badge = rows[i] instanceof LinearLayout
                        && ((LinearLayout) rows[i]).getChildAt(0) instanceof ImageView;
                from.leftMargin = px(badge ? 58 : 14);
                between.addView(line, from);
                column.addView(between, gap(-1, -2, 0));
            }
            return;
        }
        for (int i = 0; i < rows.length; i++) {
            dress(rows[i], i == 0 ? 24 : 6, i == rows.length - 1 ? 24 : 6);
            boolean apart = Style.get(this) == Style.NEUMO;
            column.addView(rows[i], gap(-1, -2, apart && i == 0 ? 4 : 2));
        }
    }

    private LinearLayout.LayoutParams gap(int width, int height, int top) {
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(width, height);
        at.topMargin = px(top);
        return at;
    }

    private void dress(View view, int top, int bottom) {
        int style = Style.get(this);
        if (style == Style.GLASS) {
            // one white card: round outside, straight where its rows meet
            float upper = top >= 24 ? px(12) : 0, lower = bottom >= 24 ? px(12) : 0;
            GradientDrawable card = new GradientDrawable();
            card.setColor(Style.iosCard(this));
            card.setCornerRadii(new float[] {upper, upper, upper, upper, lower, lower, lower, lower});
            view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22808080), card, null));
            return;
        }
        if (style == Style.NEUMO) {
            // the soft shadow needs the software canvas and room around the plate
            view.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            view.setPadding(view.getPaddingLeft() + px(6), view.getPaddingTop() + px(4),
                    view.getPaddingRight() + px(6), view.getPaddingBottom() + px(4));
            view.setBackground(Style.plate(this, style, top, bottom));
            return;
        }
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22808080),
                Style.plate(this, style, top, bottom), null));
    }

    private TextView text(String value, int size, boolean bold, int colour) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(colour);
        view.setTypeface(Style.font(this, bold));
        return view;
    }

    private void visit(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception nothing) {
            Toast.makeText(this, url, Toast.LENGTH_LONG).show();
        }
    }

    private int px(float dp) {
        return Math.round(Style.dp(this, dp));
    }
}
