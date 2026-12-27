/*
 * KitsuTube (GPL-3.0). The assistant's settings schema and the check of what the model proposes, the
 * same rules as kitsuAI's protocol.py. No Android here.
 */
package cat.kitsune.tube;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class AiCore {

    static final int MAX_CHANGES = 5, MAX_QUESTION = 120;

    static final class Value {
        String id, ru, en;
        int number;
    }

    static final class Setting {
        String id, type, title, titleEn, apply, store, writer, unit, warning, warningEn;
        boolean danger;
        /** Boolean, Long or the id of a value. */
        Object fallback;
        long min, max;
        List<String> keys;
        final List<Value> values = new ArrayList<>();
        final Map<String, Object> requires = new LinkedHashMap<>();

        Value value(Object id) {
            for (Value one : values) if (one.id.equals(id)) return one;
            return null;
        }
    }

    final Map<String, Setting> schema = new LinkedHashMap<>();

    AiCore(String json) {
        Map<?, ?> file = (Map<?, ?>) AiJson.parse(json);
        for (Object one : (List<?>) file.get("settings")) {
            Map<?, ?> m = (Map<?, ?>) one;
            Setting s = new Setting();
            s.id = (String) m.get("id");
            s.type = (String) m.get("type");
            s.title = (String) m.get("title_ru");
            s.titleEn = (String) m.get("title_en");
            s.apply = (String) m.get("apply");
            s.store = (String) m.get("store");
            s.writer = (String) m.get("writer");
            s.unit = m.get("unit") == null ? "" : (String) m.get("unit");
            s.warning = m.get("warning_ru") == null ? "" : (String) m.get("warning_ru");
            s.warningEn = m.get("warning_en") == null ? "" : (String) m.get("warning_en");
            s.danger = Boolean.TRUE.equals(m.get("danger"));
            s.fallback = m.get("default");
            if (s.type.equals("int")) {
                s.min = (Long) m.get("min");
                s.max = (Long) m.get("max");
            }
            s.keys = strings(m.get("keys"));
            if (m.get("values") != null) {
                for (Object each : (List<?>) m.get("values")) {
                    Map<?, ?> v = (Map<?, ?>) each;
                    Value value = new Value();
                    value.id = (String) v.get("id");
                    value.ru = (String) v.get("ru");
                    value.en = (String) v.get("en");
                    value.number = ((Long) v.get("int")).intValue();
                    s.values.add(value);
                }
            }
            if (m.get("requires") != null) {
                for (Map.Entry<?, ?> need : ((Map<?, ?>) m.get("requires")).entrySet()) {
                    s.requires.put((String) need.getKey(), need.getValue());
                }
            }
            schema.put(s.id, s);
        }
    }

    private static List<String> strings(Object list) {
        List<String> out = new ArrayList<>();
        for (Object one : (List<?>) list) out.add((String) one);
        return out;
    }

    // ---------------------------------------------------------------- the check (protocol.py)

    static final class Change {
        final String key;
        final Object value;

        Change(String key, Object value) {
            this.key = key;
            this.value = value;
        }
    }

    static final class Answer {
        boolean none;
        String clarify;
        final List<Change> changes = new ArrayList<>();
    }

    /** The model's text as a safe answer. @throws IllegalArgumentException for anything outside the schema */
    Answer validate(String text, List<String> candidates) {
        Object parsed = AiJson.parse(text);
        if (!(parsed instanceof Map) || ((Map<?, ?>) parsed).size() != 1) throw no("expected one field");
        Map<?, ?> map = (Map<?, ?>) parsed;
        Answer out = new Answer();
        if (Boolean.TRUE.equals(map.get("none"))) {
            out.none = true;
            return out;
        }
        Object question = map.get("clarify");
        if (question instanceof String) {
            String words = (String) question;
            if (!words.isEmpty() && words.codePointCount(0, words.length()) <= MAX_QUESTION) {
                out.clarify = words;
                return out;
            }
        }
        Object changes = map.get("changes");
        if (!(changes instanceof List) || ((List<?>) changes).isEmpty()
                || ((List<?>) changes).size() > MAX_CHANGES) throw no("bad changes");
        Set<String> seen = new HashSet<>();
        for (Object one : (List<?>) changes) {
            if (!(one instanceof Map)) throw no("unknown key");
            Map<?, ?> c = (Map<?, ?>) one;
            if (c.size() != 2 || !c.containsKey("key") || !c.containsKey("value") || !(c.get("key") instanceof String)
                    || !schema.containsKey(c.get("key"))) throw no("unknown key");
            String key = (String) c.get("key");
            Object value = c.get("value");
            if (!seen.add(key) || candidates != null && !candidates.contains(key)) {
                throw no("repeated or not offered: " + key);
            }
            if (!fits(schema.get(key), value)) throw no("bad value for " + key);
            out.changes.add(new Change(key, value));
        }
        return out;
    }

    private static boolean fits(Setting s, Object value) {
        if (s.type.equals("bool")) return value instanceof Boolean;
        if (s.type.equals("int")) {
            return value instanceof Long && (Long) value >= s.min && (Long) value <= s.max;
        }
        return value instanceof String && s.value(value) != null;
    }

    private static IllegalArgumentException no(String why) {
        return new IllegalArgumentException(why);
    }
}
