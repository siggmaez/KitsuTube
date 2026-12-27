/*
 * KitsuTube (GPL-3.0). A style someone wrote themselves: see docs/CUSTOMIZE.md.
 */
package cat.kitsune.tube;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

final class CustomStyle {

    /** In the order of Style's own numbers, and so are the marks. */
    static final String[] BASES = {"material", "glass", "neumorphism", "acrylic", "terminal", "dots"};
    static final String[] MARKS = {"pill", "glass", "dimple", "square", "brackets", "ring"};
    static final int PAGE = 0, CARD = 1, TEXT = 2, ACCENT = 3;
    private static final String[] COLOURS = {"page", "card", "text", "accent"};

    String name;
    int base, mark = -1, corners = -1;
    float roundness = -1;
    /** 0 where the base style's own colour stays. */
    final int[] light = new int[4], dark = new int[4];

    static CustomStyle parse(String text) {
        Object read;
        try {
            read = AiJson.parse(text.startsWith("\uFEFF") ? text.substring(1) : text);
        } catch (RuntimeException bad) {
            throw new IllegalArgumentException("Это не JSON: проверьте кавычки и запятые");
        }
        Map<?, ?> all = map(read, "файл");
        known(all, Arrays.asList("name", "base", "mark", "corners", "roundness", "light", "dark"));
        CustomStyle style = new CustomStyle();
        Object name = all.get("name");
        if (!(name instanceof String) || ((String) name).trim().isEmpty() || ((String) name).length() > 40) {
            throw new IllegalArgumentException("Нужно поле name: название до 40 знаков");
        }
        style.name = ((String) name).trim();
        style.base = one(all.get("base"), BASES, "base");
        if (all.containsKey("mark")) style.mark = one(all.get("mark"), MARKS, "mark");
        if (all.containsKey("corners")) style.corners = (int) number(all.get("corners"), 0, 32, "corners");
        if (all.containsKey("roundness")) style.roundness = (float) number(all.get("roundness"), 0, 2, "roundness");
        colours(all.get("light"), style.light, "light");
        colours(all.get("dark"), style.dark, "dark");
        return style;
    }

    private static void colours(Object value, int[] into, String where) {
        if (value == null) return;
        Map<?, ?> all = map(value, where);
        known(all, Arrays.asList(COLOURS));
        for (int i = 0; i < COLOURS.length; i++) {
            Object colour = all.get(COLOURS[i]);
            if (colour == null) continue;
            if (!(colour instanceof String) || !((String) colour).matches("#[0-9a-fA-F]{6}")) {
                throw new IllegalArgumentException(where + "." + COLOURS[i] + ": цвет пишется как #RRGGBB");
            }
            into[i] = 0xFF000000 | Integer.parseInt(((String) colour).substring(1), 16);
        }
    }

    private static Map<?, ?> map(Object value, String where) {
        if (value instanceof Map) return (Map<?, ?>) value;
        throw new IllegalArgumentException(where + ": ожидается объект в фигурных скобках");
    }

    private static void known(Map<?, ?> all, List<String> keys) {
        for (Object key : all.keySet()) {
            if (!keys.contains(String.valueOf(key))) throw new IllegalArgumentException("Неизвестное поле: " + key);
        }
    }

    private static int one(Object value, String[] names, String where) {
        int at = Arrays.asList(names).indexOf(String.valueOf(value));
        if (at < 0) throw new IllegalArgumentException(where + ": одно из " + String.join(", ", names));
        return at;
    }

    private static double number(Object value, double from, double to, String where) {
        if (value instanceof Number) {
            double n = ((Number) value).doubleValue();
            if (n >= from && n <= to) return n;
        }
        throw new IllegalArgumentException(where + ": число от " + (int) from + " до " + (int) to);
    }
}
