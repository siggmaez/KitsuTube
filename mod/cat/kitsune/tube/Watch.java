/*
 * KitsuTube (GPL-3.0). What is being watched, and the skipping of sponsored parts.
 *
 * Skip segments come from SponsorBlock (https://sponsor.ajay.app, CC BY-NC-SA 4.0).
 */
package cat.kitsune.tube;

import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The calls into this class are written into YouTube's code by tooling/Hook.java:
 * the two media session setters are sent through here, and the player's model of
 * a video announces itself as it is built.
 */
public final class Watch {

    /** Called from YouTube's code: whether Cronet may use QUIC. Not beside ByeDPI, which works on TCP. */
    public static boolean quic(boolean wanted) {
        return wanted && !Net.byeDpi;
    }

    /** Called from YouTube's code: the proxy Chromium's network stack reads. */
    public static android.net.ProxyInfo proxy(android.net.ProxyInfo real) {
        return Net.system(real);
    }


    private static final String TAG = "KitsuTube";
    private static final Handler main = new Handler(Looper.getMainLooper());

    /** title + length of the videos the player has looked at lately -> video id */
    private static final Map<String, String> ids = recent();
    /** video id -> the parts to skip, in milliseconds; empty when there are none */
    private static final Map<String, List<long[]>> parts = recent();

    private static MediaSession session;
    private static PlaybackState state;
    private static String title, counted;
    private static long length;
    private static boolean ticking;
    static Context context;
    static int seenVideos, skipped;

    private static <V> Map<String, V> recent() {
        return new LinkedHashMap<String, V>(64, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > 60;
            }
        };
    }

    public static void state(MediaSession from, PlaybackState now) {
        from.setPlaybackState(now);
        if (now == null) return;
        int what = now.getState();
        // YouTube keeps other, silent sessions beside the player's own
        if (what != PlaybackState.STATE_PLAYING && from != session) return;
        main.post(() -> {
            session = from;
            state = now;
            if (what != PlaybackState.STATE_PLAYING) Plugins.playback(currentId(), title, false, position());
            if (!ticking && what == PlaybackState.STATE_PLAYING) {
                ticking = true;
                tick();
            }
        });
    }

    public static void metadata(MediaSession from, MediaMetadata now) {
        from.setMetadata(now);
        if (now == null) return;
        String name = now.getString(MediaMetadata.METADATA_KEY_TITLE);
        long long0 = now.getLong(MediaMetadata.METADATA_KEY_DURATION);
        if (name == null) return;
        main.post(() -> {
            title = name;
            length = long0;
        });
    }

    /** The player response: its field "g" is the video details. */
    public static void response(Object answer) {
        try {
            video(field(answer, "g"));
        } catch (Throwable other) {
            Log.w(TAG, "response", other);
        }
    }

    /** Video details: "c" is the id, "d" the title, "e" the length in seconds. */
    public static void video(Object details) {
        if (details == null) return;
        try {
            String id = (String) field(details, "c");
            String name = (String) field(details, "d");
            if (id == null || id.length() != 11 || name == null) return;
            synchronized (ids) {
                ids.put(name, id);
            }
        } catch (Throwable other) {
            Log.w(TAG, "video", other);
        }
    }

    static long length() {
        return length;
    }

    /** The segments of the video being watched, as start, end, kind; null while unknown. */
    static List<long[]> segments() {
        String id = currentId();
        if (id == null) return null;
        synchronized (parts) {
            return parts.get(id);
        }
    }

    private static Object field(Object of, String name) throws Exception {
        if (of == null) return null;
        Field field = of.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(of);
    }

    /**
     * The id is found by the title. YouTube can swap the title of a playing video for a translated
     * one, which is not in the map: a video of the same length is then still the same video.
     */
    static String currentId() {
        synchronized (ids) {
            if (title == null) return null;
            String id = ids.get(title);
            if (id != null) {
                known = id;
                knownLength = length;
                return id;
            }
            if (knownLength <= 0) knownLength = length;
            return known != null && length > 0 && Math.abs(length - knownLength) < 2000 ? known : null;
        }
    }

    private static String known, noted;
    private static long knownLength;

    /** What skipping sees, written when it changes: no titles and no ids. */
    private static void note(String id) {
        List<long[]> found = segments();
        String now = "skip: video " + (id == null ? "unknown" : "known") + ", length " + length / 1000
                + " s, parts " + (found == null ? "none" : found.size()) + ", at " + position() / 10000 * 10 + " s";
        if (!now.equals(noted)) Log.i(TAG, noted = now);
    }

    static boolean playing() {
        return state != null && state.getState() == PlaybackState.STATE_PLAYING;
    }

    /** Where the player is now, in milliseconds. */
    static long position() {
        if (state == null) return 0;
        if (!playing()) return state.getPosition();
        return state.getPosition() + (long) ((SystemClock.elapsedRealtime()
                - state.getLastPositionUpdateTime()) * state.getPlaybackSpeed());
    }

    /** Makes the player do what another one does. Main thread. */
    static void follow(boolean play, long at, long slack) {
        if (session == null || state == null) return;
        if (Math.abs(position() - at) > slack) {
            session.getController().getTransportControls().seekTo(at);
            // taken as true until the player says otherwise, so one jump is not asked for twice
            state = new PlaybackState.Builder(state)
                    .setState(state.getState(), at, state.getPlaybackSpeed()).build();
        }
        if (play && !playing()) session.getController().getTransportControls().play();
        else if (!play && playing()) session.getController().getTransportControls().pause();
    }

    private static void tick() {
        if (state == null || state.getState() != PlaybackState.STATE_PLAYING || context == null) {
            ticking = false;
            return;
        }
        main.postDelayed(Watch::tick, 400);
        String id = currentId();
        Plugins.playback(id, title, true, position());
        if (id != null && !id.equals(counted)) {
            counted = id;
            seenVideos++;
            Extras.count(context, "videos_", 1);
        }
        boolean on = Style.prefs(context).getBoolean("sponsor", false);
        if (on) note(id);
        if (id == null || !on) {
            Skips.hide();
            return;
        }
        List<long[]> skip;
        synchronized (parts) {
            skip = parts.get(id);
            if (skip == null) {
                parts.put(id, new ArrayList<>());
                fetch(id);
                Skips.hide();
                return;
            }
        }
        long at = position();
        long[] ask = null;
        for (long[] part : skip) {
            // not in the last half second of a part, or a seek that lands short would loop
            if (at < part[0] || at > part[1] - 500) continue;
            int action = Skips.action(context, (int) part[2]);
            if (action == Skips.AUTO) {
                Skips.hide();
                jump(part);
                return;
            }
            if (action == Skips.ASK) ask = part;
        }
        if (ask == null) {
            Skips.hide();
        } else {
            long[] part = ask;
            Skips.offer((int) part[2], () -> jump(part));
        }
    }

    private static void jump(long[] part) {
        if (session == null || state == null) return;
        long at = position();
        if (at > part[1]) return;
        session.getController().getTransportControls().seekTo(part[1]);
        state = new PlaybackState.Builder(state)
                .setState(state.getState(), part[1], state.getPlaybackSpeed()).build();
        skipped++;
        Log.i(TAG, "skip: jumped from " + at / 1000 + " to " + part[1] / 1000 + " s");
        int seconds = (int) Math.max(0, (part[1] - at) / 1000);
        Extras.count(context, "skipped_", seconds);
        Toast.makeText(context, "Пропущено: " + Skips.NAMES[(int) part[2]], Toast.LENGTH_SHORT).show();
        Skips.effect(seconds);
    }

    /** Only the first four characters of the id's hash leave the phone. */
    private static void fetch(String id) {
        new Thread(() -> {
            try {
                byte[] hash = MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8));
                String prefix = String.format("%02x%02x", hash[0] & 0xff, hash[1] & 0xff);
                HttpURLConnection link = (HttpURLConnection) new URL("https://sponsor.ajay.app/api/skipSegments/"
                        + prefix + "?categories=%5B%22" + String.join("%22,%22", Skips.IDS) + "%22%5D")
                        .openConnection();
                link.setConnectTimeout(10000);
                link.setReadTimeout(10000);
                link.setRequestProperty("User-Agent", "KitsuTube");
                if (link.getResponseCode() != 200) return;
                ByteArrayOutputStream read = new ByteArrayOutputStream();
                try (InputStream in = link.getInputStream()) {
                    byte[] buffer = new byte[1 << 13];
                    for (int n; (n = in.read(buffer)) > 0; ) read.write(buffer, 0, n);
                }
                JSONArray videos = new JSONArray(read.toString("UTF-8"));
                List<long[]> found = new ArrayList<>();
                for (int i = 0; i < videos.length(); i++) {
                    JSONObject one = videos.getJSONObject(i);
                    if (!id.equals(one.getString("videoID"))) continue;
                    JSONArray segments = one.getJSONArray("segments");
                    for (int k = 0; k < segments.length(); k++) {
                        JSONObject segment = segments.getJSONObject(k);
                        if (!"skip".equals(segment.optString("actionType", "skip"))) continue;
                        JSONArray span = segment.getJSONArray("segment");
                        int kind = Skips.kind(segment.optString("category"));
                        if (kind < 0) continue;
                        found.add(new long[] {(long) (span.getDouble(0) * 1000), (long) (span.getDouble(1) * 1000),
                                kind});
                    }
                }
                synchronized (parts) {
                    parts.put(id, found);
                }
                Log.i(TAG, "segments to skip: " + found.size());
            } catch (Exception offline) {
                Log.w(TAG, "segments", offline);
            }
        }).start();
    }

    /** For the diagnostics page: whether the hooks have been reached at all. */
    static String report() {
        synchronized (ids) {
            return "сессия плеера: " + (session != null ? "есть" : "нет") + ", видео распознано: " + ids.size()
                    + ", пропусков: " + skipped;
        }
    }
}
