/*
 * KitsuTube (GPL-3.0).
 */
package cat.kitsune.tube;

import android.app.Dialog;

/** YouTube shows its dialogs and bottom panels through here, so that plugins can see them. */
public final class Ui {

    public static void show(Dialog dialog) {
        dialog.show();
        if (dialog.getWindow() != null) {
            Typing.attach(dialog.getWindow().getDecorView());
            Streak.attach(dialog.getWindow().getDecorView());
            Snow.attach(dialog.getWindow().getDecorView(), false);
        }
        Plugins.dialog(dialog);
    }
}
