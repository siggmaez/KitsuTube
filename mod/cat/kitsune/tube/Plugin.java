/*
 * KitsuTube (GPL-3.0). What a plugin is. Extend this class, override what you
 * need, and name your class in plugin.json. Every method is called on the main
 * thread unless said otherwise.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.app.Dialog;
import android.view.View;
import android.widget.LinearLayout;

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

    /** Once, after every plugin has had its onLoad: now the others can be written to. Since 0.9.22. */
    public void onReady() {
    }

    /**
     * Your own items in the menu of the mod's settings, by their names; asked once, after
     * onReady. Each opens a page of yours. Since KitsuTube 0.9.22.
     */
    public String[] menuItems() {
        return null;
    }

    /** Fill the page of your item number "item": "page" is empty and goes down. Since 0.9.22. */
    public void onMenu(Activity activity, int item, LinearLayout page) {
    }

    /**
     * Your own tabs in YouTube's bottom panel, by their names; asked once, after onReady.
     * There is room for two from all plugins together. Since KitsuTube 0.9.22.
     */
    public String[] tabs() {
        return null;
    }

    /** Your tab number "tab" was tapped; show a dialog or a screen of yours. Since 0.9.22. */
    public void onTab(Activity activity, int tab) {
    }

    /**
     * Another plugin, "from", sent this with host.send; what you return is its answer. It runs
     * on the thread of the sender. Pass only Android's and Java's own classes (a String, a
     * Bundle, a Map): each plugin has its own loader. Since KitsuTube 0.9.22.
     */
    public Object onMessage(String from, Object message) {
        return null;
    }

    /** The user tapped your plugin in the settings. Return false if there is nothing to show. */
    public boolean onSettings(Activity activity) {
        return false;
    }
}
