/*
 * KitsuTube (GPL-3.0). The interface styles, their colours, font and plates.
 */
package cat.kitsune.tube;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

final class Style {

    static final int MATERIAL = 0, GLASS = 1, NEUMO = 2, ACRYLIC = 3, TERMINAL = 4, DOTS = 5;
    static final String[] NAMES = {"Material 3", "Liquid Glass", "Neumorphism", "Acrylic", "Terminal", "Dots"};
    static final String[] ABOUT = {
            "Крупные скругления, цвета из обоев, пилюля под вкладкой",
            "Стекло преломляет и размывает то, что под ним (Android 13+)",
            "Мягкие объёмные поверхности с двумя тенями",
            "Матовый пластик с зерном и тонкой кромкой",
            "Консоль: моноширинный шрифт, рамки и зелёный",
            "Точечная сетка, монохром и красная точка"};

    static final String[] ACCENT_NAMES = {"Из обоев", "Красный", "Оранжевый", "Зелёный", "Синий",
            "Фиолетовый", "Розовый", "Свой"};
    static final int CUSTOM = 7;
    private static final int[] ACCENTS = {0, 0xFFD93025, 0xFFE8710A, 0xFF1E8E3E, 0xFF1A73E8, 0xFF8E44AD, 0xFFFF2D95};

    static final String[] FONT_NAMES = {"Системный", "С засечками", "Моноширинный", "Узкий"};
    static final String[] THEME_NAMES = {"Как в системе", "Светлая", "Тёмная"};

    /** Backgrounds offered for each tone; the first one is the style's own. */
    static final int[] LIGHT_PAGES = {0, 0xFFFFFFFF, 0xFFFBF4E8, 0xFFEEF6F0, 0xFFEEF2FB, 0xFFFBEFF5};
    static final int[] DARK_PAGES = {0, 0xFF101114, 0xFF17120D, 0xFF0C1712, 0xFF0D1424, 0xFF1C0F1B};

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("kitsutube", Context.MODE_PRIVATE);
    }

    static int pick(Context c, String key, String[] names, int fallback) {
        int value = prefs(c).getInt(key, fallback);
        return value >= 0 && value < names.length ? value : fallback;
    }

    private static int pick(Context c, String key, int count) {
        int value = prefs(c).getInt(key, 0);
        return value >= 0 && value < count ? value : 0;
    }

    static int get(Context c) { return pick(c, "style", NAMES.length); }
    static int accentChoice(Context c) { return pick(c, "accent", ACCENT_NAMES.length); }
    static int fontChoice(Context c) { return pick(c, "font", FONT_NAMES.length); }
    static int themeChoice(Context c) { return pick(c, "theme", THEME_NAMES.length); }
    static boolean amoled(Context c) { return prefs(c).getBoolean("amoled", false); }

    static void put(Context c, String key, int value) {
        prefs(c).edit().putInt(key, value).apply();
    }

    static boolean night(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    /** A context whose colours are the light or the dark ones, whatever the phone says. */
    static Context toned(Context c, boolean dark) {
        Configuration tone = new Configuration(c.getResources().getConfiguration());
        tone.uiMode = tone.uiMode & ~Configuration.UI_MODE_NIGHT_MASK
                | (dark ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        return c.createConfigurationContext(tone);
    }

    /** The context our own screens are drawn in: the theme chosen for them. */
    static Context themed(Context c) {
        int theme = themeChoice(c);
        return theme == 0 ? c : toned(c, theme == 2);
    }

    /** The page colour under the cards and behind the bar. */
    static int page(Context c, int style) {
        boolean night = night(c);
        if (night && amoled(c)) return 0xFF000000;
        int[] pages = night ? DARK_PAGES : LIGHT_PAGES;
        int chosen = pages[pick(c, night ? "page_dark" : "page_light", pages.length)];
        if (chosen != 0) return chosen;
        int own = Looks.colour(c, style, CustomStyle.PAGE);
        if (own != 0) return own;
        if (style == NEUMO) return night ? 0xFF23262B : 0xFFE6EAF0;
        if (style == TERMINAL) return night ? 0xFF050805 : 0xFFF3F7F1;
        if (style == DOTS) return night ? 0xFF0A0A0A : 0xFFF5F5F3;
        return c.getColor(night ? android.R.color.system_neutral1_900 : android.R.color.system_neutral1_50);
    }

    /** The grey page of Liquid Glass's settings, unless a background was chosen. */
    static int iosPage(Context c) {
        boolean night = night(c);
        int[] pages = night ? DARK_PAGES : LIGHT_PAGES;
        if (night && amoled(c)) return 0xFF000000;
        int chosen = pages[pick(c, night ? "page_dark" : "page_light", pages.length)];
        if (chosen != 0) return chosen;
        int own = Looks.colour(c, get(c), CustomStyle.PAGE);
        return own != 0 ? own : night ? 0xFF000000 : 0xFFF2F2F7;
    }

    static int iosCard(Context c) {
        int own = Looks.colour(c, get(c), CustomStyle.CARD);
        return own != 0 ? own : night(c) ? 0xFF1C1C1E : 0xFFFFFFFF;
    }

    static int ink(Context c) {
        int own = Looks.colour(c, get(c), CustomStyle.TEXT);
        if (own != 0) return own;
        if (get(c) == TERMINAL) return night(c) ? 0xFFD6F5D6 : 0xFF10240F;
        return c.getColor(night(c) ? android.R.color.system_neutral1_50 : android.R.color.system_neutral1_900);
    }

    /** The colour a choice stands for, before it is toned for light or dark. */
    static int seed(Context c, int choice) {
        if (choice == CUSTOM) return prefs(c).getInt("accent_custom", 0xFF00A3A3);
        return choice == 0 ? c.getColor(android.R.color.system_accent1_500) : ACCENTS[choice];
    }

    static int accent(Context c) {
        return accent(c, get(c));
    }

    /** The accent as a given style has it, for showing a style that is not the chosen one. */
    static int accent(Context c, int style) {
        int choice = accentChoice(c);
        if (choice == 0) {
            int own = Looks.colour(c, style, CustomStyle.ACCENT);
            if (own != 0) return own;
            if (style == TERMINAL) return night(c) ? 0xFF3DF27A : 0xFF137A33;
            if (style == DOTS) return 0xFFD71921;
            return c.getColor(night(c) ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600);
        }
        return night(c) ? mix(seed(c, choice), 0xFFFFFFFF, 0.45f) : seed(c, choice);
    }

    /** Text and icons on the accent. */
    static int onAccent(Context c) {
        return night(c) ? 0xFF10151C : 0xFFFFFFFF;
    }

    /** The tonal fill behind a selected thing. */
    static int container(Context c) {
        if (accentChoice(c) == 0 && get(c) < TERMINAL && Looks.colour(c, get(c), CustomStyle.ACCENT) == 0) {
            return c.getColor(night(c) ? android.R.color.system_accent2_700 : android.R.color.system_accent2_100);
        }
        return mix(accent(c), night(c) ? 0xFF121212 : 0xFFFFFFFF, night(c) ? 0.70f : 0.82f);
    }

    static int mix(int from, int to, float amount) {
        int out = 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int a = (from >> shift) & 255, b = (to >> shift) & 255;
            out |= Math.round(a + (b - a) * amount) << shift;
        }
        return out;
    }

    static Typeface font(Context c, boolean bold) {
        Typeface own = Letters.face(c);
        if (own != null) return Typeface.create(own, bold ? Typeface.BOLD : Typeface.NORMAL);
        int choice = fontChoice(c);
        if (choice == 0 && get(c) == TERMINAL) choice = 2;
        Typeface family = choice == 1 ? Typeface.SERIF : choice == 2 ? Typeface.MONOSPACE
                : Typeface.create(choice == 3 ? "sans-serif-condensed" : "sans-serif", Typeface.NORMAL);
        return Typeface.create(family, bold ? Typeface.BOLD : Typeface.NORMAL);
    }

    static float dp(Context c, float value) {
        return value * c.getResources().getDisplayMetrics().density;
    }

    /** A card of the given look. `top` and `bottom` are its corner radii in dp. */
    static Drawable plate(Context c, int style, float top, float bottom) {
        return new Plate(c, style, top, bottom, false);
    }

    /** The plate of a thing that is chosen. */
    static Drawable chosen(Context c, int style) {
        return new Plate(c, style, 26, 26, true);
    }

    private static Bitmap grain;

    private static Bitmap grain() {
        if (grain != null) return grain;
        int[] pixels = new int[64 * 64];
        java.util.Random random = new java.util.Random(7);
        for (int i = 0; i < pixels.length; i++) {
            int tone = random.nextInt(256);
            pixels[i] = 0x0E000000 | tone << 16 | tone << 8 | tone;
        }
        grain = Bitmap.createBitmap(pixels, 64, 64, Bitmap.Config.ARGB_8888);
        return grain;
    }

    static final class Plate extends Drawable {
        private final Context context;
        private final int style;
        private final float top, bottom;
        private final boolean on;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final android.graphics.Path shape = new android.graphics.Path();

        Plate(Context context, int style, float top, float bottom, boolean on) {
            this.context = context;
            this.style = style;
            this.top = top;
            this.bottom = bottom;
            this.on = on;
        }

        @Override
        public void draw(Canvas canvas) {
            float unit = dp(context, 1);
            boolean night = night(context);
            box.set(getBounds());
            paint.reset();
            paint.setAntiAlias(true);
            if (style == NEUMO) {
                box.inset(7 * unit, 5 * unit);
                neumorph(canvas, paint, box, Math.min(22 * unit, box.height() / 2), page(context, NEUMO),
                        night, on, unit);
                return;
            }
            float a = top * unit, b = bottom * unit;
            if (style == TERMINAL) a = b = 3 * unit;
            if (style == ACRYLIC) {
                a = Math.min(a, 8 * unit);
                b = Math.min(b, 8 * unit);
            }
            CustomStyle own = Looks.current(context);
            if (own != null && own.base == style && own.corners >= 0) a = b = own.corners * unit;
            box.inset(unit / 2, unit / 2);
            shape.reset();
            shape.addRoundRect(box, new float[] {a, a, a, a, b, b, b, b}, android.graphics.Path.Direction.CW);

            int fill;
            if (style == GLASS) fill = night ? 0x2EFFFFFF : 0xC0FFFFFF;
            else if (style == ACRYLIC) fill = night ? 0x24FFFFFF : 0x99FFFFFF;
            else if (style == TERMINAL) fill = night ? 0xFF0B100B : 0xFFFFFFFF;
            else if (style == DOTS) fill = night ? 0xFF151515 : 0xFFFFFFFF;
            else fill = night && amoled(context) ? 0xFF0E0E0E
                    : context.getColor(night ? android.R.color.system_neutral1_800 : android.R.color.system_neutral1_10);
            int card = Looks.colour(context, style, CustomStyle.CARD);
            if (card != 0) fill = card;
            if (on && style == MATERIAL) fill = container(context);
            paint.setColor(fill);
            canvas.drawPath(shape, paint);

            if (style == ACRYLIC) {
                paint.setShader(new BitmapShader(grain(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
                canvas.drawPath(shape, paint);
                paint.setShader(null);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(on ? 2 * unit : unit);
            if (on) {
                paint.setColor(accent(context, style));
                canvas.drawPath(shape, paint);
            } else if (style == GLASS) {
                paint.setShader(new LinearGradient(box.left, box.top, box.right, box.bottom,
                        night ? 0x80FFFFFF : 0xFFFFFFFF, night ? 0x20FFFFFF : 0x40FFFFFF, Shader.TileMode.CLAMP));
                canvas.drawPath(shape, paint);
            } else if (style == ACRYLIC) {
                paint.setColor(night ? 0x33FFFFFF : 0x22000000);
                canvas.drawPath(shape, paint);
            } else if (style == TERMINAL) {
                paint.setColor(mix(accent(context, style), page(context, TERMINAL), 0.55f));
                canvas.drawPath(shape, paint);
            } else if (style == DOTS) {
                paint.setColor(night ? 0x66FFFFFF : 0x66000000);
                paint.setPathEffect(new DashPathEffect(new float[] {unit, 4 * unit}, 0));
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(1.6f * unit);
                canvas.drawPath(shape, paint);
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** The page behind everything: flat, except where a style has a texture. */
    static final class Page extends Drawable {
        private final Context context;
        private final int style;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Page(Context context, int style) {
            this.context = context;
            this.style = style;
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float unit = dp(context, 1);
            paint.setShader(null);
            paint.setColor(page(context, style));
            canvas.drawRect(b, paint);
            if (style == DOTS) {
                paint.setColor(night(context) ? 0x2BFFFFFF : 0x24000000);
                for (float y = b.top + 6 * unit; y < b.bottom; y += 12 * unit) {
                    for (float x = b.left + 6 * unit; x < b.right; x += 12 * unit) {
                        canvas.drawCircle(x, y, unit, paint);
                    }
                }
            } else if (style == ACRYLIC) {
                paint.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                        accent(context, style) & 0x00FFFFFF | 0x2A000000, 0, Shader.TileMode.CLAMP));
                canvas.drawRect(b, paint);
            } else if (style == TERMINAL) {
                paint.setColor(accent(context, style) & 0x00FFFFFF | 0x10000000);
                for (float y = b.top; y < b.bottom; y += 4 * unit) canvas.drawRect(b.left, y, b.right, y + unit, paint);
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    /** Raised from the page by a light above left and a shade below right; pressed in when `inset`. */
    static void neumorph(Canvas canvas, Paint paint, RectF box, float radius, int base,
                         boolean night, boolean inset, float unit) {
        int light = night ? 0x2EFFFFFF : 0xFFFFFFFF;
        int shade = night ? 0xB0000000 : 0x668A97AD;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(base);
        if (!inset) {
            paint.setShadowLayer(7 * unit, -3 * unit, -3 * unit, light);
            canvas.drawRoundRect(box, radius, radius, paint);
            paint.setShadowLayer(7 * unit, 3 * unit, 3 * unit, shade);
            canvas.drawRoundRect(box, radius, radius, paint);
            paint.clearShadowLayer();
            canvas.drawRoundRect(box, radius, radius, paint);
            return;
        }
        canvas.drawRoundRect(box, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4 * unit);
        paint.setShader(new LinearGradient(box.left, box.top, box.right, box.bottom,
                new int[] {shade, base, light}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        RectF rim = new RectF(box);
        rim.inset(2 * unit, 2 * unit);
        canvas.drawRoundRect(rim, radius, radius, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
    }
}
