/*
 * KitsuTube (GPL-3.0). What the app wrote to the system log, for the "Логи" page: the mod's own lines
 * and every warning or error of YouTube itself. An app can read only its own lines, nothing of others.
 */
package cat.kitsune.tube;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayDeque;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Journal {

    private static final int LINES = 300, WIDTH = 320;
    private static final Pattern LINE = Pattern.compile("^\\d\\d-\\d\\d (\\d\\d:\\d\\d:\\d\\d)\\.\\d+ ([VDIWEF])/(\\S+?)\\s*\\(\\s*\\d+\\): (.*)$");

    private Journal() {
    }

    /** The last lines: all warnings and errors, and the mod's own notes of any level. */
    static String app() {
        ArrayDeque<String> kept = new ArrayDeque<>();
        Process process = null;
        try {
            process = new ProcessBuilder("logcat", "-d", "-v", "time", "-t", "4000").redirectErrorStream(true).start();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(process.getInputStream(), "UTF-8"))) {
                for (String raw; (raw = in.readLine()) != null; ) {
                    Matcher m = LINE.matcher(raw);
                    if (!m.matches()) continue;
                    String level = m.group(2), tag = m.group(3);
                    boolean ours = tag.startsWith("KitsuTube");
                    if (!ours && !level.equals("W") && !level.equals("E") && !level.equals("F")) continue;
                    String message = m.group(4);
                    if (message.length() > WIDTH) message = message.substring(0, WIDTH) + "…";
                    kept.addLast(m.group(1) + " " + level + " " + tag + ": " + message);
                    while (kept.size() > LINES) kept.removeFirst();
                }
            }
        } catch (Exception broken) {
            return "Системный журнал недоступен: " + broken;
        } finally {
            if (process != null) process.destroy();
        }
        return kept.isEmpty() ? "Пока ничего" : String.join("\n", kept);
    }
}
