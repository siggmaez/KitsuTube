/*
 * KitsuTube (GPL-3.0).
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

/**
 * "Загрузить плагин на KitsuTube" in the "open with" and share menus of other apps. It only hands
 * the file to the plugins page, which reads it and asks before installing anything.
 */
public final class PluginActivity extends Activity {

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Intent from = getIntent();
        Uri file = Intent.ACTION_SEND.equals(from.getAction())
                ? from.getParcelableExtra(Intent.EXTRA_STREAM)
                : from.getData();
        // only what another app lends through a provider: never a path into this app's own files
        String owner = file == null || !"content".equals(file.getScheme()) ? null : file.getAuthority();
        if (owner == null || owner.startsWith(getPackageName())) {
            Toast.makeText(this, "Не получилось открыть этот файл", Toast.LENGTH_LONG).show();
        } else {
            startActivity(SettingsActivity.installPlugin(this, file));
        }
        finish();
    }
}
