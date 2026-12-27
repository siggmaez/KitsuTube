/*
 * KitsuTube (GPL-3.0). The person's own styles: kept, chosen and asked for colours.
 */
package cat.kitsune.tube;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

final class Looks {

    private static final String FOLDER = "kitsutube_styles";
    private static String readName;
    private static CustomStyle read;

    static final class Saved {
        final String file;
        final CustomStyle style;

        Saved(String file, CustomStyle style) {
            this.file = file;
            this.style = style;
        }
    }

    static List<Saved> list(Context c) {
        List<Saved> found = new ArrayList<>();
        for (File file : Letters.list(c, FOLDER)) {
            CustomStyle style = load(file);
            if (style != null) found.add(new Saved(file.getName(), style));
        }
        return found;
    }

    private static CustomStyle load(File file) {
        try {
            return CustomStyle.parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        } catch (IOException | IllegalArgumentException broken) {
            return null;
        }
    }

    /** The own style in use, or null. Choosing another built-in style puts it aside. */
    static synchronized CustomStyle current(Context c) {
        String name = Style.prefs(c).getString("custom_style", "");
        if (name.isEmpty()) return null;
        if (!name.equals(readName)) {
            readName = name;
            read = load(new File(new File(c.getFilesDir(), FOLDER), name));
        }
        return read != null && read.base == Style.get(c) ? read : null;
    }

    static void use(Context c, Saved saved) {
        Style.prefs(c).edit().putString("custom_style", saved.file).putInt("style", saved.style.base)
                .putInt("accent", 0).putInt("page_light", 0).putInt("page_dark", 0).apply();
    }

    static void drop(Context c) {
        Style.prefs(c).edit().remove("custom_style").apply();
    }

    static Saved add(Context c, Uri from) throws IOException {
        File part = new File(c.getCacheDir(), "style.part");
        try {
            Letters.copy(c, from, part, 64 << 10);
            byte[] bytes = Files.readAllBytes(part.toPath());
            CustomStyle style = CustomStyle.parse(new String(bytes, StandardCharsets.UTF_8));
            File folder = new File(c.getFilesDir(), FOLDER);
            folder.mkdirs();
            String file = style.name.replaceAll("[/\\\\\\p{Cntrl}]", "").replaceAll("^\\.+", "") + ".kstyle";
            Files.write(new File(folder, file).toPath(), bytes);
            synchronized (Looks.class) {
                readName = null;
            }
            return new Saved(file, style);
        } finally {
            part.delete();
        }
    }

    static void remove(Context c, String file) {
        if (file.equals(Style.prefs(c).getString("custom_style", ""))) drop(c);
        new File(new File(c.getFilesDir(), FOLDER), file).delete();
        synchronized (Looks.class) {
            readName = null;
        }
    }

    /** The own colour for a slot of CustomStyle, or 0 to keep the style's. */
    static int colour(Context c, int style, int slot) {
        CustomStyle own = current(c);
        if (own == null || own.base != style) return 0;
        if (!Style.night(c)) return own.light[slot];
        int colour = own.dark[slot];
        // one accent is enough: at night it is lightened the way the built-in ones are
        if (colour == 0 && slot == CustomStyle.ACCENT && own.light[slot] != 0) {
            return Style.mix(own.light[slot], 0xFFFFFFFF, 0.45f);
        }
        return colour;
    }

    /** Which style's tab mark to draw. */
    static int mark(Context c, int style) {
        CustomStyle own = current(c);
        return own != null && own.base == style && own.mark >= 0 ? own.mark : style;
    }

    /** Changes when the own style in use changes. */
    static int signature(Context c) {
        CustomStyle own = current(c);
        return own == null ? 0 : java.util.Objects.hash(own.name, own.mark, own.corners, own.roundness,
                java.util.Arrays.hashCode(own.light), java.util.Arrays.hashCode(own.dark));
    }
}
