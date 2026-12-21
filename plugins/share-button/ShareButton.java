package example;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;
import cat.kitsune.tube.Host;
import cat.kitsune.tube.Plugin;

/**
 * An example of the UI hooks: a button in the share menu that copies the link without its
 * tracking tail, an item with a page in the settings, a tab in the bottom panel.
 */
public final class ShareButton extends Plugin {
    private Host host;
    private String last = "пока ничего";

    @Override
    public void onLoad(Host host) {
        this.host = host;
    }

    @Override
    public String[] shareActions() {
        return new String[] {"Скопировать чистую ссылку"};
    }

    @Override
    public boolean onShare(Activity activity, int action, String text) {
        last = text.replaceAll("[?&](si|feature|pp)=[^&\\s]*", "");
        ClipboardManager board = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        board.setPrimaryClip(ClipData.newPlainText("link", last));
        host.toast("Скопировано: " + last);
        return false;
    }

    @Override
    public String[] menuItems() {
        return new String[] {"Чистые ссылки"};
    }

    @Override
    public void onMenu(Activity activity, int item, LinearLayout page) {
        TextView words = new TextView(activity);
        words.setText("Последняя ссылка: " + last);
        words.setTextSize(16);
        words.setPadding(32, 32, 32, 32);
        page.addView(words);
    }

    @Override
    public String[] tabs() {
        return new String[] {"Ссылка"};
    }

    @Override
    public void onTab(Activity activity, int tab) {
        new AlertDialog.Builder(activity).setTitle("Последняя ссылка").setMessage(last)
                .setPositiveButton("Ок", null).show();
    }

    /** Another plugin may ask for the last link: host.send("share-button", "last"). */
    @Override
    public Object onMessage(String from, Object message) {
        return "last".equals(message) ? last : null;
    }
}
