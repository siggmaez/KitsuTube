/*
 * KitsuTube (GPL-3.0). The ambient light and the motion blur copy frames off the video. On some
 * phones every such copy leaves graphics memory behind, until the whole phone stops answering. So
 * the memory is watched while frames are copied; the copying stops early, and the phone is
 * remembered as one that leaks, until its owner turns one of the two on again.
 */
package cat.kitsune.tube;

import android.content.Context;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

final class Leak {

    /** Graphics memory, in KB, that playing a video does not need: a leak is under way. */
    private static final int TOO_MUCH = 800 * 1024;

    private static volatile boolean leaking, looking;
    private static long last;

    /** Asked before every copy of a frame, on the main thread. */
    static boolean stop(Context c) {
        if (leaking || Style.prefs(c).getBoolean("frames_leak", false)) return true;
        long now = SystemClock.uptimeMillis();
        if (now - last > 1000 && !looking) {
            last = now;
            looking = true;
            Context app = c.getApplicationContext();
            new Thread(() -> look(app), "kitsu-memory").start();
        }
        return false;
    }

    /** The owner asks for the light or the blur again: one more try. */
    static void forget(Context c) {
        leaking = false;
        Style.prefs(c).edit().remove("frames_leak").apply();
    }

    // asking the system takes long, the more so the more there is: not on the main thread
    private static void look(Context app) {
        try {
            Debug.MemoryInfo info = new Debug.MemoryInfo();
            Debug.getMemoryInfo(info);
            String graphics = info.getMemoryStat("summary.graphics");
            int used = graphics == null ? 0 : Integer.parseInt(graphics);
            if (used > TOO_MUCH) {
                leaking = true;
                Style.prefs(app).edit().putBoolean("frames_leak", true).apply();
                android.util.Log.w("KitsuTube", "frame copies stopped: graphics " + used / 1024 + " MB, ambient "
                        + Glow.mode(app) + ", motion " + Motion.on(app));
                new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(app,
                        "Подсветка и размытие видео выключены: они переполняли память",
                        Toast.LENGTH_LONG).show());
            }
        } finally {
            looking = false;
        }
    }
}
