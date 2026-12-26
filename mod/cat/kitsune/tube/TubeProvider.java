/*
 * KitsuTube (GPL-3.0).
 */
package cat.kitsune.tube;

import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;

/** Answers nothing: it is only how the mod gets to run at start-up. */
public final class TubeProvider extends ContentProvider {

    @Override
    public boolean onCreate() {
        Context context = getContext();
        sendDownloadsHere(context);
        quietDefaults(context);
        rememberQuality(context);
        Watch.context = context.getApplicationContext();
        Skin.load(context);
        Net.start(context);
        ByeDpi.install((Application) context.getApplicationContext());
        Plugins.start(context);
        Extras.install((Application) context.getApplicationContext());
        return true;
    }

    /** Once: the quality picked in the player is kept for the next videos. It can be turned off. */
    private static void rememberQuality(Context context) {
        SharedPreferences own = context.getSharedPreferences("kitsutube", Context.MODE_PRIVATE);
        if (own.getBoolean("seeded_quality", false)) return;
        context.getSharedPreferences("morphe_prefs", Context.MODE_PRIVATE).edit()
                .putBoolean("morphe_remember_video_quality_last_selected", true)
                .putBoolean("morphe_remember_shorts_quality_last_selected", true)
                .apply();
        own.edit().putBoolean("seeded_quality", true).apply();
    }

    /**
     * Once, on first start: the player's Download button opens KitsuTube's own
     * quality list, through the "external downloader" setting of the base patches.
     */
    private static void sendDownloadsHere(Context context) {
        SharedPreferences own = context.getSharedPreferences("kitsutube", Context.MODE_PRIVATE);
        if (own.getBoolean("seeded", false)) return;
        context.getSharedPreferences("morphe_prefs", Context.MODE_PRIVATE).edit()
                .putString("morphe_download_mode", "EXTERNAL")
                .putString("morphe_external_downloader_name", context.getPackageName())
                .putBoolean("morphe_external_downloader", true)
                .putBoolean("morphe_external_downloader_action_button", true)
                .apply();
        own.edit().putBoolean("seeded", true).apply();
    }

    /**
     * The added patches hide a number of things on their own; here nothing disappears
     * until the person asks. And the header of the home page is ours.
     */
    private static void quietDefaults(Context context) {
        SharedPreferences own = context.getSharedPreferences("kitsutube", Context.MODE_PRIVATE);
        if (own.getBoolean("seeded_hide", false)) return;
        SharedPreferences.Editor morphe = context.getSharedPreferences("morphe_prefs", Context.MODE_PRIVATE).edit();
        for (String name : new String[] {"community_button", "links_preview", "members_shelf", "posts_shelf",
                "store_button", "channel_watermark", "emergency_box", "info_panels", "join_membership_button",
                "medical_panels", "subscribers_community_guidelines", "tap_and_hold_gradient",
                "comments_channel_guidelines", "comments_community_guidelines", "comments_create_a_short_button",
                "comments_thanks_button", "comments_gift_button", "comments_timed_reactions", "timed_reactions",
                "live_chat_gift_button", "live_chat_shop_button", "live_chat_thanks_button",
                "live_chat_timed_reactions"}) {
            morphe.putBoolean("morphe_hide_" + name, false);
        }
        morphe.putString("morphe_header_logo", "CUSTOM").apply();
        own.edit().putBoolean("seeded_hide", true).apply();
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
