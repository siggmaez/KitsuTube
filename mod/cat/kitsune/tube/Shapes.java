/*
 * KitsuTube (GPL-3.0).
 */
package cat.kitsune.tube;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

/**
 * Every Drawable.draw the app makes itself comes through here: avatars in the lists are drawn this
 * way. For now it only writes down, for "Логи", what square pictures of an avatar's size there are.
 */
public final class Shapes {

    private static final java.util.HashSet<String> kinds = new java.util.HashSet<>();

    public static void draw(Drawable drawable, Canvas canvas) {
        look(drawable);
        drawable.draw(canvas);
    }

    private static void look(Drawable drawable) {
        Context c = Watch.context;
        if (c == null || kinds.size() >= 60) return;
        Rect b = drawable.getBounds();
        float dp = c.getResources().getDisplayMetrics().density;
        int side = (int) (b.width() / dp);
        if (b.width() != b.height() || side < 18 || side > 90) return;
        String kind = drawable.getClass().getName() + " " + side + "dp own=" + drawable.getIntrinsicWidth();
        if (drawable instanceof BitmapDrawable && ((BitmapDrawable) drawable).getBitmap() != null) {
            kind += " bitmap=" + ((BitmapDrawable) drawable).getBitmap().getWidth();
        }
        if (kinds.add(kind)) android.util.Log.i("KitsuTube", "square: " + kind);
    }
}
