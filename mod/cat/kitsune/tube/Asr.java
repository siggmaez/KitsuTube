/*
 * KitsuTube (GPL-3.0). tinyasr's calls and the text they add up to. Nothing of Android here, so that
 * it can be tried on a computer (tests/cat/kitsune/tube/AsrTest.java).
 */
package cat.kitsune.tube;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

final class Asr {

    static native long load(String model, String vad, int threads);
    static native long start(long models, String lang);
    static native byte[] push(long session, short[] pcm, int samples);
    static native byte[] finish(long session);
    static native void end(long session);
    static native void free(long models);

    private final StringBuilder done = new StringBuilder();
    private String open = "";

    /** Takes one answer of push or finish; true when the text is not what it was. */
    boolean take(byte[] answer) {
        if (answer == null) return false;
        String before = text();
        Object events = AiJson.parse(new String(answer, StandardCharsets.UTF_8));
        if (!(events instanceof List)) return false;
        for (Object one : (List<?>) events) {
            if (!(one instanceof Map)) continue;
            Map<?, ?> event = (Map<?, ?>) one;
            Object type = event.get("type");
            if ("replace".equals(type)) done.setLength(0);
            if ("commit".equals(type) || "replace".equals(type)) {
                add(done, event.get("words"));
                open = "";
            } else if ("partial".equals(type)) {
                StringBuilder now = new StringBuilder();
                add(now, event.get("open"));
                add(now, event.get("tail"));
                open = now.toString();
            }
        }
        return !before.equals(text());
    }

    private static void add(StringBuilder to, Object words) {
        if (!(words instanceof List)) return;
        for (Object one : (List<?>) words) {
            if (!(one instanceof Map)) continue;
            Object text = ((Map<?, ?>) one).get("text");
            if (!(text instanceof String) || ((String) text).isEmpty()) continue;
            String word = (String) text;
            boolean join = Boolean.TRUE.equals(((Map<?, ?>) one).get("join"));
            if (!join && to.length() > 0 && !word.startsWith("\n")
                    && to.charAt(to.length() - 1) != '\n') to.append(' ');
            to.append(word);
        }
    }

    /** Everything heard so far: the final words, then the ones that may still change. */
    String text() {
        if (open.isEmpty()) return done.toString();
        return done.length() == 0 ? open : done + " " + open;
    }
}
