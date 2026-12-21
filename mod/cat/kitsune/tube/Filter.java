/*
 * KitsuTube (GPL-3.0).
 */
package cat.kitsune.tube;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Hides videos by their age and by hashtags or words, through the keyword filter of the base
 * patches: an age is told by the words under a video ("3 года назад"), so those are the keywords.
 */
final class Filter {

    static final String[] AGES = {"Показывать все", "Не старше недели", "Не старше месяца", "Не старше года"};

    private static final String[] YEARS = {"год назад", "года назад", "лет назад", "year ago", "years ago"};
    private static final String[] MONTHS = {"месяц назад", "месяца назад", "месяцев назад", "month ago", "months ago"};
    private static final String[] WEEKS = {"неделю назад", "недели назад", "недель назад", "week ago", "weeks ago"};

    static int age(Context c) {
        return Style.prefs(c).getInt("filter_age", 0);
    }

    static String words(Context c) {
        return Style.prefs(c).getString("filter_words", "");
    }

    static void set(Context c, int age, String words) {
        Style.prefs(c).edit().putInt("filter_age", age).putString("filter_words", words).apply();
        StringBuilder all = new StringBuilder();
        for (String line : words.split("\n")) add(all, line.trim());
        // each choice hides its own words and those of everything older
        if (age == 1) for (String word : WEEKS) add(all, word);
        if (age == 1 || age == 2) for (String word : MONTHS) add(all, word);
        if (age != 0) for (String word : YEARS) add(all, word);
        boolean on = all.length() > 0;
        SharedPreferences.Editor morphe = c.getSharedPreferences("morphe_prefs", Context.MODE_PRIVATE).edit();
        morphe.putString("morphe_hide_keyword_content_phrases", all.toString())
                .putBoolean("morphe_hide_keyword_content_home", on)
                .putBoolean("morphe_hide_keyword_content_subscriptions", on)
                .putBoolean("morphe_hide_keyword_content_search", on)
                .apply();
    }

    private static void add(StringBuilder all, String word) {
        if (word.isEmpty()) return;
        if (all.length() > 0) all.append('\n');
        all.append(word);
    }
}
