/*
 * KitsuTube (GPL-3.0). The ambient light and the motion blur copy frames off the video. On some
 * phones every such copy leaves graphics memory behind, until the whole phone stops answering. So
 * the memory is watched while frames are copied, and the copying stops before it can do that.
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
    private static final int TOO_MUCH = 1200 * 1024;

    private static volatile boolean leaking, looking;
    private static long last;

    /** Asked before every copy of a frame, on the main thread. */
    static boolean stop(Context c) {
        if (leaking) return true;
        long now = SystemClock.uptimeMillis();
        if (now - last > 2000 && !looking) {
            last = now;
            looking = true;
            Context app = c.getApplicationContext();
            new Thread(() -> look(app), "kitsu-memory").start();
        }
        return false;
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
