/*
 * KitsuTube (GPL-3.0). Where in a text the emoji are.
 */
package cat.kitsune.tube;

import java.util.ArrayList;
import java.util.List;

final class EmojiRuns {

    interface Shown {
        /** Whether this character is drawn as a picture without being asked to. */
        boolean picture(int codepoint);
    }

    /** Pairs of start and end; neighbours are joined. */
    static List<int[]> find(CharSequence text, Shown shown) {
        List<int[]> runs = new ArrayList<>();
        int length = text.length();
        for (int i = 0; i < length;) {
            int first = Character.codePointAt(text, i);
            int end = i + Character.charCount(first);
            int next = end < length ? Character.codePointAt(text, end) : 0;
            boolean emoji = first < 0xA9
                    // a digit is an emoji only as a key cap
                    ? (first == '#' || first == '*' || first >= '0' && first <= '9')
                            && (next == 0x20E3 || next == 0xFE0F && end + 1 < length && text.charAt(end + 1) == 0x20E3)
                    : next != 0xFE0E && (next == 0xFE0F || shown.picture(first));
            if (!emoji) {
                i = end;
                continue;
            }
            while (end < length) {
                int c = Character.codePointAt(text, end);
                if (c == 0xFE0F || c == 0x20E3 || c >= 0x1F3FB && c <= 0x1F3FF || c >= 0xE0020 && c <= 0xE007F) {
                    end += Character.charCount(c);
                } else if (c == 0x200D && end + 1 < length) {
                    end += 1 + Character.charCount(Character.codePointAt(text, end + 1));
                } else {
                    break;
                }
            }
            int[] last = runs.isEmpty() ? null : runs.get(runs.size() - 1);
            if (last != null && last[1] == i) last[1] = end;
            else runs.add(new int[] {i, end});
            i = end;
        }
        return runs;
    }
}
