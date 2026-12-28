/*
 * KitsuTube (GPL-3.0). The line Kitsu greets with, on its button and over an empty chat.
 */
package cat.kitsune.tube;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

final class Greetings {

    static String pick() {
        LocalDateTime now = LocalDateTime.now();
        int month = now.getMonthValue(), day = now.getDayOfMonth(), hour = now.getHour();
        List<String> lines = new ArrayList<>();
        lines.add(hour < 5 ? Ai.t("Не спится?", "Can't sleep?")
                : hour < 12 ? Ai.t("Доброе утро", "Good morning")
                : hour < 18 ? Ai.t("Добрый день", "Good afternoon")
                : Ai.t("Добрый вечер", "Good evening"));
        if (month == 12 || month <= 2) lines.add(Ai.t("Пусть идёт снег", "Let it snow"));
        if (month == 12 && day >= 20) lines.add(Ai.t("С наступающим!", "Happy holidays!"));
        if (month == 1 && day <= 10) lines.add(Ai.t("С Новым годом!", "Happy New Year!"));
        lines.add(Ai.t("Чем могу помочь?", "How can I help?"));
        lines.add(Ai.t("Что поменяем сегодня?", "What shall we change today?"));
        lines.add(Ai.t("Кицу на связи", "Kitsu is here"));
        return lines.get(new Random().nextInt(lines.size()));
    }
}
