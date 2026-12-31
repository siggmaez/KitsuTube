/*
 * KitsuTube (GPL-3.0). Ambient light: the picture goes on past the edges of the
 * video, over the page around it.
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.util.TypedValue;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;

import java.util.Arrays;
import java.util.WeakHashMap;

final class Glow extends View implements Runnable {

    static final String[] MODES = {"Выключен", "Свечение", "Видео продолжается"};
    static final String[] MODE_NOTES = {"Только то, что рисует сам YouTube",
            "Мягкий свет цветов кадра вокруг видео", "Без шва: кадр уходит за края плеера и растворяется"};
    static final String[] POWERS = {"Слабая", "Средняя", "Сильная"};
    static final String[] SIZES = {"Узкая", "Средняя", "Широкая"};
    static final String[] SOFTNESS = {"Чёткая", "Мягкая", "Очень мягкая"};

    // the soft copy the light is made of, and the sharp one that carries the picture over the edge
    private static final int WIDE = 160, HIGH = 90;
    static final String[] QUALITY = {"Обычное, 30 кадров", "Высокое, 60 кадров"};
    private static final WeakHashMap<View, Glow> glows = new WeakHashMap<>();

    static int mode(Context c) { return pick(c, "ambient", MODES, 2); }
    static int power(Context c) { return pick(c, "ambient_power", POWERS, 1); }
    static int size(Context c) { return pick(c, "ambient_size", SIZES, 1); }
    static int softness(Context c) { return pick(c, "ambient_soft", SOFTNESS, 1); }
    static int quality(Context c) { return pick(c, "ambient_quality", QUALITY, 0); }

    private static int pick(Context c, String key, String[] from, int fallback) {
        int value = Style.prefs(c).getInt(key, fallback);
        return value >= 0 && value < from.length ? value : fallback;
    }

    /** Called each time a YouTube screen comes back, so a changed setting is seen. */
    static void attach(Activity activity) {
        View root = activity.getWindow().getDecorView();
        if (!(root instanceof ViewGroup)) return;
        Glow glow = glows.get(root);
        if (mode(activity) == 0) {
            if (glow != null) {
                glow.stop();
                ((ViewGroup) root).removeView(glow);
                glows.remove(root);
            }
            return;
        }
        // the copies are made once, for one quality
        if (glow != null && glow.quality != quality(activity)) {
            glow.stop();
            ((ViewGroup) root).removeView(glow);
            glow = null;
        }
        if (glow == null) {
            glow = new Glow(activity);
            glows.put(root, glow);
            ((ViewGroup) root).addView(glow, new ViewGroup.LayoutParams(-1, -1));
        }
        glow.configure(activity);
        glow.start();
    }

    static void detach(Activity activity) {
        Glow glow = glows.get(activity.getWindow().getDecorView());
        if (glow != null) glow.stop();
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Bitmap grabbed = Bitmap.createBitmap(WIDE, HIGH, Bitmap.Config.ARGB_8888);
    // two, so the one on screen is never the one being written into
    private final Bitmap[] fine = new Bitmap[2];
    private final int quality, fineWide, fineHigh;
    private final Canvas shrink = new Canvas(grabbed);
    private final Rect whole = new Rect(0, 0, WIDE, HIGH);
    private final Paint layer = new Paint();
    private final Paint plain = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint fade = new Paint();
    private final int[] sample = new int[WIDE * HIGH];
    private int back, last, still, tick;
    private Bitmap sharp; // the newest frame in full, for the continuation
    private final Bitmap kept = Bitmap.createBitmap(WIDE, HIGH, Bitmap.Config.ARGB_8888);
    private final Bitmap shown = Bitmap.createBitmap(WIDE, HIGH, Bitmap.Config.ARGB_8888);
    private final Canvas keep = new Canvas(kept);
    private final Paint blend = new Paint();
    private final int[] pixels = new int[WIDE * HIGH], spare = new int[WIDE * HIGH];
    private final Rect video = new Rect();
    private int looked;
    private boolean covered;

    private View picture;
    private BitmapShader frame;
    private boolean running, waiting, fresh = true;
    private int mode, power, size, softness;
    private boolean dark;

    private Glow(Context context) {
        super(context);
        quality = quality(context);
        fineWide = quality == 0 ? 640 : 960;
        fineHigh = quality == 0 ? 360 : 540;
        for (int i = 0; i < 2; i++) fine[i] = Bitmap.createBitmap(fineWide, fineHigh, Bitmap.Config.ARGB_8888);
        fade.setXfermode(new android.graphics.PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /**
     * Whether the page under the light is a dark one, read off the colour YouTube's
     * theme gives it: the phone's night setting does not always say the same.
     */
    private static boolean darkPage(Context c) {
        int attr = c.getResources().getIdentifier("ytBaseBackground", "attr", c.getPackageName());
        if (attr == 0) attr = c.getResources().getIdentifier("ytBaseBackground", "attr", "com.google.android.youtube");
        TypedValue value = new TypedValue();
        if (attr != 0 && c.getTheme().resolveAttribute(attr, value, true)
                && value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return Color.luminance(value.data) < 0.4f;
        }
        return Style.night(c);
    }

    private void configure(Context c) {
        dark = darkPage(c);
        mode = mode(c);
        power = power(c);
        size = size(c);
        softness = softness(c);
        frame = null;
        sharp = null;
        fresh = true;
    }

    private void start() {
        running = true;
        handler.removeCallbacks(this);
        handler.post(this);
    }

    private void stop() {
        running = false;
        handler.removeCallbacks(this);
    }

    /** One step: find the video, take a small copy of it, draw again. */
    @Override
    public void run() {
        if (!running) return;
        if (picture == null || !big(picture)) picture = find(getRootView());
        if (picture == null) {
            if (frame != null) {
                frame = null;
                sharp = null;
                fresh = true;
                invalidate();
            }
            handler.postDelayed(this, 500);
            return;
        }
        Matrix where = new Matrix();
        picture.transformMatrixToGlobal(where);
        RectF real = new RectF(0, 0, picture.getWidth(), picture.getHeight());
        where.mapRect(real);
        where.reset();
        transformMatrixToGlobal(where);
        RectF mine = new RectF(0, 0, 0, 0);
        where.mapRect(mine);
        real.offset(-mine.left, -mine.top);
        real.round(video);
        // a panel or a popup over the page is not to be lit through
        if (++looked % 8 == 0 || fresh) covered = panel(getRootView());
        setVisibility(covered ? INVISIBLE : VISIBLE);
        if (Leak.stop(getContext())) {
            frame = null;
            sharp = null;
            running = false;
            invalidate();
            return;
        }
        if (!waiting) grab();
        // the continuation has to move with the video, a glow need not
        handler.postDelayed(this, mode != 2 ? 80 : quality == 0 ? 33 : 16);
    }

    private void grab() {
        // the continuation is taken finely; a glow only ever needs the small copy
        Bitmap into = mode == 2 ? fine[back] : grabbed;
        if (picture instanceof TextureView) {
            if (((TextureView) picture).getBitmap(into) != null) take(into);
            return;
        }
        SurfaceView surface = (SurfaceView) picture;
        if (!surface.getHolder().getSurface().isValid()) return;
        waiting = true;
        try {
            PixelCopy.request(surface, into, result -> {
                waiting = false;
                if (result == PixelCopy.SUCCESS && running) take(into);
            }, handler);
        } catch (IllegalArgumentException gone) {
            waiting = false;
        }
    }

    private void take(Bitmap got) {
        if (got != grabbed) {
            shrink.drawBitmap(got, null, whole, paint(null));
            grabbed.getPixels(sample, 0, WIDE, 0, 0, WIDE, HIGH);
            int now = Arrays.hashCode(sample);
            still = now == last && !fresh ? still + 1 : 0;
            last = now;
            // a black frame lights nothing: no light is left over from the frames before it
            if (black(sample)) {
                if (frame != null) {
                    frame = null;
                    sharp = null;
                    fresh = true;
                    invalidate();
                }
                return;
            }
            // paused: nothing to draw again once the light has settled
            if (still > 24) return;
            // the bitmap itself, not a shader of it: a new shader holds a copy of the picture until the
            // garbage collector comes by, and at this rate that filled gigabytes of memory in a minute
            sharp = got;
            back ^= 1;
            // the soft copy is slow to change and costly to blur: every third frame is plenty
            if (++tick % (quality == 0 ? 3 : 4) != 0 && frame != null) {
                invalidate();
                return;
            }
        }
        // part of the new frame over what was there, so the light moves instead of flickering
        blend.setAlpha(fresh ? 255 : mode == 2 ? 200 : 90);
        keep.drawBitmap(grabbed, 0, 0, blend);
        fresh = false;
        kept.getPixels(pixels, 0, WIDE, 0, 0, WIDE, HIGH);
        int radius = (mode == 1 ? new int[] {8, 15, 24} : new int[] {2, 4, 9})[softness];
        for (int pass = 0; pass < 2; pass++) {
            smear(pixels, spare, WIDE, HIGH, 1, WIDE, radius);
            smear(spare, pixels, HIGH, WIDE, WIDE, 1, radius);
        }
        shown.setPixels(pixels, 0, WIDE, 0, 0, WIDE, HIGH);
        // a new shader each time: an old one keeps the picture it was made with
        frame = new BitmapShader(shown, edge(), edge());
        smooth(frame);
        invalidate();
    }

    private static boolean black(int[] pixels) {
        int bright = 0;
        for (int c : pixels) {
            if (Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255)) > 24) bright++;
        }
        return bright < pixels.length / 200;
    }

    private static boolean panel(View view) {
        if (view.getVisibility() != VISIBLE) return false;
        int id = view.getId();
        if (id >>> 24 == 0x7f && view.getHeight() > view.getRootView().getHeight() / 5) {
            String name = view.getResources().getResourceEntryName(id);
            if ((name.contains("bottom_sheet") || name.contains("engagement_panel"))
                    && view instanceof ViewGroup && filled((ViewGroup) view)) return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (panel(group.getChildAt(i))) return true;
            }
        }
        return false;
    }

    private static boolean filled(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.isShown() && child.getHeight() > group.getRootView().getHeight() / 5) return true;
        }
        return false;
    }

    /** The one paint, reset to draw with this shader. */
    private Paint paint(Shader shader) {
        paint.setShader(shader);
        paint.setBlendMode(null);
        return paint;
    }

    /** Inside a composed shader the paint's own smoothing is not applied. */
    private static void smooth(BitmapShader shader) {
        if (Build.VERSION.SDK_INT >= 33) shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
    }

    private Shader.TileMode edge() {
        return mode == 2 ? Shader.TileMode.MIRROR : Shader.TileMode.CLAMP;
    }

    /** A box blur along one direction. */
    private static void smear(int[] from, int[] to, int length, int lines, int step, int stride, int radius) {
        for (int line = 0; line < lines; line++) {
            int base = line * stride, r = 0, g = 0, b = 0, count = radius * 2 + 1;
            for (int i = -radius; i <= radius; i++) {
                int c = from[base + Math.min(length - 1, Math.max(0, i)) * step];
                r += c >> 16 & 255;
                g += c >> 8 & 255;
                b += c & 255;
            }
            for (int i = 0; i < length; i++) {
                to[base + i * step] = 0xFF000000 | r / count << 16 | g / count << 8 | b / count;
                int in = from[base + Math.min(length - 1, i + radius + 1) * step];
                int out = from[base + Math.max(0, i - radius) * step];
                r += (in >> 16 & 255) - (out >> 16 & 255);
                g += (in >> 8 & 255) - (out >> 8 & 255);
                b += (in & 255) - (out & 255);
            }
        }
    }

    /** The video is the big surface; the small one of the miniplayer is left alone. */
    static boolean big(View view) {
        View root = view.getRootView();
        return view.isAttachedToWindow() && view.isShown()
                && (view.getWidth() >= root.getWidth() * 0.7f || view.getHeight() >= root.getHeight() * 0.7f)
                && view.getHeight() > 0;
    }

    /** The watch page's player, not a preview playing by itself in a feed. */
    private static boolean watched(View view) {
        for (View up = view; up.getParent() instanceof View; up = (View) up.getParent()) {
            int id = up.getId();
            // ids made at run time have no name to ask for
            if (id >>> 24 == 0x7f && "watch_player".equals(up.getResources().getResourceEntryName(id))) return true;
        }
        return false;
    }

    static View find(View view) {
        if ((view instanceof SurfaceView || view instanceof TextureView) && big(view) && watched(view)) return view;
        if (view instanceof ViewGroup && view.getVisibility() == VISIBLE) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = find(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (frame == null || picture == null || video.isEmpty()) return;
        boolean across = getWidth() > getHeight();
        boolean seam = mode == 2 && sharp != null;
        float reach = new float[] {0.35f, 0.70f, 1.15f}[size];

        Matrix place = new Matrix();
        place.setScale((float) video.width() / WIDE, (float) video.height() / HIGH);
        place.postTranslate(video.left, video.top);
        // glow is the frame grown about its middle; continuation keeps its scale and folds at the edges
        if (mode == 1) place.postScale(1.25f, 1.25f, video.exactCenterX(), video.exactCenterY());
        frame.setLocalMatrix(place);

        // lighten and multiply leave the picture's colours exactly as they are over black and over
        // white, which is what hides the edge; text keeps its own colour either way
        BlendMode onto = !dark ? BlendMode.MULTIPLY : seam ? BlendMode.LIGHTEN : BlendMode.SCREEN;
        layer.setBlendMode(onto);

        // how solid it is at the edge, part of the way out, and at the far end
        float near, mid, far = 0f;
        if (seam) {
            near = new float[] {0.65f, 1f, 1f}[power];
            mid = new float[] {0.30f, 0.60f, 0.85f}[power];
        } else {
            near = (dark ? new float[] {0.30f, 0.50f, 0.75f} : new float[] {0.18f, 0.30f, 0.48f})[power];
            mid = near * 0.4f;
        }
        float tall = video.height() * reach, wide = video.width() * reach * 0.3f;
        if (across) {
            // beside a full-screen video there is only black and no text: fill it to the edge
            near = seam ? new float[] {0.45f, 0.62f, 0.85f}[power] : Math.min(1f, near * 1.3f);
            if (seam) {
                mid = near * 0.7f;
                far = new float[] {0.12f, 0.25f, 0.45f}[power];
                wide = Math.max(1, Math.max(video.left, getWidth() - video.right));
            }
        }
        // the seek bar lies on the video's own bottom edge, so the picture starts right there
        float gap = seam ? 0 : getResources().getDisplayMetrics().density * 5;
        side(canvas, near, mid, far, video.left, video.bottom + gap, video.right, video.bottom + gap + tall,
                0, video.bottom + gap, 0, video.bottom + gap + tall);
        side(canvas, near, mid, far, video.left, video.top - tall, video.right, video.top,
                0, video.top, 0, video.top - tall);
        side(canvas, near, mid, far, video.left - wide, video.top, video.left, video.bottom,
                video.left, 0, video.left - wide, 0);
        side(canvas, near, mid, far, video.right, video.top, video.right + wide, video.bottom,
                video.right, 0, video.right + wide, 0);
    }

    /** One side of the video, running from the edge at (x0,y0) out to (x1,y1). */
    private void side(Canvas canvas, float near, float mid, float far, float left, float top, float right,
                      float bottom, float x0, float y0, float x1, float y1) {
        if (right <= 0 || left >= getWidth() || bottom <= 0 || top >= getHeight()) return;
        // drawn apart and then put on the page in one go, or the two copies would be blended twice
        int saved = canvas.saveLayer(left, top, right, bottom, layer);
        fill(canvas, frame, left, top, right, bottom, x0, y0, x1, y1,
                new int[] {alpha(near), alpha(mid), alpha(far)}, new float[] {0f, 0.55f, 1f});
        // the sharp copy over the soft one, giving way to it further out: blur that grows with distance
        float clear = new float[] {0.75f, 0.40f, 0.12f}[softness];
        if (mode == 2 && sharp != null) {
            mirrored(canvas, left, top, right, bottom, x0, y0, x1, y1,
                    new int[] {alpha(near), alpha(near * 0.7f), 0}, new float[] {0f, clear * 0.45f, clear});
        }
        canvas.restoreToCount(saved);
    }

    /** The sharp frame folded over the video's edge at (x0,y0), fading towards (x1,y1). */
    private void mirrored(Canvas canvas, float left, float top, float right, float bottom,
                          float x0, float y0, float x1, float y1, int[] alphas, float[] stops) {
        int saved = canvas.saveLayer(left, top, right, bottom, null);
        canvas.clipRect(left, top, right, bottom);
        canvas.save();
        if (x0 == x1) canvas.scale(1f, -1f, 0f, y0);
        else canvas.scale(-1f, 1f, x0, 0f);
        canvas.drawBitmap(sharp, null, video, plain);
        canvas.restore();
        fade.setShader(new LinearGradient(x0, y0, x1, y1, alphas, stops, Shader.TileMode.CLAMP));
        canvas.drawRect(left, top, right, bottom, fade);
        canvas.restoreToCount(saved);
    }

    private static int alpha(float amount) {
        return Math.round(Math.min(1f, amount) * 255) << 24;
    }

    private void fill(Canvas canvas, BitmapShader picture, float left, float top, float right, float bottom,
                      float x0, float y0, float x1, float y1, int[] alphas, float[] stops) {
        LinearGradient fade = new LinearGradient(x0, y0, x1, y1, alphas, stops, Shader.TileMode.CLAMP);
        canvas.drawRect(left, top, right, bottom, paint(new ComposeShader(picture, fade, PorterDuff.Mode.DST_IN)));
    }
}
