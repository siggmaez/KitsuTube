/*
 * KitsuTube (GPL-3.0). Which of the icons the phone shows for the app.
 */
package cat.kitsune.tube;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;

final class Icons {

    static final String[] NAMES = {"KitsuTube", "Mittens"};
    private static final Class<?>[] STARTS = {StartActivity.class, MittensActivity.class};

    private static ComponentName start(Context c, int icon) {
        return new ComponentName(c, STARTS[icon]);
    }

    static int chosen(Context c) {
        return c.getPackageManager().getComponentEnabledSetting(start(c, 1))
                == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ? 1 : 0;
    }

    /** The new one is turned on before the old one goes, so there is never none. */
    static void choose(Context c, int icon) {
        for (int i : new int[] {icon, 1 - icon}) {
            c.getPackageManager().setComponentEnabledSetting(start(c, i),
                    i == icon ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                            : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        }
    }

    static Bitmap picture(Context c, int icon, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        try {
            Drawable drawn = c.getPackageManager()
                    .getActivityInfo(start(c, icon), PackageManager.MATCH_DISABLED_COMPONENTS)
                    .loadIcon(c.getPackageManager());
            drawn.setBounds(0, 0, size, size);
            drawn.draw(new Canvas(out));
        } catch (PackageManager.NameNotFoundException missing) {
            android.util.Log.w("KitsuTube", "icon: " + missing);
        }
        return out;
    }
}
