/*
 * KitsuTube (GPL-3.0). Motion blur: the frames already shown are laid, half clear,
 * over the video, so that what moves leaves a short trail.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;

import java.lang.ref.WeakReference;
import java.util.Arrays;

final class Motion extends Drawable implements Runnable {

    static final String[] QUALITY = {"480p", "720p", "1080p"};
    private static final int[][] SIZE = {{854, 480}, {1280, 720}, {1920, 1080}};

    static boolean on(Context c) { return Style.prefs(c).getBoolean("video_blur", false); }
    /** How much of the old frames shows, in percent. */
    static int strength(Context c) { return Style.prefs(c).getInt("motion_strength", 45); }
    /** How long the trail lives, in percent. */
    static int trail(Context c) { return Style.prefs(c).getInt("motion_trail", 40); }
    static int quality(Context c) {
        int value = Style.prefs(c).getInt("motion_quality", 1);
        return value >= 0 && value < SIZE.length ? value : 1;
    }

    private static Motion running;

    static void attach(Activity activity) {
        if (running != null) running.stop();
        running = null;
        if (!on(activity)) return;
        running = new Motion(activity);
        running.handler.post(running);
    }

    static void detach(Activity activity) {
        if (running != null && running.screen.get() == activity) {
            running.stop();
            running = null;
        }
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final WeakReference<Activity> screen;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint add = new Paint();
    private final Bitmap frame, kept;
    private final Canvas keep;
    private final Bitmap small = Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888);
    private final Canvas shrink = new Canvas(small);
    private final int[] sample = new int[64 * 36];
    private final int strength, trail;
    private View picture;
    private ViewGroup host;
    private boolean stopped, waiting, fresh = true, shown;
    private int last, still;

    private Motion(Activity activity) {
        screen = new WeakReference<>(activity);
        int[] size = SIZE[quality(activity)];
        frame = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
        kept = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
        keep = new Canvas(kept);
        strength = strength(activity);
        trail = trail(activity);
    }

    private void stop() {
        stopped = true;
        handler.removeCallbacks(this);
        off();
    }

    private void off() {
        if (host != null) host.getOverlay().remove(this);
        host = null;
        fresh = true;
    }

    @Override
    public void run() {
        Activity activity = screen.get();
        if (stopped || activity == null) return;
        if (picture == null || !Glow.big(picture)) picture = Glow.find(activity.getWindow().getDecorView());
        if (picture == null || !(picture.getParent() instanceof ViewGroup)) {
            off();
            handler.postDelayed(this, 500);
            return;
        }
        if (host != picture.getParent()) {
            off();
            host = (ViewGroup) picture.getParent();
            host.getOverlay().add(this);
        }
        if (Leak.stop(activity)) {
            off();
            return;
        }
        if (!waiting) grab();
        handler.postDelayed(this, 16);
    }

    private void grab() {
        if (picture instanceof TextureView) {
            if (((TextureView) picture).getBitmap(frame) != null) take();
            return;
        }
        SurfaceView surface = (SurfaceView) picture;
        if (!surface.getHolder().getSurface().isValid()) return;
        waiting = true;
        try {
            PixelCopy.request(surface, frame, result -> {
                waiting = false;
                if (result == PixelCopy.SUCCESS && !stopped) take();
            }, handler);
        } catch (IllegalArgumentException gone) {
            waiting = false;
        }
    }

    private void take() {
        // the copy arrives later: by then the video may be gone
        View video = picture;
        if (video == null || host == null) return;
        shrink.drawBitmap(frame, null, new Rect(0, 0, 64, 36), paint);
        small.getPixels(sample, 0, 64, 0, 0, 64, 36);
        int now = Arrays.hashCode(sample);
        still = now == last ? still + 1 : 0;
        last = now;
        // paused: the picture is left sharp
        if (still > 20) {
            fresh = true;
            if (shown) {
                shown = false;
                invalidateSelf();
            }
            return;
        }
        // the same frame once more adds nothing to a trail
        if (still > 0) return;
        add.setAlpha(fresh ? 255 : 255 - trail * 215 / 100);
        keep.drawBitmap(frame, 0, 0, add);
        fresh = false;
        shown = true;
        int left = Math.round(video.getX()), top = Math.round(video.getY());
        setBounds(left, top, left + Math.round(video.getWidth() * video.getScaleX()),
                top + Math.round(video.getHeight() * video.getScaleY()));
        invalidateSelf();
        if (host != null) host.invalidate();
    }

    @Override
    public void draw(Canvas canvas) {
        if (!shown) return;
        paint.setAlpha(strength * 255 / 100);
        canvas.drawBitmap(kept, null, getBounds(), paint);
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
