/*
 * KitsuTube (GPL-3.0). The assistant's thinking, the same as kitsuAI's Python: which settings to
 * offer the model, what to ask it, what it may answer. tests/ai/golden.json holds them together.
 * No Android here.
 */
package cat.kitsune.tube;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AiCore {

    static final int MAX_CHANGES = 5, MAX_QUESTION = 120, MAX_PHRASE = 300, OFFERED = 8;
    static final String SYSTEM = "Ты помощник настроек KitsuTube. Отвечай одним JSON без пояснений: "
            + "{\"changes\":[{\"key\":K,\"value\":V}]} для изменений, {\"clarify\":\"вопрос\"} если непонятно, "
            + "какую настройку имели в виду, {\"none\":true} если такой настройки нет или просьба не про "
            + "настройки. Используй только ключи из списка.";
    static final String UNCLEAR = "Не понял. Напишите, какую настройку изменить и как.";

    static final class Value {
        String id, ru, en;
        int number;
        List<String> synonyms;
    }

    static final class Setting {
        String id, type, section, title, titleEn, desc, descEn, apply, store, writer, unit, warning;
        boolean danger;
        /** Boolean, Long or the id of a value. */
        Object fallback;
        long min, max;
        List<String> synonyms, keys;
        final List<Value> values = new ArrayList<>();
        final Map<String, Object> requires = new LinkedHashMap<>();

        Value value(Object id) {
            for (Value one : values) if (one.id.equals(id)) return one;
            return null;
        }
    }

    final Map<String, Setting> schema = new LinkedHashMap<>();
    private final Map<String, Map<String, Integer>> docs = new LinkedHashMap<>();
    private final Map<String, Double> idf = new HashMap<>();
    private double average;

    AiCore(String json) {
        Map<?, ?> file = (Map<?, ?>) AiJson.parse(json);
        for (Object one : (List<?>) file.get("settings")) {
            Map<?, ?> m = (Map<?, ?>) one;
            Setting s = new Setting();
            s.id = (String) m.get("id");
            s.type = (String) m.get("type");
            s.section = (String) m.get("section");
            s.title = (String) m.get("title_ru");
            s.titleEn = (String) m.get("title_en");
            s.desc = (String) m.get("desc_ru");
            s.descEn = (String) m.get("desc_en");
            s.apply = (String) m.get("apply");
            s.store = (String) m.get("store");
            s.writer = (String) m.get("writer");
            s.unit = m.get("unit") == null ? "" : (String) m.get("unit");
            s.warning = m.get("warning_ru") == null ? "" : (String) m.get("warning_ru");
            s.danger = Boolean.TRUE.equals(m.get("danger"));
            s.fallback = m.get("default");
            if (s.type.equals("int")) {
                s.min = (Long) m.get("min");
                s.max = (Long) m.get("max");
            }
            s.synonyms = strings(m.get("synonyms"));
            s.keys = strings(m.get("keys"));
            if (m.get("values") != null) {
                for (Object each : (List<?>) m.get("values")) {
                    Map<?, ?> v = (Map<?, ?>) each;
                    Value value = new Value();
                    value.id = (String) v.get("id");
                    value.ru = (String) v.get("ru");
                    value.en = (String) v.get("en");
                    value.number = ((Long) v.get("int")).intValue();
                    value.synonyms = strings(v.get("synonyms"));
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
        index();
    }

    private static List<String> strings(Object list) {
        List<String> out = new ArrayList<>();
        for (Object one : (List<?>) list) out.add((String) one);
        return out;
    }

    // ---------------------------------------------------------------- retrieval (retrieval.py)

    private static final List<String> ENDINGS = new ArrayList<>(Arrays.asList(
            "ами ями ого его ому ему ыми ими ах ях ов ев ей ой ый ий ая яя ое ее ые ие ую юю ом ем ам ям ть ся а я ы и у ю о е ь s ing"
                    .split(" ")));
    static {
        ENDINGS.sort((a, b) -> b.length() - a.length()); // stable, as Python's sorted
    }
    private static final Set<String> STOP = new HashSet<>(Arrays.asList(
            "и в на с у к по а но не мне я это the a an to of on off in my please плиз пж включи выключи убери сделай enable disable turn make"
                    .split(" ")));
    private static final Pattern WORD = Pattern.compile("[a-zа-я0-9]+");

    private static String stem(String word) {
        for (String end : ENDINGS) {
            if (word.length() - end.length() >= 3 && word.endsWith(end)) {
                return word.substring(0, word.length() - end.length());
            }
        }
        return word;
    }

    private static List<String> terms(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = WORD.matcher(text.toLowerCase(Locale.ROOT).replace('ё', 'е'));
        while (m.find()) {
            if (STOP.contains(m.group())) continue;
            String stem = stem(m.group());
            out.add("w:" + stem);
            String padded = " " + stem + " ";
            for (int i = 0; i + 3 <= padded.length(); i++) out.add(padded.substring(i, i + 3));
        }
        return out;
    }

    private void index() {
        long total = 0;
        for (Setting s : schema.values()) {
            List<String> strong = new ArrayList<>(s.synonyms);
            strong.add(s.title);
            strong.add(s.titleEn);
            List<String> all = new ArrayList<>(strong);
            all.addAll(strong);
            all.add(s.desc);
            all.add(s.descEn);
            for (Value v : s.values) {
                all.add(v.ru);
                all.add(v.en);
                all.addAll(v.synonyms);
            }
            Map<String, Integer> count = new HashMap<>();
            for (String term : terms(String.join(" ", all))) {
                count.merge(term, 1, Integer::sum);
                total++;
            }
            docs.put(s.id, count);
        }
        average = (double) total / docs.size();
        Map<String, Integer> seen = new HashMap<>();
        for (Map<String, Integer> doc : docs.values()) {
            for (String term : doc.keySet()) seen.merge(term, 1, Integer::sum);
        }
        for (Map.Entry<String, Integer> one : seen.entrySet()) {
            int n = one.getValue();
            idf.put(one.getKey(), Math.log(1 + (docs.size() - n + .5) / (n + .5)));
        }
    }

    /** The settings the model is offered for this phrase, the likeliest first. */
    List<String> search(String phrase) {
        Set<String> query = new LinkedHashSet<>(terms(phrase));
        Map<String, Double> scores = new HashMap<>();
        for (Map.Entry<String, Map<String, Integer>> doc : docs.entrySet()) {
            int size = 0;
            for (int n : doc.getValue().values()) size += n;
            double total = 0;
            for (String t : query) {
                Integer f = doc.getValue().get(t);
                if (f == null) continue;
                double weight = t.startsWith("w:") ? 3.0 : 0.6;
                total += weight * idf.get(t) * f * 2.2 / (f + 1.2 * (.25 + .75 * size / average));
            }
            if (total > 0) scores.put(doc.getKey(), total);
        }
        List<String> out = new ArrayList<>(scores.keySet());
        out.sort((a, b) -> {
            int by = Double.compare(scores.get(b), scores.get(a));
            return by != 0 ? by : a.compareTo(b);
        });
        return new ArrayList<>(out.subList(0, Math.min(OFFERED, out.size())));
    }

    // ---------------------------------------------------------------- protocol (protocol.py)

    static String cut(String phrase) {
        return phrase.codePointCount(0, phrase.length()) <= MAX_PHRASE ? phrase
                : phrase.substring(0, phrase.offsetByCodePoints(0, MAX_PHRASE));
    }

    private String describe(Setting s) {
        String kind;
        if (s.type.equals("bool")) kind = "true|false";
        else if (s.type.equals("int")) kind = s.min + ".." + s.max;
        else {
            List<String> all = new ArrayList<>();
            for (Value v : s.values) all.add(v.id + "(" + v.ru + ")");
            kind = String.join("|", all);
        }
        return s.id + ": " + s.title + " / " + s.titleEn + " [" + kind + "]";
    }

    String userPrompt(String phrase, List<String> candidates, Map<String, Object> state) {
        List<String> lines = new ArrayList<>();
        for (String id : candidates) {
            Setting s = schema.get(id);
            lines.add(describe(s) + " сейчас=" + AiJson.write(state.getOrDefault(id, s.fallback)));
        }
        return "Настройки:\n" + String.join("\n", lines) + "\nПросьба: " + phrase;
    }

    private static Map<String, Object> closed(Map<String, Object> properties) {
        return AiJson.object("type", "object", "properties", properties,
                "required", new ArrayList<>(properties.keySet()), "additionalProperties", false);
    }

    private static Map<String, Object> valueSchema(Setting s) {
        if (s.type.equals("bool")) return AiJson.object("type", "boolean");
        if (s.type.equals("int")) return AiJson.object("type", "integer", "minimum", s.min, "maximum", s.max);
        List<String> all = new ArrayList<>();
        for (Value v : s.values) all.add(v.id);
        return AiJson.object("enum", all);
    }

    /** For Ollama's "format" parameter. */
    Map<String, Object> jsonSchema(List<String> candidates) {
        List<Object> options = new ArrayList<>();
        if (!candidates.isEmpty()) {
            List<Object> items = new ArrayList<>();
            for (String id : candidates) {
                items.add(closed(AiJson.object("key", AiJson.object("const", id),
                        "value", valueSchema(schema.get(id)))));
            }
            options.add(closed(AiJson.object("changes", AiJson.object("type", "array", "minItems", 1,
                    "maxItems", MAX_CHANGES, "items", AiJson.object("anyOf", items)))));
        }
        options.add(closed(AiJson.object("clarify", AiJson.object("type", "string", "maxLength", MAX_QUESTION))));
        options.add(closed(AiJson.object("none", AiJson.object("const", true))));
        return AiJson.object("anyOf", options);
    }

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

    /** validate(), with a question in place of anything unusable (engine.py). */
    Answer answer(String text, List<String> candidates) {
        try {
            return validate(text, candidates);
        } catch (IllegalArgumentException bad) {
            Answer out = new Answer();
            out.clarify = UNCLEAR;
            return out;
        }
    }
}
