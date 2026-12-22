/*
 * KitsuTube (GPL-3.0).
 */
package cat.kitsune.tube;

import android.content.Context;
import java.lang.reflect.Field;

/** Looks for the captions, put over the style YouTube takes from the phone. */
public final class Subtitles {

    static final String[] NAMES = {"Как в системе", "Классика", "Жёлтые", "Контур без фона", "Светлая плашка",
            "Цвет акцента"};

    static int choice(Context c) {
        return Style.prefs(c).getInt("subs", 0);
    }

    /** Background, window, edge colour, edge type and text colour of a style; null for the phone's. */
    static int[] look(Context c, int choice) {
        switch (choice) {
            case 0: return null;
            case 1: return new int[] {0xC0000000, 0, 0xFF000000, 0, 0xFFFFFFFF};
            case 2: return new int[] {0, 0, 0xFF000000, 1, 0xFFFFE33B};
            case 3: return new int[] {0, 0, 0xFF000000, 1, 0xFFFFFFFF};
            case 4: return new int[] {0xE6FFFFFF, 0, 0xFF000000, 0, 0xFF101010};
            default: return new int[] {0x99000000, 0, 0xFF000000, 2, Style.accent(c) | 0xFF000000};
        }
    }

    /**
     * Called when a caption style (Larkf; in 21.35.448) has been made. Its fields: a background,
     * b window, c edge colour, d edge type (1 outline, 2 shadow), e text colour.
     */
    public static void styled(Object style) {
        Context c = Watch.context;
        if (c == null || choice(c) == 0) return;
        int[] look = look(c, choice(c));
        try {
            String[] names = {"a", "b", "c", "d", "e"};
            for (int i = 0; i < names.length; i++) {
                Field field = style.getClass().getDeclaredField(names[i]);
                field.setAccessible(true);
                field.setInt(style, look[i]);
            }
        } catch (ReflectiveOperationException other) {
            android.util.Log.w("KitsuTube", "captions: " + other);
        }
    }
}
