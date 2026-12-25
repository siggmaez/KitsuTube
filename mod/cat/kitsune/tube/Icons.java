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

    static final String[] NAMES = {"KitsuTube", "Mittens", "Windows", "KitsuCraft", "Схема", "Радуга", "Неон",
            "Vice City", "Алмаз", "Граффити", "Новый год", "ClaudeTube"};
    // the manifest's names (tooling/Layer.java): the first is the start itself, the rest are its aliases
    private static final String[] STARTS = {"StartActivity", "MittensActivity", "WindowsActivity",
            "KitsuCraftActivity", "SchemaActivity", "RainbowActivity", "NeonActivity",
            "ViceCityActivity", "DiamondActivity", "GraffitiActivity", "NewYearActivity", "ClaudeTubeActivity"};

    private static ComponentName start(Context c, int icon) {
        return new ComponentName(c.getPackageName(), "cat.kitsune.tube." + STARTS[icon]);
    }

    static int chosen(Context c) {
        for (int i = 1; i < STARTS.length; i++) {
            if (c.getPackageManager().getComponentEnabledSetting(start(c, i))
                    == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return i;
        }
        return 0;
    }

    /** The new one is turned on before the old one goes, so there is never none. */
    static void choose(Context c, int icon) {
        set(c, icon, PackageManager.COMPONENT_ENABLED_STATE_ENABLED);
        for (int i = 0; i < STARTS.length; i++) {
            if (i != icon) set(c, i, PackageManager.COMPONENT_ENABLED_STATE_DISABLED);
        }
    }

    private static void set(Context c, int icon, int state) {
        c.getPackageManager().setComponentEnabledSetting(start(c, icon), state, PackageManager.DONT_KILL_APP);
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
