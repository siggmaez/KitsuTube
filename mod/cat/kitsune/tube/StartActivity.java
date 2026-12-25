/*
 * KitsuTube (GPL-3.0). The launcher: MicroG first, then YouTube.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.io.OutputStream;

/**
 * Runs in a process of its own, so that nothing in YouTube's start-up can end it
 * while MicroG is still missing. The MicroG apk travels inside KitsuTube.
 */
public final class StartActivity extends Activity {

    private static final String MICROG = "app.revanced.android.gms";
    private static final String ASSET = "kitsutube/microg.apk";
    private static final String STATUS = "cat.kitsune.tube.INSTALL_STATUS";
    private static final String RELEASES = "https://github.com/MorpheApp/MicroG-RE/releases";

    private TextView state;
    private Button button;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Style.themed(base));
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (installed()) {
            proceed();
            return;
        }
        if (getActionBar() != null) getActionBar().hide();
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        column.setPadding(px(28), px(28), px(28), px(28));
        column.setBackground(new Style.Page(this, Style.get(this)));
        column.addView(text("Нужен MicroG", 26, true));
        column.addView(text("Без него YouTube не запустится и в аккаунт не войти. MicroG уже внутри "
                + "KitsuTube — осталось подтвердить установку.", 15, false));
        state = text("", 14, false);
        column.addView(state);
        button = new Button(this);
        button.setText(arm64() ? "Установить MicroG" : "Скачать MicroG");
        button.setOnClickListener(v -> {
            if (arm64()) install();
            else startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES)));
        });
        column.addView(button);
        setContentView(column);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (button != null && installed()) proceed();
    }

    private boolean installed() {
        try {
            getPackageManager().getPackageInfo(MICROG, 0);
            return true;
        } catch (PackageManager.NameNotFoundException missing) {
            return false;
        }
    }

    private static boolean arm64() {
        return "arm64-v8a".equals(Build.SUPPORTED_ABIS[0]);
    }

    /** Opens YouTube the way its own launcher icon did. */
    private void proceed() {
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(this, "com.google.android.apps.youtube.app.watchwhile.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        finish();
    }

    private void install() {
        button.setEnabled(false);
        state.setText("Подготовка…");
        new Thread(() -> {
            try {
                PackageInstaller installer = getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams params =
                        new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(MICROG);
                int id = installer.createSession(params);
                try (PackageInstaller.Session session = installer.openSession(id)) {
                    try (InputStream in = getAssets().open(ASSET);
                         OutputStream out = session.openWrite("microg.apk", 0, -1)) {
                        in.transferTo(out);
                        session.fsync(out);
                    }
                    Intent back = new Intent(this, StartActivity.class).setAction(STATUS)
                            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    session.commit(PendingIntent.getActivity(this, id, back,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE).getIntentSender());
                }
                runOnUiThread(() -> state.setText(""));
            } catch (Exception failed) {
                runOnUiThread(() -> failed(failed.getMessage()));
            }
        }).start();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!STATUS.equals(intent.getAction())) return;
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
            button.setEnabled(true);
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            proceed();
        } else {
            failed(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        }
    }

    private void failed(String why) {
        button.setEnabled(true);
        state.setText("Не установилось" + (why == null ? "" : ": " + why));
    }

    private TextView text(String words, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(words);
        view.setTextSize(size);
        view.setTextColor(Style.ink(this));
        view.setTypeface(Style.font(this, bold));
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, px(8), 0, px(12));
        return view;
    }

    private int px(float dp) {
        return Math.round(Style.dp(this, dp));
    }
}
