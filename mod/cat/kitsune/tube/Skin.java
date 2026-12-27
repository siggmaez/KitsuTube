/*
 * KitsuTube (GPL-3.0). The chosen look put on YouTube itself: its colours, its
 * corner radii and its fonts are replaced while it runs.
 */
package cat.kitsune.tube;

import android.app.UiModeManager;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.Resources;
import android.content.res.loader.AssetsProvider;
import android.content.res.loader.ResourcesLoader;
import android.content.res.loader.ResourcesProvider;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Typeface;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.util.TypedValue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

public final class Skin {

    private static ResourcesLoader loader;
    private static String family;
    /** The person's own font file, which outranks the family. */
    private static File ownFile;
    private static Typeface own;
    /** What the running app was dressed with; see signature(). */
    static int applied;

    /** Everything a look depends on: when it differs from `applied`, a restart is due. */
    static int signature(Context c) {
        return java.util.Objects.hash(Style.get(c), Style.accentChoice(c), Style.seed(c, Style.accentChoice(c)),
                Style.fontChoice(c), Style.amoled(c), Style.prefs(c).getInt("page_light", 0),
                Style.prefs(c).getInt("page_dark", 0), String.valueOf(Letters.chosen(c)), Letters.emojiKey(c),
                Looks.signature(c));
    }

    /** The light or dark theme chosen for YouTube; the system keeps it and redraws the app. */
    static void theme(Context c) {
        int choice = Style.themeChoice(c);
        c.getSystemService(UiModeManager.class).setApplicationNightMode(choice == 1
                ? UiModeManager.MODE_NIGHT_NO : choice == 2 ? UiModeManager.MODE_NIGHT_YES
                : UiModeManager.MODE_NIGHT_AUTO);
    }

    /** Once at start-up, before YouTube reads its first resource. */
    static void load(Context c) {
        try {
            applied = signature(c);
            family = familyOf(c);
            own = Letters.face(c);
            ownFile = own == null ? null : Letters.chosen(c);
            Letters.start(c, own != null ? own : family != null ? Typeface.create(family, Typeface.NORMAL) : null);
            theme(c);
            literals(c);
            File file = new File(c.getFilesDir(), "kitsutube-skin.arsc");
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(table(c));
            }
            ResourcesProvider provider = ResourcesProvider.loadFromTable(
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), new Fonts(
                    ownFile != null ? ownFile.getPath() : family == null ? null : fontFile(family)));
            ResourcesLoader made = new ResourcesLoader();
            made.addProvider(provider);
            loader = made;
            attach(c.getResources());
        } catch (Exception failure) {
            Log.e("KitsuTube", "the look was not applied", failure);
        }
    }

    static void attach(Resources resources) {
        if (loader == null) return;
        try {
            resources.addLoaders(loader);
        } catch (RuntimeException refused) {
            Log.e("KitsuTube", "resources refused the look", refused);
        }
    }

    // ----------------------------------------------------------------- fonts

    private static String familyOf(Context c) {
        int choice = Style.fontChoice(c);
        if (choice == 0 && (Style.get(c) == Style.TERMINAL || Style.get(c) == Style.DOTS)) choice = 2;
        return choice == 1 ? "serif" : choice == 2 ? "monospace" : choice == 3 ? "sans-serif-condensed" : null;
    }

    private static String fontFile(String family) {
        String name = "serif".equals(family) ? "NotoSerif-Regular.ttf"
                : "monospace".equals(family) ? "DroidSansMono.ttf" : "RobotoCondensed-Regular.ttf";
        File file = new File("/system/fonts", name);
        return file.canRead() ? file.getPath() : null;
    }

    /** Stands in for the font files the overlay names. */
    private static final class Fonts implements AssetsProvider {
        private final String path;

        Fonts(String path) {
            this.path = path;
        }

        @Override
        public AssetFileDescriptor loadAssetFd(String asked, int accessMode) {
            if (path == null || !asked.startsWith("res/kitsutube_font")) return null;
            try {
                ParcelFileDescriptor file = ParcelFileDescriptor.open(new File(path),
                        ParcelFileDescriptor.MODE_READ_ONLY);
                return new AssetFileDescriptor(file, 0, AssetFileDescriptor.UNKNOWN_LENGTH);
            } catch (IOException missing) {
                return null;
            }
        }
    }

    // Called by YouTube in place of Typeface.create; see tooling/Hook.java.

    public static Typeface create(String name, int style) {
        if (name == null || name.startsWith("sans-serif") || name.startsWith("roboto")
                || name.startsWith("google-sans")) {
            if (own != null) return Typeface.create(own, style);
            if (family != null) return Typeface.create(family, style);
        }
        return Typeface.create(name, style);
    }

    public static Typeface create(Typeface base, int style) {
        return Typeface.create(swap(base), style);
    }

    public static Typeface create(Typeface base, int weight, boolean italic) {
        return Typeface.create(swap(base), weight, italic);
    }

    private static Typeface swap(Typeface base) {
        if (base == Typeface.MONOSPACE || base == Typeface.SERIF) return base;
        if (own != null) return own;
        if (family == null) return base;
        return Typeface.create(family, Typeface.NORMAL);
    }

    // ----------------------------------------------- colours written in the code

    /*
     * Comments, chips and links are drawn from colours YouTube sends or keeps in
     * its code, not from resources. The same stock values are swapped as they are
     * painted; see tooling/Hook.java.
     */
    private static int[] stock, ours;

    private static int swapped(int colour) {
        int[] from = stock;
        if (from == null) return colour;
        for (int i = 0; i < from.length; i++) {
            if (from[i] == colour) return ours[i];
        }
        return colour;
    }

    public static void setColor(Paint paint, int colour) {
        paint.setColor(swapped(colour));
    }

    public static void setColor(GradientDrawable drawable, int colour) {
        drawable.setColor(swapped(colour));
    }

    private static void literals(Context c) {
        Tone l = tone(c, Style.get(c), false), d = tone(c, Style.get(c), true);
        stock = new int[] {0xFFFFFFFF, 0xFFF9F9F9, 0xFFF2F2F2, 0xFFF1F1F1, 0xFFE5E5E5,
                0xFF0F0F0F, 0xFF212121, 0xFF282828, 0xFF272727,
                0xFF065FD4, 0xFF3EA6FF, 0xFFFF0000, 0xFFFF0033};
        ours = new int[] {l.page, l.page, l.chip, l.chip, l.chip,
                d.page, d.raised, d.raised, d.chip,
                l.accent, d.accent, l.accent, l.accent};
    }

    // --------------------------------------------------------------- colours

    /** The handful of colours a style is made of, for one tone. */
    private static final class Tone {
        int page, raised, chip, text, faint, accent;
    }

    private static Tone tone(Context base, int style, boolean dark) {
        Context c = Style.toned(base, dark);
        Tone t = new Tone();
        t.page = Style.page(c, style);
        boolean ownPage = Style.prefs(c).getInt(dark ? "page_dark" : "page_light", 0) != 0
                || dark && Style.amoled(c);
        switch (style) {
            case Style.GLASS:
                if (!ownPage) t.page = dark ? 0xFF0A1022 : 0xFFE9F1FD;
                t.raised = dark ? 0xFF18233F : 0xFFF8FBFF;
                t.chip = dark ? 0xFF222F52 : 0xFFD3E2FA;
                t.text = dark ? 0xFFEAF2FF : 0xFF0B1836;
                t.faint = dark ? 0xFF9FB2D6 : 0xFF4F628A;
                break;
            case Style.NEUMO:
                t.raised = t.page;
                t.chip = Style.mix(t.page, dark ? 0xFFFFFFFF : 0xFF5A6B8C, dark ? 0.07f : 0.11f);
                t.text = dark ? 0xFFE3E6EC : 0xFF303848;
                t.faint = dark ? 0xFF98A0AD : 0xFF6B768C;
                break;
            case Style.ACRYLIC:
                if (!ownPage) t.page = dark ? 0xFF202020 : 0xFFF0F0F0;
                t.raised = dark ? 0xFF2C2C2C : 0xFFFCFCFC;
                t.chip = dark ? 0xFF383838 : 0xFFE1E1E1;
                t.text = dark ? 0xFFFFFFFF : 0xFF1A1A1A;
                t.faint = dark ? 0xFFB4B4B4 : 0xFF5E5E5E;
                break;
            case Style.TERMINAL:
                t.raised = dark ? 0xFF0B120B : 0xFFFFFFFF;
                t.chip = dark ? 0xFF102615 : 0xFFDCEEDC;
                t.text = dark ? 0xFFC8F7C8 : 0xFF0E2A10;
                t.faint = dark ? 0xFF5FBF6F : 0xFF3F7A48;
                break;
            case Style.DOTS:
                if (!ownPage) t.page = dark ? 0xFF000000 : 0xFFF2F2EF;
                t.raised = dark ? 0xFF111111 : 0xFFFFFFFF;
                t.chip = dark ? 0xFF1F1F1F : 0xFFE2E2DE;
                t.text = dark ? 0xFFFFFFFF : 0xFF000000;
                t.faint = dark ? 0xFF8C8C8C : 0xFF666666;
                break;
            default:
                t.raised = c.getColor(dark ? android.R.color.system_neutral1_800 : android.R.color.system_neutral1_10);
                t.chip = c.getColor(dark ? android.R.color.system_accent2_800 : android.R.color.system_accent2_100);
                t.text = c.getColor(dark ? android.R.color.system_neutral1_50 : android.R.color.system_neutral1_900);
                t.faint = c.getColor(dark ? android.R.color.system_neutral2_200 : android.R.color.system_neutral2_600);
        }
        int page = Looks.colour(c, style, CustomStyle.PAGE);
        int card = Looks.colour(c, style, CustomStyle.CARD);
        int words = Looks.colour(c, style, CustomStyle.TEXT);
        if (page != 0 && !ownPage) t.page = page;
        if (style == Style.NEUMO) t.raised = t.page;
        if (card != 0) t.raised = card;
        if (words != 0) {
            t.text = words;
            t.faint = Style.mix(words, t.page, 0.35f);
        }
        if (page != 0 || card != 0) t.chip = Style.mix(t.page, t.text, 0.10f);
        boolean black = dark && Style.amoled(c);
        if (black) {
            t.page = 0xFF000000;
            t.raised = 0xFF0C0C0C;
            t.chip = 0xFF1C1C1C;
            t.text = 0xFFF2F2F2;
            t.faint = 0xFFA6A6A6;
        }
        t.accent = Style.accent(c, style);
        // a chosen accent also tints what would otherwise be the style's grey
        if (Style.accentChoice(c) != 0 && !black) t.chip = Style.mix(t.chip, t.accent, 0.16f);
        return t;
    }

    private static int alpha(int colour, int percent) {
        return colour & 0x00FFFFFF | (percent * 255 / 100) << 24;
    }

    /** YouTube's palette tokens (names without their common prefix) in the colours of a style. */
    private static TreeMap<String, Integer> colours(Context c) {
        int style = Style.get(c);
        Tone l = tone(c, style, false), d = tone(c, style, true);
        TreeMap<String, Integer> all = new TreeMap<>();
        // the light theme's surfaces
        put(all, l.page, "baseline_white_white1", "default_baseline_white_white2", "default_grey95",
                "default_grey99");
        put(all, l.chip, "default_baseline_white_white3", "default_baseline_white_white4", "default_grey90",
                "baseline_opaque_white1_overlay10", "baseline_opaque_black_pure_alpha10",
                "baseline_opaque_white3_overlay10");
        // the dark theme's surfaces; the darkest of them are also the light theme's text
        put(all, d.page, "default_baseline_black_black3", "default_baseline_black_black4",
                "default_baseline_black_black2", "default_grey1", "default_grey5", "default_grey10");
        put(all, d.raised, "default_baseline_black_black1", "default_baseline_black_black0", "default_grey20",
                "default_grey25");
        put(all, d.chip, "default_grey30", "baseline_opaque_black3_overlay10",
                "baseline_opaque_white1_alpha20");
        put(all, alpha(d.text, 10), "baseline_transparent_white1_alpha10");
        put(all, alpha(l.text, 8), "baseline_transparent_black_pure_alpha5");
        put(all, alpha(d.raised, 96), "baseline_transparent_black1_alpha95", "baseline_transparent_black1_alpha98");
        put(all, alpha(l.page, 96), "baseline_transparent_white1_alpha95", "baseline_transparent_white1_alpha98");
        // secondary text
        put(all, d.faint, "default_baseline_grey_grey1", "default_baseline_grey_grey2", "default_grey80");
        put(all, l.faint, "default_baseline_grey_grey4", "default_baseline_grey_grey5", "default_grey40",
                "default_grey50");
        // red and blue become the accent
        put(all, l.accent, "baseline_red_youtube_red", "baseline_red_medium_red", "baseline_red_dark_red",
                "baseline_blue_dark_blue");
        put(all, d.accent, "baseline_red_light_red", "baseline_blue_light_blue");
        put(all, Style.mix(l.accent, l.page, 0.82f), "baseline_blue_pale_blue");
        put(all, Style.mix(d.accent, d.page, 0.70f), "baseline_blue_navy_blue");
        return all;
    }

    private static void put(TreeMap<String, Integer> into, int colour, String... names) {
        for (String name : names) into.put(name, colour);
    }

    // ---------------------------------------------------------------- shapes

    private static final String[] RADII = {
            "yt_sys_measurement_radius_shape_extra_small", "yt_sys_measurement_radius_shape_small",
            "yt_sys_measurement_radius_shape_medium", "yt_sys_measurement_radius_shape_large",
            "yt_sys_measurement_radius_shape_extra_large", "yt_sys_measurement_radius_xsmall",
            "yt_sys_measurement_radius_small", "yt_sys_measurement_radius_medium",
            "yt_sys_measurement_radius_large", "yt_sys_measurement_radius_xlarge",
            "bottom_sheet_corner_radius", "dialog_corner_radius", "card_corner_radius", "chip_corner_radius",
            "thumbnail_corner_radius", "google_card_corner_radius", "lockup_compact_thumbnail_corner_radius"};

    private static float roundness(int style) {
        switch (style) {
            case Style.GLASS: return 1.5f;
            case Style.NEUMO: return 1.3f;
            case Style.ACRYLIC: return 0.4f;
            case Style.TERMINAL: return 0f;
            case Style.DOTS: return 0.7f;
            default: return 1.2f;
        }
    }

    // ----------------------------------------------------------------- table

    private static int find(Resources r, String name, String type, String own) {
        int id = r.getIdentifier(name, type, own);
        return id != 0 ? id : r.getIdentifier(name, type, "com.google.android.youtube");
    }

    /** The overlay: a resource table holding only what is replaced, under YouTube's own ids. */
    private static byte[] table(Context c) throws IOException {
        Resources r = c.getResources();
        String own = c.getPackageName();
        // type id -> entry number -> {value type, value}
        TreeMap<Integer, TreeMap<Integer, int[]>> types = new TreeMap<>();
        for (java.util.Map.Entry<String, Integer> one : colours(c).entrySet()) {
            add(types, find(r, "yt_ref_color_constants_" + one.getKey(), "color", own),
                    TypedValue.TYPE_INT_COLOR_ARGB8, one.getValue());
        }
        Tone light = tone(c, Style.get(c), false);
        add(types, find(r, "yt_youtube_red", "color", own), TypedValue.TYPE_INT_COLOR_ARGB8, light.accent);

        CustomStyle look = Looks.current(c);
        float scale = look != null && look.roundness >= 0 ? look.roundness : roundness(Style.get(c));
        if (scale != 1f) {
            for (String name : RADII) {
                int id = find(r, name, "dimen", own);
                if (id == 0) continue;
                int pixels = Math.round(r.getDimension(id) * scale);
                add(types, id, TypedValue.TYPE_DIMENSION, pixels << 8 | TypedValue.COMPLEX_UNIT_PX);
            }
        }

        List<String> strings = new ArrayList<>();
        if (ownFile != null || family != null && fontFile(family) != null) {
            strings.add("res/kitsutube_font.ttf");
            for (String weight : new String[] {"", "_black", "_bold", "_extrabold", "_light", "_medium", "_semibold"}) {
                add(types, find(r, "youtube_sans" + weight, "font", own), TypedValue.TYPE_STRING, 0);
            }
        }
        return encode(own, types, strings);
    }

    private static void add(TreeMap<Integer, TreeMap<Integer, int[]>> types, int id, int kind, int value) {
        if (id >>> 24 != 0x7f) return;
        types.computeIfAbsent((id >> 16) & 0xff, key -> new TreeMap<>())
                .put(id & 0xffff, new int[] {kind, value});
    }

    private static byte[] encode(String packageName, TreeMap<Integer, TreeMap<Integer, int[]>> types,
                                 List<String> strings) throws IOException {
        int last = types.isEmpty() ? 1 : types.lastKey();
        List<String> typeNames = new ArrayList<>();
        for (int i = 1; i <= last; i++) typeNames.add("t" + i);
        TreeMap<Integer, int[]> none = new TreeMap<>();
        for (int i = 1; i <= last; i++) {
            TreeMap<Integer, int[]> entries = types.getOrDefault(i, none);
            if (entries.isEmpty()) continue;
            if (entries.firstEntry().getValue()[0] == TypedValue.TYPE_INT_COLOR_ARGB8) typeNames.set(i - 1, "color");
            else if (entries.firstEntry().getValue()[0] == TypedValue.TYPE_DIMENSION) typeNames.set(i - 1, "dimen");
            else typeNames.set(i - 1, "font");
        }

        Chunk body = new Chunk();
        byte[] typePool = pool(typeNames);
        byte[] keyPool = pool(java.util.Collections.singletonList("k"));
        body.write(typePool);
        body.write(keyPool);
        for (java.util.Map.Entry<Integer, TreeMap<Integer, int[]>> type : types.entrySet()) {
            int count = type.getValue().lastKey() + 1;
            // ResTable_typeSpec
            body.u16(0x0202).u16(16).u32(16 + 4 * count).u8(type.getKey()).u8(0).u16(0).u32(count);
            for (int i = 0; i < count; i++) body.u32(0);
            // ResTable_type, for the default configuration
            int header = 20 + 64;
            int start = header + 4 * count;
            body.u16(0x0201).u16(header).u32(start + 16 * type.getValue().size())
                    .u8(type.getKey()).u8(0).u16(0).u32(count).u32(start);
            body.u32(64);
            for (int i = 0; i < 15; i++) body.u32(0);
            int at = 0;
            for (int i = 0; i < count; i++) {
                boolean has = type.getValue().containsKey(i);
                body.u32(has ? at : -1);
                if (has) at += 16;
            }
            for (int[] value : type.getValue().values()) {
                body.u16(8).u16(0).u32(0);
                body.u16(8).u8(0).u8(value[0]).u32(value[1]);
            }
        }

        final int header = 288;
        Chunk pack = new Chunk();
        pack.u16(0x0200).u16(header).u32(header + body.size()).u32(0x7f);
        char[] name = java.util.Arrays.copyOf(packageName.toCharArray(), 128);
        for (char one : name) pack.u16(one);
        pack.u32(header).u32(0).u32(header + typePool.length).u32(0).u32(0);
        pack.write(body.toByteArray());

        byte[] values = pool(strings);
        Chunk table = new Chunk();
        table.u16(0x0002).u16(12).u32(12 + values.length + pack.size()).u32(1);
        table.write(values);
        table.write(pack.toByteArray());
        return table.toByteArray();
    }

    /** A ResStringPool in UTF-8; every string here is short and ASCII. */
    private static byte[] pool(List<String> strings) throws IOException {
        Chunk data = new Chunk();
        List<Integer> offsets = new ArrayList<>();
        for (String one : strings) {
            byte[] text = one.getBytes(StandardCharsets.UTF_8);
            offsets.add(data.size());
            data.u8(text.length).u8(text.length);
            data.write(text);
            data.u8(0);
        }
        while (data.size() % 4 != 0) data.u8(0);
        int start = 28 + 4 * strings.size();
        Chunk pool = new Chunk();
        pool.u16(0x0001).u16(28).u32(start + data.size()).u32(strings.size()).u32(0).u32(0x100)
                .u32(strings.isEmpty() ? 0 : start).u32(0);
        for (int offset : offsets) pool.u32(offset);
        pool.write(data.toByteArray());
        return pool.toByteArray();
    }

    /** Little-endian numbers, as resource tables are written. */
    private static final class Chunk extends ByteArrayOutputStream {
        Chunk u8(int value) {
            write(value);
            return this;
        }

        Chunk u16(int value) {
            return u8(value).u8(value >> 8);
        }

        Chunk u32(int value) {
            return u16(value).u16(value >> 16);
        }
    }
}
