/*
 * KitsuTube (GPL-3.0). The line Kitsu greets with, on its button and over an empty chat.
 * It follows the hour first, then the weather and the time of year.
 */
package cat.kitsune.tube;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

final class Greetings {

    /** @param sky a line about the weather, or null. */
    static String pick(String sky) {
        LocalDateTime now = LocalDateTime.now();
        int month = now.getMonthValue(), day = now.getDayOfMonth(), hour = now.getHour();
        DayOfWeek week = now.getDayOfWeek();
        List<String> lines = new ArrayList<>();
        if (hour < 5) {
            add(lines, "Ночная сова?", "Night owl?");
            add(lines, "Засиделись до ночи?", "Burning the midnight oil?");
            add(lines, "Не спится?", "Can't sleep?");
            add(lines, "Тихая ночь для настроек", "A quiet night for settings");
        } else if (hour < 8) {
            add(lines, "Ранняя пташка!", "Early bird!");
            add(lines, "Вы сегодня рано", "You're up early");
            add(lines, "С первыми лучами", "Up with the sun");
        } else if (hour < 12) {
            add(lines, "Доброе утро", "Good morning");
            add(lines, "Утро начинается с Кицу", "Morning starts with Kitsu");
            add(lines, "Кофе уже был?", "Had your coffee yet?");
        } else if (hour < 17) {
            add(lines, "Добрый день", "Good afternoon");
            add(lines, "Как проходит день?", "How is your day going?");
            add(lines, "Перерыв на видео?", "A video break?");
        } else if (hour < 23) {
            add(lines, "Добрый вечер", "Good evening");
            add(lines, "Как прошёл день?", "How was your day?");
            add(lines, "Вечер для хорошего видео", "An evening for a good video");
        } else {
            add(lines, "Уже поздно, а вы всё тут", "It's late and you're still here");
            add(lines, "Ещё одно видео и спать?", "One more video, then bed?");
            add(lines, "Засиделись допоздна?", "Up late?");
        }
        if (week == DayOfWeek.FRIDAY && hour >= 17) add(lines, "Наконец-то пятница", "Friday at last");
        if ((week == DayOfWeek.SATURDAY || week == DayOfWeek.SUNDAY) && hour >= 8 && hour < 23) {
            add(lines, "Хороших выходных", "Enjoy your weekend");
        }
        if (month == 12 && day >= 20) add(lines, "С наступающим!", "Happy holidays!");
        if (month == 1 && day <= 10) add(lines, "С Новым годом!", "Happy New Year!");
        if (sky != null) lines.addAll(Arrays.asList(sky, sky)); // twice: when it is known, it is news
        else if (month == 12 || month <= 2) add(lines, "Пусть идёт снег", "Let it snow");
        return lines.get(new Random().nextInt(lines.size()));
    }

    private static void add(List<String> lines, String russian, String english) {
        lines.add(Ai.t(russian, english));
    }
}
