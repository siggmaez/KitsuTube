/*
 * KitsuTube (GPL-3.0). What a plugin may ask of the app.
 */
package cat.kitsune.tube;

import android.content.Context;
import android.content.SharedPreferences;

public interface Host {

    /** The application context. */
    Context context();

    /** This plugin's own settings, kept apart from the mod's and from other plugins'. */
    SharedPreferences prefs();

    void toast(String words);

    /** Written to logcat under the tag KitsuTubePlugin. */
    void log(String words);

    /** The id of the video playing now, or null. */
    String videoId();

    long positionMs();

    void seek(long positionMs);

    /** The ids of the plugins that are running, yours among them. Since KitsuTube 0.9.22. */
    String[] plugins();

    /**
     * Hands "message" to the onMessage of the plugin "id" and returns its answer; null if it
     * is not running. Since KitsuTube 0.9.22.
     */
    Object send(String id, Object message);

    void play();

    void pause();
}
