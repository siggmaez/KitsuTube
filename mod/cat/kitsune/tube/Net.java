/*
 * KitsuTube (GPL-3.0). The region YouTube is told to use, and the way to it.
 *
 * The region is YouTube's own "Location" setting, written for it at start-up.
 * It changes what YouTube offers, not where the phone's traffic goes, so it does
 * not open a blocked YouTube by itself. For that there is the route:
 *
 *  - bypass: a small proxy inside the app that sends the first TLS message in
 *    two pieces, so a filter that looks for the site name does not find it;
 *  - own proxy: an HTTP proxy the user has.
 *
 * Both are handed to the app through the Java proxy properties, which Cronet
 * (YouTube's network stack) and HttpURLConnection read when they start.
 */
package cat.kitsune.tube;

import android.content.Context;
import android.content.SharedPreferences;
import android.telephony.TelephonyManager;
import android.util.Log;

import java.io.IOException;
import java.util.Arrays;
import java.util.TimeZone;

final class Net {

    static final String[] REGIONS = {"Казахстан", "США", "Германия", "Нидерланды", "Турция", "Польша",
            "Великобритания", "Япония", "Россия", "Украина", "Узбекистан", "Киргизия", "Не менять"};
    private static final String[] CODES = {"KZ", "US", "DE", "NL", "TR", "PL", "GB", "JP", "RU", "UA", "UZ", "KG", null};

    /** The numbers are what is saved, so new ones go at the end. */
    static final int DIRECT = 0, BYPASS = 1, OWN = 2, AUTO = 3, RELAY = 4;
    static final String[] ROUTES = {"Выключен", "Обход блокировки", "Свой прокси", "Авто", "Через сервер KitsuTube"};
    static final String[] ROUTE_NOTES = {"Как обычный YouTube, без обхода",
            "Защищённый DNS и разделённый первый пакет, без чужих серверов",
            "HTTP-прокси без пароля, адрес и порт",
            "Обход включается сам с российской SIM, иначе напрямую",
            "Трафик YouTube идёт через сервер KitsuTube, если без него не открывается"};
    /** The order they are offered in. */
    static final int[] ORDER = {AUTO, RELAY, DIRECT};

    private static final String[] RUSSIAN_ZONES = {"Europe/Moscow", "Europe/Kaliningrad", "Europe/Samara",
            "Europe/Volgograd", "Europe/Saratov", "Europe/Ulyanovsk", "Europe/Astrakhan", "Europe/Kirov",
            "Asia/Yekaterinburg", "Asia/Omsk", "Asia/Novosibirsk", "Asia/Barnaul", "Asia/Tomsk",
            "Asia/Novokuznetsk", "Asia/Krasnoyarsk", "Asia/Irkutsk", "Asia/Chita", "Asia/Yakutsk",
            "Asia/Vladivostok", "Asia/Magadan", "Asia/Sakhalin", "Asia/Kamchatka"};

    private Net() {
    }

    static int region(Context c) {
        return Style.pick(c, "region", REGIONS, 0);
    }

    /** The two modes that are no longer offered count as "Авто". */
    static int route(Context c) {
        int saved = Style.pick(c, "route", ROUTES, AUTO);
        // the server's route needs the confirmed Telegram account (once the service is set up)
        if (saved == RELAY && !Auth.allows(c)) return AUTO;
        return saved == BYPASS || saved == OWN ? AUTO : saved;
    }

    static String proxy(Context c) {
        return Style.prefs(c).getString("proxy", "");
    }

    /** "host:port", or null when it is not one. */
    static String[] address(String text) {
        String clean = text.trim().replaceFirst("^https?://", "").replaceFirst("/+$", "");
        int colon = clean.lastIndexOf(':');
        if (colon < 1 || clean.indexOf('@') >= 0 || clean.indexOf(' ') >= 0) return null;
        try {
            int port = Integer.parseInt(clean.substring(colon + 1));
            if (port < 1 || port > 65535) return null;
        } catch (NumberFormatException no) {
            return null;
        }
        return new String[]{clean.substring(0, colon), clean.substring(colon + 1)};
    }

    /** At start-up, before YouTube opens a connection. */
    static void start(Context c) {
        region(c, region(c));
        int route = route(c);
        Log.i("KitsuTube", "route: " + ROUTES[route] + (route == AUTO ? (inRussia(c) ? ", Russian SIM or network" : ", not Russia") : ""));
        if (route == AUTO) route = inRussia(c) ? BYPASS : DIRECT;
        // ByeDPI takes all of YouTube's traffic into its own VPN: a proxy set here would go round it
        byeDpi = ByeDpi.starts(c);
        if (byeDpi) route = DIRECT;
        Dpi.relayFallback = route == BYPASS && route(c) == AUTO && Auth.allows(c);
        Dpi.relayOnly = !byeDpi && route(c) == RELAY;
        if (route == RELAY) route = BYPASS;
        try {
            if (route == BYPASS) {
                use("127.0.0.1", String.valueOf(Dpi.listen(0)));
            } else if (route == OWN) {
                String[] own = address(proxy(c));
                if (own != null) use(own[0], own[1]);
            }
        } catch (IOException broken) {
            Log.w("KitsuTube", "bypass did not start", broken);
        }
    }

    /** By the SIM and the network; without either, by the time zone. */
    static boolean inRussia(Context c) {
        TelephonyManager phone = c.getSystemService(TelephonyManager.class);
        String sim = phone == null ? "" : String.valueOf(phone.getSimCountryIso());
        String network = phone == null ? "" : String.valueOf(phone.getNetworkCountryIso());
        if (sim.equalsIgnoreCase("ru") || network.equalsIgnoreCase("ru")) return true;
        return sim.isEmpty() && network.isEmpty()
                && Arrays.asList(RUSSIAN_ZONES).contains(TimeZone.getDefault().getID());
    }

    /** Write YouTube's own "Location" setting. */
    static void region(Context c, int which) {
        SharedPreferences youtube = c.getSharedPreferences("youtube", Context.MODE_PRIVATE);
        String code = CODES[which];
        if (code != null) {
            youtube.edit().putString("country", code).putBoolean("kitsutube_country", true).apply();
        } else if (youtube.getBoolean("kitsutube_country", false)) {
            youtube.edit().remove("country").remove("kitsutube_country").apply();
        }
    }

    /** Whether this run of the app started with ByeDPI: QUIC is then left off (see Watch.quic). */
    static volatile boolean byeDpi;

    /** The port of the local proxy, 0 while there is none. */
    static volatile int local;

    /** What Chromium's network stack (Cronet) is told the system proxy is. */
    static android.net.ProxyInfo system(android.net.ProxyInfo real) {
        return local == 0 ? real : android.net.ProxyInfo.buildDirectProxy("127.0.0.1", local);
    }

    private static void use(String host, String port) {
        if (host.equals("127.0.0.1")) local = Integer.parseInt(port);
        for (String kind : new String[]{"http", "https"}) {
            System.setProperty(kind + ".proxyHost", host);
            System.setProperty(kind + ".proxyPort", port);
        }
    }
}
