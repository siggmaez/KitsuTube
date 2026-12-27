/*
 * KitsuTube (GPL-3.0). The assistant's changes: what they would do, writing them the way the
 * settings screens do, and taking them back. No Android here; Ai gives the storage.
 */
package cat.kitsune.tube;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class AiApply {

    static final String MOD = "kitsutube", PATCHES = "morphe_prefs";
    private static final String[] SHORTS = {"home", "search", "subscriptions", "history", "channel",
            "search_suggestions", "video_description"};

    /** The settings files; values are Boolean, Integer, String or null when there is none. */
    interface Store {
        Object get(String file, String key);

        /** A null value removes the key. */
        void put(String file, String key, Object value);
    }

    static final class Row {
        final AiCore.Setting setting;
        final Object before, after;

        Row(AiCore.Setting setting, Object before, Object after) {
            this.setting = setting;
            this.before = before;
            this.after = after;
        }
    }

    private AiApply() {
    }

    /** What every setting is now, as the schema names it. */
    static Map<String, Object> state(AiCore core, Store store, boolean verified) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (AiCore.Setting s : core.schema.values()) {
            Object saved = store.get(s.store, s.keys.get(0));
            Object value = s.fallback;
            if (s.type.equals("bool")) {
                if (saved instanceof Boolean) value = saved;
            } else if (s.type.equals("int")) {
                if (saved instanceof Integer) value = (long) (Integer) saved;
            } else if (saved instanceof Integer) {
                int number = (Integer) saved;
                // as Net.route reads it: two modes no longer offered, and the server's needs the account
                if (s.id.equals("route") && (number == 1 || number == 2 || number == 4 && !verified)) number = 3;
                for (AiCore.Value v : s.values) if (v.number == number) value = v.id;
                if (s.id.equals("accent") && number >= s.values.size()) value = "custom";
            }
            out.put(s.id, value);
        }
        return out;
    }

    /** The rows "was → becomes", with the switches a change depends on; what would not change is left out. */
    static List<Row> plan(AiCore core, Map<String, Object> state, List<AiCore.Change> changes) {
        Map<String, Object> wanted = new LinkedHashMap<>();
        for (AiCore.Change c : changes) {
            for (Map.Entry<String, Object> need : core.schema.get(c.key).requires.entrySet()) {
                wanted.putIfAbsent(need.getKey(), need.getValue());
            }
        }
        for (AiCore.Change c : changes) wanted.put(c.key, c.value);
        List<Row> out = new ArrayList<>();
        for (Map.Entry<String, Object> one : wanted.entrySet()) {
            AiCore.Setting s = core.schema.get(one.getKey());
            Object before = state.getOrDefault(s.id, s.fallback);
            if (!before.equals(one.getValue())) out.add(new Row(s, before, one.getValue()));
        }
        return out;
    }

    static String label(AiCore.Setting s, Object value) {
        return label(s, value, true);
    }

    static String label(AiCore.Setting s, Object value, boolean russian) {
        if (s.type.equals("bool")) {
            return Boolean.TRUE.equals(value) ? russian ? "включить" : "on" : russian ? "выключить" : "off";
        }
        if (s.type.equals("enum")) {
            AiCore.Value v = s.value(value);
            return v == null ? russian ? "свой цвет" : "custom colour" : russian ? v.ru : v.en;
        }
        return value + s.unit;
    }

    /** "Убрать Shorts совсем": every place it is written to. The settings screen uses it too. */
    static List<Object[]> shortsGone(Object on) {
        List<Object[]> out = new ArrayList<>();
        out.add(new Object[] {MOD, "no_shorts", on});
        out.add(new Object[] {MOD, "hide_shorts", on});
        for (String where : SHORTS) out.add(new Object[] {PATCHES, "morphe_hide_shorts_" + where, on});
        out.add(new Object[] {PATCHES, "morphe_disable_shorts_resuming_on_startup", on});
        return out;
    }

    /** "Настройки вместо профиля", likewise. */
    static List<Object[]> hideYou(Object on) {
        List<Object[]> out = new ArrayList<>();
        out.add(new Object[] {MOD, "hide_you", on});
        out.add(new Object[] {PATCHES, "morphe_show_settings_button", on});
        return out;
    }

    static void write(List<Object[]> writes, Store store) {
        for (Object[] w : writes) store.put((String) w[0], (String) w[1], w[2]);
    }

    /** Every place this setting is written to, with the value each gets. */
    static List<Object[]> writes(AiCore.Setting s, Object value, String ownPackage) {
        List<Object[]> out = new ArrayList<>();
        Object stored = s.type.equals("enum") ? (Object) s.value(value).number
                : s.type.equals("int") ? (Object) ((Long) value).intValue() : value;
        for (String key : s.keys) out.add(new Object[] {s.store, key, stored});
        if (s.writer.equals("shorts_gone")) out.addAll(shortsGone(value));
        if (s.writer.equals("hide_you")) out.addAll(hideYou(value));
        if (s.id.equals("download_button")) {
            out.add(new Object[] {PATCHES, "morphe_external_downloader_name", ownPackage});
        }
        return out;
    }

    /**
     * Writes the rows. A dangerous one is written only when its id is among the confirmed.
     * Returns the record for undo() as JSON, or null when nothing was written.
     */
    static String apply(List<Row> rows, Set<String> confirmed, Store store, String ownPackage) {
        List<Object> ids = new ArrayList<>();
        Map<String, Object> before = new LinkedHashMap<>();
        for (Row row : rows) {
            if (row.setting.danger && !confirmed.contains(row.setting.id)) continue;
            for (Object[] w : writes(row.setting, row.after, ownPackage)) {
                String file = (String) w[0], key = (String) w[1];
                if (!before.containsKey(file + "/" + key)) {
                    before.put(file + "/" + key, AiJson.object("f", file, "k", key, "v", store.get(file, key)));
                }
                store.put(file, key, w[2]);
            }
            ids.add(row.setting.id);
        }
        return ids.isEmpty() ? null
                : AiJson.write(AiJson.object("ids", ids, "keys", new ArrayList<>(before.values())));
    }

    /** Takes back what apply() wrote; returns the ids of the settings concerned. */
    static List<String> undo(String record, Store store) {
        Map<?, ?> map = (Map<?, ?>) AiJson.parse(record);
        for (Object one : (List<?>) map.get("keys")) {
            Map<?, ?> was = (Map<?, ?>) one;
            Object value = was.get("v");
            if (value instanceof Long) value = ((Long) value).intValue();
            store.put((String) was.get("f"), (String) was.get("k"), value);
        }
        List<String> ids = new ArrayList<>();
        for (Object id : (List<?>) map.get("ids")) ids.add((String) id);
        return ids;
    }
}
