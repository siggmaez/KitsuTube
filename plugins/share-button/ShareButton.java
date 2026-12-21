package example;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import cat.kitsune.tube.Host;
import cat.kitsune.tube.Plugin;

/** An example of a button in the share menu: copies the link without its tracking tail. */
public final class ShareButton extends Plugin {
    private Host host;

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
        String clean = text.replaceAll("[?&](si|feature|pp)=[^&\\s]*", "");
        ClipboardManager board = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        board.setPrimaryClip(ClipData.newPlainText("link", clean));
        host.toast("Скопировано: " + clean);
        return false;
    }
}
