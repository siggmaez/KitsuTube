/*
 * KitsuTube (GPL-3.0). The demo of "Kitsu AI" while the model is being trained: a few phrases with
 * the answers written out as the model would give them. They go through the same check and the same
 * applying as the model's would. No Android here.
 */
package cat.kitsune.tube;

import java.util.Locale;

final class AiDemo {

    static final String UNKNOWN = "{\"clarify\":\"Это демо: пока понимаю только фразы-примеры. Нажмите на одну из них.\"}";

    /** A phrase and the model's JSON for it. */
    static final String[][] SCRIPT = {
            {"вырубай шортсы и включи снег", changes("no_shorts", "true", "snow", "true")},
            {"сделай тёмную тему", changes("theme", "\"dark\"")},
            {"стиль жидкое стекло", changes("style", "\"liquid_glass\"")},
            {"фиолетовый акцент", changes("accent", "\"purple\"")},
            {"снега побольше", changes("snow", "true", "snow_amount", "200")},
            {"включи размытие интерфейса", changes("motion_blur", "true")},
            {"волна погуще и повыше", changes("wave", "true", "wave_length", "\"dense\"", "wave_high", "\"high\"")},
            {"аватарки вспышкой и пусть крутятся", changes("avatar_shape", "\"burst\"", "avatar_spin", "true")},
            {"убери лайки и просмотры", changes("hide_likes", "true", "hide_views", "true")},
            {"включи котика", changes("cat", "true")},
            {"включи спонсорблок", changes("sponsor", "true")},
            {"сделай красиво", "{\"clarify\":\"Что поменять: стиль, цвет или тему?\"}"},
            {"закажи пиццу", "{\"none\":true}"},
    };

    private AiDemo() {
    }

    private static String changes(String... pairs) {
        StringBuilder out = new StringBuilder("{\"changes\":[");
        for (int i = 0; i < pairs.length; i += 2) {
            if (i > 0) out.append(',');
            out.append("{\"key\":\"").append(pairs[i]).append("\",\"value\":").append(pairs[i + 1]).append('}');
        }
        return out.append("]}").toString();
    }

    /** As a person may type it: any case, е for ё, punctuation and extra spaces. */
    private static String plain(String phrase) {
        return phrase.toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("[^a-zа-я0-9]+", " ").trim();
    }

    static String reply(String phrase) {
        String said = plain(phrase);
        for (String[] one : SCRIPT) if (plain(one[0]).equals(said)) return one[1];
        return UNKNOWN;
    }
}
