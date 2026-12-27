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
 * "Загрузить плагин на KitsuTube" (and, as StyleActivity, "Добавить стиль в KitsuTube") in the "open
 * with" and share menus of other apps. It only hands the file to the page it belongs to, which reads
 * it and asks before doing anything.
 */
public class PluginActivity extends Activity {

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
            // both entries take any unnamed file, so the file itself says which it is
            try {
                startActivity(style(file) ? SettingsActivity.installStyle(this, file)
                        : SettingsActivity.installPlugin(this, file));
            } catch (SecurityException notLent) {
                // the other app named the file without letting it be read
                Toast.makeText(this, "Не получилось открыть этот файл", Toast.LENGTH_LONG).show();
            }
        }
        finish();
    }

    /** A style is JSON text; a plugin is not. */
    private boolean style(Uri file) {
        try (java.io.InputStream in = getContentResolver().openInputStream(file)) {
            for (int i = 0; in != null && i < 64; i++) {
                int b = in.read();
                if (b == '{') return true;
                if (b != ' ' && b != '\n' && b != '\r' && b != '\t' && b != 0xEF && b != 0xBB && b != 0xBF) break;
            }
        } catch (java.io.IOException | RuntimeException unreadable) {
            // the plugins page says so itself
        }
        return false;
    }
}
