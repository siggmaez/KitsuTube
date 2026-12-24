/*
 * KitsuTube (GPL-3.0). A dialog of the mod's own screens in the Material 3 look.
 */
package cat.kitsune.tube;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.widget.Button;

final class Sheet extends AlertDialog.Builder {

    Sheet(Context context) {
        super(context, Style.night(context) ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert);
    }

    @Override
    public AlertDialog show() {
        AlertDialog dialog = super.show();
        Context c = dialog.getContext();
        float unit = c.getResources().getDisplayMetrics().density;
        GradientDrawable plate = new GradientDrawable();
        boolean night = Style.night(c);
        plate.setColor(night ? Style.amoled(c) ? 0xFF121212 : 0xFF2B2930 : 0xFFF3EDF7);
        plate.setCornerRadius(28 * unit);
        int margin = Math.round(24 * unit);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new InsetDrawable(plate, margin, 0, margin, 0));
        }
        for (int which : new int[] {AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE,
                AlertDialog.BUTTON_NEUTRAL}) {
            Button button = dialog.getButton(which);
            if (button == null) continue;
            button.setTextColor(Style.accent(c) | 0xFF000000);
            button.setAllCaps(false);
        }
        return dialog;
    }
}
