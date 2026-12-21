/*
 * KitsuTube (GPL-3.0).
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import java.util.ArrayList;
import java.util.List;

/**
 * The "Плагины KitsuTube" entry of the share menu: the buttons the plugins offer for what is
 * being shared. It is in the menu only while some plugin offers one.
 */
public final class ShareActivity extends Activity {

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Style.themed(base));
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        String text = getIntent().getStringExtra(Intent.EXTRA_TEXT);
        List<Plugins.Shared> actions = Plugins.shareActions();
        if (text == null || actions.isEmpty()) {
            finish();
            return;
        }
        List<String> names = new ArrayList<>();
        for (Plugins.Shared action : actions) names.add(action.label);
        final boolean[] picked = {false};
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        AlertDialog list = new AlertDialog.Builder(this, night
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle("Плагины")
                .setItems(names.toArray(new String[0]), (dialog, which) -> {
                    picked[0] = true;
                    if (!Plugins.share(this, actions.get(which), text)) finish();
                })
                .create();
        list.setOnDismissListener(dialog -> {
            if (!picked[0]) finish();
        });
        list.show();
    }
}
