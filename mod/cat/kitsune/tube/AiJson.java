/*
 * KitsuTube (GPL-3.0). The little JSON the assistant needs: ordered objects, and the same
 * writing as Python's compact dumps. No Android here, so that it can be tested on its own.
 */
package cat.kitsune.tube;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Maps keep their order; whole numbers are Long, others Double. */
final class AiJson {

    private final String text;
    private int at, depth;

    private AiJson(String text) {
        this.text = text;
    }

    /** @throws IllegalArgumentException for anything that is not one JSON value */
    static Object parse(String text) {
        AiJson in = new AiJson(text);
        Object value = in.value();
        in.space();
        if (in.at != text.length()) throw in.wrong();
        return value;
    }

    static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out);
        return out.toString();
    }

    /** A map written as pairs: object("a", 1, "b", 2). */
    static Map<String, Object> object(Object... pairs) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) out.put((String) pairs[i], pairs[i + 1]);
        return out;
    }

    private static void write(Object value, StringBuilder out) {
        if (value instanceof Map) {
            out.append('{');
            String comma = "";
            for (Map.Entry<?, ?> one : ((Map<?, ?>) value).entrySet()) {
                out.append(comma);
                write(String.valueOf(one.getKey()), out);
                out.append(':');
                write(one.getValue(), out);
                comma = ",";
            }
            out.append('}');
        } else if (value instanceof List) {
            out.append('[');
            String comma = "";
            for (Object one : (List<?>) value) {
                out.append(comma);
                write(one, out);
                comma = ",";
            }
            out.append(']');
        } else if (value instanceof String) {
            out.append('"');
            for (char c : ((String) value).toCharArray()) {
                if (c == '"' || c == '\\') out.append('\\').append(c);
                else if (c == '\n') out.append("\\n");
                else if (c == '\r') out.append("\\r");
                else if (c == '\t') out.append("\\t");
                else if (c == '\b') out.append("\\b");
                else if (c == '\f') out.append("\\f");
                else if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                else out.append(c);
            }
            out.append('"');
        } else {
            out.append(String.valueOf(value));
        }
    }

    private IllegalArgumentException wrong() {
        return new IllegalArgumentException("not JSON at " + at);
    }

    private void space() {
        while (at < text.length() && " \t\r\n".indexOf(text.charAt(at)) >= 0) at++;
    }

    private boolean take(char c) {
        space();
        if (at >= text.length() || text.charAt(at) != c) return false;
        at++;
        return true;
    }

    private Object value() {
        space();
        if (at >= text.length() || ++depth > 32) throw wrong();
        Object out;
        char c = text.charAt(at);
        if (c == '{') {
            at++;
            Map<String, Object> map = new LinkedHashMap<>();
            if (!take('}')) {
                do {
                    space();
                    String key = string();
                    if (!take(':')) throw wrong();
                    map.put(key, value());
                } while (take(','));
                if (!take('}')) throw wrong();
            }
            out = map;
        } else if (c == '[') {
            at++;
            List<Object> list = new ArrayList<>();
            if (!take(']')) {
                do {
                    list.add(value());
                } while (take(','));
                if (!take(']')) throw wrong();
            }
            out = list;
        } else if (c == '"') {
            out = string();
        } else if (text.startsWith("true", at)) {
            at += 4;
            out = Boolean.TRUE;
        } else if (text.startsWith("false", at)) {
            at += 5;
            out = Boolean.FALSE;
        } else if (text.startsWith("null", at)) {
            at += 4;
            out = null;
        } else {
            out = number();
        }
        depth--;
        return out;
    }

    private Object number() {
        int from = at;
        while (at < text.length() && "+-.eE0123456789".indexOf(text.charAt(at)) >= 0) at++;
        String digits = text.substring(from, at);
        if (!digits.matches("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")) throw wrong();
        if (digits.matches("-?[0-9]{1,18}")) return Long.valueOf(digits);
        return Double.valueOf(digits);
    }

    private String string() {
        if (at >= text.length() || text.charAt(at) != '"') throw wrong();
        at++;
        StringBuilder out = new StringBuilder();
        while (at < text.length()) {
            char c = text.charAt(at++);
            if (c == '"') return out.toString();
            if (c < 0x20) throw wrong();
            if (c != '\\') {
                out.append(c);
                continue;
            }
            if (at >= text.length()) throw wrong();
            char e = text.charAt(at++);
            int plain = "\"\\/bfnrt".indexOf(e);
            if (plain >= 0) out.append("\"\\/\b\f\n\r\t".charAt(plain));
            else if (e == 'u' && at + 4 <= text.length()
                    && text.substring(at, at + 4).matches("[0-9a-fA-F]{4}")) {
                out.append((char) Integer.parseInt(text.substring(at, at + 4), 16));
                at += 4;
            } else throw wrong();
        }
        throw wrong();
    }
}
