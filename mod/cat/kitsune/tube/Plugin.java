/*
 * KitsuTube (GPL-3.0). What a plugin is. Extend this class, override what you
 * need, and name your class in plugin.json. Every method is called on the main
 * thread unless said otherwise.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.app.Dialog;
import android.view.View;

public abstract class Plugin {

    /** The version of this interface, written into plugin.json as "api". */
    public static final int API = 1;

    /** Once, when YouTube starts. Keep the host: it is how you reach the app. */
    public void onLoad(Host host) {
    }

    /** A YouTube screen came to the front. */
    public void onScreen(Activity activity) {
    }

    /** Another video started playing. */
    public void onVideo(String id, String title) {
    }

    /** About twice a second while a video plays, and once when it stops. */
    public void onPlayback(String id, boolean playing, long positionMs) {
    }

    /**
     * A piece of text about to be shown; return it as it is or changed. Only
     * called when plugin.json has "text": true. It may run off the main thread
     * and runs very often, so be quick.
     */
    public CharSequence onText(CharSequence text) {
        return text;
    }

    /**
     * YouTube has just shown a dialog or a bottom panel (the share panel, the player's menu and
     * so on); "root" is the whole of its window, to add views to or to search. Much of a panel
     * is filled in a moment later: use root.post or a layout listener. Since KitsuTube 0.9.22.
     */
    public void onDialog(Dialog dialog, View root) {
    }

    /**
     * Buttons for the share menu, by their names; asked once, after onLoad. When any plugin
     * has one, the share menu gets the entry "Плагины KitsuTube" that lists them.
     * Since KitsuTube 0.9.22.
     */
    public String[] shareActions() {
        return null;
    }

    /**
     * The user picked your button number "action". "text" is what was shared, usually a link.
     * "activity" is an empty screen over the app, for your own dialogs. Return false and it is
     * closed at once; return true and call activity.finish() yourself when you are done.
     */
    public boolean onShare(Activity activity, int action, String text) {
        return false;
    }

    /** The user tapped your plugin in the settings. Return false if there is nothing to show. */
    public boolean onSettings(Activity activity) {
        return false;
    }
}
