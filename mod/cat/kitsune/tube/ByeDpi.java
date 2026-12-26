/*
 * KitsuTube (GPL-3.0). "ByeDPI" as the app sees it: the settings, the orders sent to the service
 * (which lives in a process of its own, ":byedpi") and what that service last wrote down.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.VpnService;
import android.os.Looper;
import android.os.Handler;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.telephony.TelephonyManager;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Properties;

final class ByeDpi {

    private ByeDpi() {
    }

    /** A build without the native parts, or a phone of another kind, cannot do it. */
    static boolean supported(Context c) {
        return new File(c.getApplicationInfo().nativeLibraryDir, "libbyedpi.so").exists();
    }

    static boolean on(Context c) {
        return Style.prefs(c).getBoolean("byedpi_on", false);
    }

    static boolean autostart(Context c) {
        return Style.prefs(c).getBoolean("byedpi_auto_start", true);
    }

    static boolean manual(Context c) {
        return Style.prefs(c).getBoolean("byedpi_manual", false);
    }

    /** The preset of the manual mode; "custom" for the user's own options. */
    static String preset(Context c) {
        return Style.prefs(c).getString("byedpi_preset", ByeDpiPlan.PRESETS[0].id);
    }

    static String custom(Context c) {
        return Style.prefs(c).getString("byedpi_custom", "");
    }

    /**
     * Whether YouTube is about to go through ByeDPI. Asked at start-up: the other ways then stay off.
     * VpnService.prepare() takes the place of another VPN that is running, so that is looked at first.
     */
    static boolean starts(Context c) {
        return on(c) && autostart(c) && supported(c) && (up(c) || !otherVpn(c)) && VpnService.prepare(c) == null;
    }

    /** Whether our own VPN is up, as far as its service has said. */
    static boolean up(Context c) {
        String state = status(c).getProperty("state", "off");
        return state.equals("working") || state.equals("starting") || state.equals("searching");
    }

    /** A VPN that is not ours; only meaningful while ours is not up. */
    static boolean otherVpn(Context c) {
        ConnectivityManager net = c.getSystemService(ConnectivityManager.class);
        if (net == null) return false;
        for (Network one : net.getAllNetworks()) {
            NetworkCapabilities what = net.getNetworkCapabilities(one);
            if (what != null && what.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
        }
        return false;
    }

    /** Whether the service's process is alive (what it wrote may be older than the process). */
    static boolean running(Context c) {
        ActivityManager apps = c.getSystemService(ActivityManager.class);
        List<ActivityManager.RunningAppProcessInfo> all = apps == null ? null : apps.getRunningAppProcesses();
        if (all == null) return false;
        for (ActivityManager.RunningAppProcessInfo one : all) {
            if (one.processName.endsWith(":byedpi")) return true;
        }
        return false;
    }

    static void send(Context c, String action) {
        Intent order = new Intent(c, ByeDpiService.class).setAction(action)
                .putExtra("manual", manual(c)).putExtra("preset", preset(c)).putExtra("custom", custom(c));
        try {
            c.startService(order);
        } catch (RuntimeException notNow) {
            // the app is in the background: the next time it is opened will do
            Log.w("KitsuTube", "byedpi: " + action + " not sent", notNow);
        }
    }

    static File folder(Context c) {
        File folder = new File(c.getFilesDir(), "byedpi");
        folder.mkdirs();
        return folder;
    }

    /** state, preset, detail, wifi, mobile, at. */
    static Properties status(Context c) {
        Properties out = new Properties();
        try (Reader in = new InputStreamReader(new FileInputStream(new File(folder(c), "status")),
                StandardCharsets.UTF_8)) {
            out.load(in);
        } catch (IOException none) {
            // nothing has run yet
        }
        String state = out.getProperty("state", "off");
        if ((state.equals("working") || state.equals("starting") || state.equals("searching")) && !running(c)) {
            out.setProperty("state", "off");
        }
        return out;
    }

    static String log(Context c) {
        try {
            return new String(Files.readAllBytes(new File(folder(c), "log.txt").toPath()), StandardCharsets.UTF_8).trim();
        } catch (IOException none) {
            return "";
        }
    }

    /** Everything needed to see why it does or does not work, to be copied and sent. */
    static String report(Context c) {
        Properties status = status(c);
        StringBuilder out = new StringBuilder("Отчёт ByeDPI · KitsuTube ").append(Updates.VERSION)
                .append("\nТелефон: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(", Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT)
                .append("), ").append(String.join("/", Build.SUPPORTED_ABIS))
                .append("\nБиблиотеки: ").append(supported(c) ? "есть" : "НЕТ")
                .append(", разрешение VPN: ");
        // only asked while no other VPN runs: asking takes its place
        if (up(c) || !otherVpn(c)) out.append(VpnService.prepare(c) == null ? "дано" : "не дано");
        else out.append("не проверялось, работает другой VPN");
        out.append("\nВключён: ").append(on(c) ? "да" : "нет").append(", автозапуск: ")
                .append(autostart(c) ? "да" : "нет").append(", режим: ").append(manual(c) ? "вручную, "
                + (preset(c).equals("custom") ? "свои параметры" : ByeDpiPlan.preset(preset(c)).name) : "авто")
                .append("\nСостояние: ").append(status.getProperty("state", "off"))
                .append(", стратегия: ").append(status.getProperty("preset", "-"))
                .append(", служба: ").append(running(c) ? "жива" : "нет")
                .append("\n").append(status.getProperty("detail", ""))
                .append("\nНайдено: Wi-Fi «").append(status.getProperty("wifi", ""))
                .append("», мобильная «").append(status.getProperty("mobile", "")).append('»');
        TelephonyManager phone = c.getSystemService(TelephonyManager.class);
        if (phone != null) {
            out.append("\nSIM: ").append(phone.getSimCountryIso()).append(", сеть: ")
                    .append(phone.getNetworkCountryIso()).append(' ').append(phone.getNetworkOperatorName());
        }
        ConnectivityManager net = c.getSystemService(ConnectivityManager.class);
        out.append("\nПодключение:");
        for (Network one : net.getAllNetworks()) {
            NetworkCapabilities what = net.getNetworkCapabilities(one);
            if (what == null) continue;
            if (what.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                out.append(" [VPN]");
                continue;
            }
            out.append(what.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? " [Wi-Fi"
                    : what.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? " [мобильная" : " [другая");
            LinkProperties links = net.getLinkProperties(one);
            if (links != null && links.isPrivateDnsActive()) out.append(", частный DNS");
            out.append(what.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ? "]" : ", без интернета]");
        }
        PowerManager power = c.getSystemService(PowerManager.class);
        out.append("\nЭкономия батареи: ").append(power != null && power.isPowerSaveMode() ? "да" : "нет");
        out.append("\nQUIC в этом запуске: ")
                .append(Net.byeDpi ? "выключен" : "включён (перезапустите YouTube)");
        String log = log(c);
        return out.append("\n\nЛог\n").append(log.isEmpty() ? "пока пусто" : log).toString();
    }

    private static Activity front;
    private static boolean waiting;

    /**
     * The server's way has been shut for a minute: over to ByeDPI, saying so and what is left to do.
     * Without the VPN permission only the person can go on, so the window leads to it.
     */
    private static void fallBack() {
        Activity a = front;
        if (a == null || a.isFinishing()) return;
        waiting = false;
        // another VPN carries the traffic then, and ByeDPI would take its place
        if (!supported(a) || Net.byeDpi || otherVpn(a)) return;
        ConnectivityManager net = a.getSystemService(ConnectivityManager.class);
        Network now = net == null ? null : net.getActiveNetwork();
        NetworkCapabilities what = now == null ? null : net.getNetworkCapabilities(now);
        if (what == null || !what.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            Dpi.notStuck();
            return;
        }
        String after = "\n• Подождите около минуты, пока подберётся стратегия.\n"
                + "• Если видео всё равно не играют: настройки мода → Регион и доступ → ByeDPI → "
                + "«Проверить заново», потом «Показать отчёт».";
        Sheet sheet = new Sheet(a);
        if (VpnService.prepare(a) == null) {
            Style.prefs(a).edit().putBoolean("byedpi_on", true).putBoolean("byedpi_auto_start", true).apply();
            send(a, ByeDpiService.START);
            sheet.setTitle("Переключено на ByeDPI")
                    .setMessage("Сервер KitsuTube не отвечает уже минуту. Что сделать:\n\n"
                            + "• Нажмите «Перезапустить»." + after)
                    .setPositiveButton("Перезапустить", (d, w) -> {
                        Intent start = a.getPackageManager().getLaunchIntentForPackage(a.getPackageName());
                        a.startActivity(Intent.makeRestartActivityTask(start.getComponent()));
                        android.os.Process.killProcess(android.os.Process.myPid());
                    });
        } else {
            sheet.setTitle("Переключаемся на ByeDPI")
                    .setMessage("Сервер KitsuTube не отвечает уже минуту. Что сделать:\n\n"
                            + "• Нажмите «Разрешить VPN» и согласитесь в окне Android. Это VPN внутри "
                            + "телефона, только для YouTube.\n• Нажмите «Перезапустить»." + after)
                    .setPositiveButton("Разрешить VPN", (d, w) -> a.startActivity(SettingsActivity.allowByeDpi(a)));
        }
        sheet.setNegativeButton("Позже", null).show();
    }

    /** Start and pause with the app's own screens. */
    static void install(Application app) {
        Handler main = new Handler(Looper.getMainLooper());
        Dpi.stuck = () -> main.post(() -> {
            waiting = true;
            fallBack();
        });
        if (on(app) && !autostart(app)) Style.prefs(app).edit().putBoolean("byedpi_on", false).apply();
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            private int shown;

            @Override
            public void onActivityStarted(Activity a) {
                if (shown++ != 0 || !supported(a)) return;
                if (on(a)) send(a, ByeDpiService.START);
                else if (up(a)) send(a, ByeDpiService.STOP);
            }

            @Override
            public void onActivityStopped(Activity a) {
                if (--shown == 0 && !a.isChangingConfigurations() && on(a) && running(a)) {
                    send(a, ByeDpiService.HIDDEN);
                }
            }

            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override
            public void onActivityResumed(Activity a) {
                front = a;
                if (waiting) fallBack();
            }

            @Override
            public void onActivityPaused(Activity a) {
                if (front == a) front = null;
            }

            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
    }
}
