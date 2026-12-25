/*
 * KitsuTube (GPL-3.0). The winner's edit: nineteen seconds drawn by hand in smooth lines, with the
 * player's own avatar for its hero and Mittens for the rival.
 */
package cat.kitsune.tube;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class GameEdit extends View {

    private static final float END = 19f;
    private static final int BLACK = 0xFF101010, WHITE = 0xFFF2F2F2, GOLD = 0xFFE2B33C;
    private static final float[] CUTS = {0.25f, 1.2f, 2.5f, 3.7f, 5f, 6.2f, 7.3f, 9.5f, 10.7f, 12f, 13.2f, 14.4f};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint grey = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Random noise = new Random();
    private final Dialog window;
    private final String handle;
    private final Bitmap face, rival;
    private MediaPlayer sound;
    private final java.util.List<String[]> phrases = new java.util.ArrayList<>();
    private long started;

    private GameEdit(Context c, Dialog window, String handle) {
        super(c);
        this.window = window;
        this.handle = handle;
        ColorMatrix washed = new ColorMatrix();
        washed.setSaturation(0);
        grey.setColorFilter(new ColorMatrixColorFilter(washed));
        Bitmap own = BitmapFactory.decodeFile(picture(c).getPath());
        Bitmap cat = null;
        try (InputStream in = c.getAssets().open("kitsutube/game_boss.png")) {
            cat = BitmapFactory.decodeStream(in);
        } catch (Exception missing) {
            android.util.Log.w("KitsuTube", "edit: " + missing);
        }
        rival = cat;
        face = own != null ? own : cat;
        readWords();
        setKeepScreenOn(true);
    }

    static File picture(Context c) {
        return new File(c.getFilesDir(), "kitsutube_avatar.png");
    }

    /** Takes the channel's avatar from its public page; call off the main thread. */
    static boolean fetch(Context c, String handle) {
        try {
            String page = text("https://www.youtube.com/@" + Uri.encode(handle.replace("@", "")));
            Matcher found = Pattern.compile("property=\"og:image\" content=\"([^\"]+)\"").matcher(page);
            if (!found.find()) return false;
            HttpURLConnection link = (HttpURLConnection) new URL(found.group(1)).openConnection();
            link.setConnectTimeout(10000);
            link.setReadTimeout(15000);
            try (InputStream in = link.getInputStream()) {
                Bitmap got = BitmapFactory.decodeStream(in);
                if (got == null) return false;
                try (OutputStream out = new FileOutputStream(picture(c))) {
                    got.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                return true;
            } finally {
                link.disconnect();
            }
        } catch (Exception offline) {
            android.util.Log.w("KitsuTube", "edit: no avatar, " + offline);
            return false;
        }
    }

    private static String text(String address) throws Exception {
        HttpURLConnection link = (HttpURLConnection) new URL(address).openConnection();
        link.setConnectTimeout(10000);
        link.setReadTimeout(15000);
        link.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/130.0");
        link.setRequestProperty("Cookie", "SOCS=CAI");
        try (InputStream in = link.getInputStream()) {
            return new String(in.readAllBytes(), "UTF-8");
        } finally {
            link.disconnect();
        }
    }

    static void play(Context c, String handle, Runnable over) {
        Dialog window = new Dialog(c, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        GameEdit edit = new GameEdit(c, window, handle);
        window.setContentView(edit);
        window.setOnDismissListener(d -> {
            edit.hush();
            over.run();
        });
        window.show();
        edit.sing();
    }

    /** The track is there only in builds made with it; without it the pictures run silently. */
    private void sing() {
        started = SystemClock.uptimeMillis();
        try {
            File copy = new File(getContext().getCacheDir(), "kitsutube_edit.m4a");
            try (InputStream in = getContext().getAssets().open("kitsutube/game_edit.m4a");
                    OutputStream out = new FileOutputStream(copy)) {
                byte[] part = new byte[16384];
                for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
            }
            sound = new MediaPlayer();
            sound.setDataSource(copy.getPath());
            sound.prepare();
            sound.start();
            started = SystemClock.uptimeMillis();
        } catch (Exception silent) {
            android.util.Log.i("KitsuTube", "edit: no track, " + silent);
        }
    }

    private void hush() {
        if (sound != null) sound.release();
        sound = null;
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused && sound != null && sound.isPlaying()) window.dismiss();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        // a tap leaves once it is over, or from the corner at any time
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN
                && (now() > END - 0.5f || e.getY() < getHeight() * 0.15f && e.getX() > getWidth() * 0.75f)) {
            window.dismiss();
        }
        return true;
    }

    private float now() {
        return (SystemClock.uptimeMillis() - started) / 1000f;
    }

    // ---------------------------------------------------------------- the reel

    @Override
    protected void onDraw(Canvas c) {
        float t = Math.min(END, now());
        float side = Math.min(getWidth(), getHeight()), k = side / 720f;
        c.drawColor(0xFF000000);
        c.save();
        c.translate((getWidth() - side) / 2, (getHeight() - side) / 2);
        c.scale(k, k);
        c.clipRect(0, 0, 720, 720);

        float since = 99;
        for (float cut : CUTS) if (t >= cut) since = t - cut;
        float punch = since < 0.3f ? 1 - since / 0.3f : 0;
        float shake = punch * 16 + (t > 5 && t < 6.2f ? 9 : 0);
        c.save();
        c.translate((noise.nextFloat() - 0.5f) * shake, (noise.nextFloat() - 0.5f) * shake);
        c.scale(1 + punch * 0.12f, 1 + punch * 0.12f, 360, 360);
        scene(c, t);
        // motion blur right after a cut: the same frame again, larger and faint
        for (int i = 1; punch > 0.1f && i <= 3; i++) {
            float grow = 1 + i * punch * 0.06f;
            c.saveLayerAlpha(0, 0, 720, 720, (int) (80 * punch));
            c.scale(grow, grow, 360, 360);
            scene(c, t);
            c.restore();
        }
        c.restore();

        if (t < 0.25f) fill(c, 0, 0, 720, 720, WHITE);
        if (t >= 4.95f && t < 5.15f) {
            fill(c, 0, 0, 720, 720, WHITE);
            blot(c, 560, 110, 80, BLACK, 7);
        }
        if (t >= 7.2f && t < 7.45f) tear(c);
        if (since < 0.12f && t > 0.3f) fill(c, 0, 0, 720, 720, (int) (150 * (1 - since / 0.12f)) << 24 | 0xFFFFFF);
        finish(c);
        caption(c, t);
        if (t > END - 0.5f) words(c, "нажми, чтобы выйти", 360, 40, 24, 0x99FFFFFF, false);
        words(c, "✕", 684, 44, 32, 0x88FFFFFF, false);
        c.restore();
        if (window.isShowing()) postInvalidateOnAnimation();
    }

    private void scene(Canvas c, float t) {
        fill(c, 0, 0, 720, 720, BLACK);
        if (t < 1.2f) table(c, t);
        else if (t < 2.5f) eye(c, t - 1.2f);
        else if (t < 3.7f) space(c, t - 2.5f);
        else if (t < 5f) world(c, t - 3.7f);
        else if (t < 6.2f) boards(c, t - 5f);
        else if (t < 7.3f) clocks(c, t - 6.2f);
        else if (t < 9.5f) falling(c, t - 7.3f);
        else if (t < 10.7f) pointing(c, t - 9.5f);
        else if (t < 12f) giant(c, t - 10.7f);
        else if (t < 13.2f) bow(c, t - 12f, false);
        else if (t < 14.4f) bow(c, t - 13.2f, true);
        else finale(c, t - 14.4f);
    }

    // ---------------------------------------------------------------- scenes

    /** 1: behind the table, the camera going for the face. */
    private void table(Canvas c, float t) {
        float zoom = t < 0.6f ? 1 + t * 0.2f : 1.12f + (float) Math.pow((t - 0.6f) / 0.6f, 2) * 2.2f;
        c.save();
        c.scale(zoom, zoom, 360, 250);
        fill(c, -200, 0, 920, 420, 0xFF9C9C9C);
        fill(c, -200, 420, 920, 720, 0xFF2A2A2A);
        for (int i = 0; i < 9; i++) fill(c, i * 90 - 40, 430, i * 90 + 30, 640, 0xFF222222);
        frame(c, 170, 20, 550, 130, 0xFF1A1A1A, 0xFFDDDDDD);
        words(c, "♔ ♘ ♗ ♕ ♖", 360, 95, 56, 0xFF333333, false);
        man(c, 360, 800, 640, STAND);
        fill(c, -200, 590, 920, 720, 0xFF151515);
        fill(c, -200, 590, 920, 602, 0xFF555555);
        for (int i = 0; i < 8; i++) piece(c, i % 4, 150 + i * 62, 640, 90, i % 2 == 0 ? 0xFFCCCCCC : 0xFF444444);
        c.restore();
    }

    /** 2: into the eye. */
    private void eye(Canvas c, float t) {
        float zoom = 1 + t * t * 1.5f;
        c.save();
        c.scale(zoom, zoom, 360, 360);
        fill(c, 0, 0, 720, 720, 0xFFB4B4B4);
        Path lids = new Path();
        lids.moveTo(40, 370);
        lids.cubicTo(180, 160, 520, 150, 690, 340);
        lids.cubicTo(540, 530, 220, 550, 40, 370);
        c.save();
        c.clipPath(lids);
        fill(c, 0, 0, 720, 720, 0xFFE8E8E8);
        paint.setShader(new RadialGradient(360, 345, 150, new int[] {0xFF333333, 0xFFA8A8A8, 0xFF3A3A3A},
                new float[] {0.25f, 0.65f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(360, 345, 150, paint);
        paint.setShader(null);
        Random fibres = new Random(4);
        for (int i = 0; i < 260; i++) {
            double a = i * Math.PI * 2 / 260;
            float from = 60 + fibres.nextInt(25), to = from + 20 + fibres.nextInt(60);
            line(c, 360 + (float) Math.cos(a) * from, 345 + (float) Math.sin(a) * from,
                    360 + (float) Math.cos(a + 0.05) * to, 345 + (float) Math.sin(a + 0.05) * to,
                    1.6f, i % 3 == 0 ? 0xAAEEEEEE : 0x99181818);
        }
        circle(c, 360, 345, 62, 0xFF060606);
        for (int i = -1; i <= 1; i += 2) {
            fill(c, 360 + i * 16 - 7, 310, 360 + i * 16 + 7, 362, 0xFF9A9A9A);
            circle(c, 360 + i * 16, 380, 8, 0xFF9A9A9A);
        }
        circle(c, 415, 290, 22, 0xDDFFFFFF);
        circle(c, 310, 395, 9, 0x99FFFFFF);
        c.restore();
        stroke(c, lids, 16, 0xFF1C1C1C);
        for (int i = 0; i < 22; i++) {
            float x = 110 + i * 25, y = 255 - (float) Math.sin(Math.PI * i / 21) * 68;
            line(c, x, y + 4, x + (i - 10) * 4, y - 38, 4, 0xFF151515);
        }
        line(c, 90, 150, 620, 110, 34, 0xFF3A3A3A);
        if (t < 0.7f) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(12);
            paint.setColor((int) (200 * (1 - t / 0.7f)) << 24 | 0x202020);
            c.drawRoundRect(new RectF(25, 120, 695, 600), 130, 130, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        c.restore();
    }

    /** 3: stars and the planet. */
    private void space(Canvas c, float t) {
        stars(c, t);
        float r = 60 + Math.min(1, t * 2) * 30 + (t > 0.9f ? (t - 0.9f) * 320 : 0);
        planet(c, 360, 380, r, t);
        if (t < 0.25f) circle(c, 360, 380, r + 2, (int) (255 * (1 - t * 4)) << 24 | 0x101010);
    }

    /** 4: the world in the hero's hands, the word running behind. */
    private void world(Canvas c, float t) {
        for (int row = 0; row < 13; row++) {
            float run = (row % 2 == 0 ? t * 60 : -t * 60) % 300;
            for (int i = -1; i < 4; i++) {
                words(c, "CHECKMATE", i * 300 + run + 80, 50 + row * 56, 46, 0x44FFFFFF, false);
            }
        }
        stars(c, t);
        float rise = Math.max(0, 1 - t * 3) * 250;
        man(c, 360, 700 + rise, 640, STAND);
        planet(c, 360, 450 + rise, 130, t * 1.5f);
        hand(c, 240, 330 + rise, 1.3f, 20);
        hand(c, 455, 585 + rise, 1.3f, 200);
    }

    /** 5: the face through the board, doubled and restless. */
    private void boards(Canvas c, float t) {
        float zoom = 1.05f + t * 0.15f;
        c.save();
        c.rotate(-7 + t * 5, 360, 360);
        c.scale(zoom, zoom, 360, 360);
        head(c, 360, 350, 300, grey, 255);
        for (int i = 1; i <= 2; i++) {
            float off = (float) Math.sin(t * 20 + i * 2) * 26 * i;
            head(c, 360 + off, 350 - off / 2, 300, grey, 90);
        }
        for (int row = 0; row < 8; row++) {
            for (int column = 0; column < 8; column++) {
                if ((row + column) % 2 == 0) {
                    fill(c, column * 90 + t * 40 % 180 - 90, row * 90, column * 90 + t * 40 % 180, row * 90 + 90,
                            0x40FFFFFF);
                }
            }
        }
        for (int i = 0; i < 9; i++) piece(c, i % 4, 50 + i * 80, 720 - (i % 3) * 30, 190, 0x99111111);
        words(c, "♔♞♕♝♜♟", 340, 130, 80, 0x99FFFFFF, false);
        c.restore();
    }

    /** 6: standing in the spiral of clocks while cards fly. */
    private void clocks(Canvas c, float t) {
        fill(c, 0, 0, 720, 720, 0xFFBFBFBF);
        c.save();
        c.rotate(t * 70, 420, 300);
        for (int i = 0; i < 6; i++) {
            float r = 520 * (float) Math.pow(0.66, i);
            c.rotate(31, 420, 300);
            clock(c, 420 + i * 14, 300, r, t);
        }
        c.restore();
        c.save();
        c.rotate((float) Math.sin(t * 3) * 7, 360, 700);
        man(c, 330 + t * 50, 790, 640, STAND);
        c.restore();
        Random cards = new Random(9);
        for (int i = 0; i < 9; i++) {
            float x = (cards.nextInt(720) + t * (160 + cards.nextInt(220))) % 820 - 50;
            float y = (cards.nextInt(720) + t * (cards.nextInt(400) - 200) + 720) % 720;
            c.save();
            c.rotate(cards.nextInt(360) + t * 300, x, y);
            paint.setColor(WHITE);
            c.drawRoundRect(new RectF(x - 24, y - 34, x + 24, y + 34), 7, 7, paint);
            words(c, i % 2 == 0 ? "♠" : "♦", x, y + 14, 38, i % 2 == 0 ? BLACK : 0xFF777777, false);
            c.restore();
        }
    }

    /** 7: falling across the great dial among black pieces. */
    private void falling(Canvas c, float t) {
        fill(c, 0, 0, 720, 720, 0xFFD6D6D6);
        c.save();
        c.rotate(-t * 22, 360, 360);
        clock(c, 360, 360, 470, t * 3);
        clock(c, 360, 360, 240, -t * 2);
        c.restore();
        for (int i = 0; i < 6; i++) {
            float x = 90 + i * 115 + (float) Math.sin(t * 2 + i) * 18;
            float y = (i * 260 + 90 - t * 70 + 720) % 800 - 20;
            c.save();
            c.rotate(i * 55 + t * (i % 2 == 0 ? 35 : -35), x, y - 70);
            piece(c, i % 4, x, y, 150, 0xFF151515);
            c.restore();
        }
        c.save();
        float drift = (float) Math.sin(t * 2.5f) * 14;
        c.rotate(72 + t * 7, 360, 370);
        man(c, 360 + drift, 680, 600, REACH);
        c.restore();
    }

    /** 8: cut out against the dark, pointing. */
    private void pointing(Canvas c, float t) {
        float light = Math.max(0, t - 0.5f);
        circle(c, 640, 120, 300, (int) (Math.min(1, light) * 40) << 24 | 0xFFFFFF);
        words(c, "C H E S S", 540, 420, 54, (int) (Math.min(1, light) * 90) << 24 | 0xFFFFFF, false);
        piece(c, 2, 620, 720, 260, (int) (Math.min(1, light) * 70) << 24 | 0xFFFFFF);
        man(c, 250 + t * 20, 760, 600, POINT);
    }

    /** 9: a tiny hero on a paw before the great rival. */
    private void giant(Canvas c, float t) {
        paint.setShader(new RadialGradient(120, 80, 800, 0xFFAAAAAA, 0xFF141414, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 720, 720, paint);
        paint.setShader(null);
        for (int i = 0; i < 12; i++) {
            piece(c, i % 4, 60 + (i % 4) * 190, 220 + (i / 4) * 210, 130, 0x14000000);
        }
        if (rival != null) {
            c.save();
            float zoom = 1 + t * 0.06f;
            c.scale(zoom, zoom, 720, 720);
            Path cut = new Path();
            cut.addOval(new RectF(320, 40, 800, 660), Path.Direction.CW);
            c.clipPath(cut);
            c.drawBitmap(rival, null, new RectF(250, 30, 880, 660), grey);
            c.restore();
        }
        // the paw that holds him up
        paint.setColor(0xFFE4E4E4);
        c.drawOval(new RectF(20, 560, 270, 650), paint);
        c.drawOval(new RectF(-90, 590, 100, 760), paint);
        for (int i = 0; i < 4; i++) circle(c, 80 + i * 55, 575 + Math.abs(i - 1) * 8, 30, 0xFFE4E4E4);
        man(c, 150, 585, 330, POINT);
    }

    /** 10 and 11: the bow, first alone, then over a collage. */
    private void bow(Canvas c, float t, boolean collage) {
        if (collage) {
            c.save();
            c.rotate(-4 + t * 5, 360, 360);
            float drift = t * 30;
            for (int i = 0; i < 24; i++) {
                if ((i / 4 + i) % 2 == 0) fill(c, (i % 4) * 75 - 20, 560 + (i / 4) * 45, (i % 4) * 75 + 55,
                        605 + (i / 4) * 45, 0x66FFFFFF);
            }
            frame(c, 420, -30 + drift, 660, 150 + drift, 0xFF2A2A2A, 0xFF8A8A8A);
            piece(c, 1, 100, 250 - drift, 260, 0xFF3C3C3C);
            piece(c, 2, 620, 720 - drift, 230, 0xFF333333);
            piece(c, 3, 60, 520 + drift, 200, 0xFF2E2E2E);
            clock(c, 650, 300, 70, t * 4);
            String[] said = {"ХОРОШАЯ", "ПАРТИЯ —", "КОГДА", "СОПЕРНИК", "ИГРАЕТ", "КРАСИВО"};
            for (int i = 0; i < said.length; i++) {
                words(c, said[i], 585, 330 + i * 42 - drift / 2, 40, 0xFF9C9C9C, false);
            }
            words(c, "C H E S S", 560, 670, 44, 0xFF888888, false);
            words(c, "Mittens", 110, 90 + drift, 54, 0xFF777777, false);
            c.restore();
        }
        float down = Math.min(1, t * 2.5f);
        man(c, 360, 690, 600, collage ? 1 + BOW : BOW * down + 1 - down > 0.5f ? BOW : STAND);
    }

    /** 12: the rival in a golden frame, and the winner rising into colour. */
    private void finale(Canvas c, float t) {
        float up = Math.max(0, Math.min(1, (t - 1.2f) / 1.4f));
        up = up * up * (3 - 2 * up);
        if (up > 0) {
            for (int row = 0; row < 7; row++) {
                float a = row / 7f, b = (row + 1) / 7f;
                float ya = 500 + 220 * a * a, yb = 500 + 220 * b * b, wa = 40 + 130 * a, wb = 40 + 130 * b;
                for (int column = -7; column <= 7; column++) {
                    if ((column + row & 1) != 0) continue;
                    Path tile = new Path();
                    tile.moveTo(360 + column * wa, ya);
                    tile.lineTo(360 + (column + 1) * wa, ya);
                    tile.lineTo(360 + (column + 1) * wb, yb);
                    tile.lineTo(360 + column * wb, yb);
                    tile.close();
                    paint.setColor((int) (up * 200) << 24 | 0xE0E0E0);
                    c.drawPath(tile, paint);
                }
            }
        }
        float w = 250 - up * 100, cx = 360 - up * 100, top = 110 - up * 90 + (float) Math.sin(t) * 4;
        RectF picture = new RectF(cx - w / 2, top, cx + w / 2, top + w * 1.38f);
        if (rival != null) {
            fill(c, picture.left, picture.top, picture.right, picture.bottom, 0xFF303030);
            c.save();
            c.clipRect(picture);
            float zoom = picture.height();
            c.drawBitmap(rival, null, new RectF(cx - zoom / 2, top, cx + zoom / 2, top + zoom), grey);
            c.restore();
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(6);
        paint.setColor(GOLD);
        c.drawRect(picture, paint);
        paint.setStyle(Paint.Style.FILL);
        if (up > 0) {
            float zoom = 1 + Math.max(0, t - 2.6f) * 0.05f;
            c.save();
            c.scale(zoom, zoom, 500, 720);
            colour = true;
            float bx = 520 - (1 - up) * -90, feet = 940 + (1 - up) * 420;
            man(c, bx, feet, 660, REACH_OUT);
            hand(c, bx + 165, feet - 285, 2.2f, -8);
            colour = false;
            c.restore();
        }
    }

    // ---------------------------------------------------------------- the hero

    private static final int STAND = 0, POINT = 1, REACH = 2, BOW = 3, REACH_OUT = 4;
    private boolean colour;

    /** A man in a suit whose head is the player's avatar, cut out with a white edge. */
    private void man(Canvas c, float x, float feet, float tall, int pose) {
        if (pose > REACH_OUT) pose = BOW;
        if (tall > 0) {
            body(c, x, feet, tall / 600f, pose, true);
            body(c, x, feet, tall / 600f, pose, false);
        }
    }

    private void body(Canvas c, float x, float feet, float s, int pose, boolean edge) {
        float g = edge ? 14 : 0;
        int suit = edge ? WHITE : colour ? 0xFF4A5670 : 0xFF5C5C5C;
        int legs = edge ? WHITE : colour ? 0xFF3E475C : 0xFF4A4A4A;
        int shirt = edge ? WHITE : 0xFFDDDDDD;
        int skin = edge ? WHITE : colour ? 0xFFE7B48F : 0xFFBDBDBD;
        c.save();
        c.translate(x, feet);
        c.scale(s, s);
        line(c, -34, -270, -46, -18, 52 + g, legs);
        line(c, 34, -270, 50, -18, 52 + g, legs);
        line(c, -46, -14, -74, -8, 30 + g, edge ? WHITE : BLACK);
        line(c, 50, -14, 80, -8, 30 + g, edge ? WHITE : BLACK);
        c.save();
        if (pose == BOW) c.rotate(24, 0, -270);
        Path jacket = new Path();
        jacket.moveTo(-78, -440);
        jacket.quadTo(0, -478, 78, -440);
        jacket.lineTo(66, -250);
        jacket.lineTo(-66, -250);
        jacket.close();
        if (edge) stroke(c, jacket, g, WHITE);
        paint.setColor(suit);
        c.drawPath(jacket, paint);
        if (!edge) {
            Path front = new Path();
            front.moveTo(-28, -456);
            front.lineTo(28, -456);
            front.lineTo(0, -340);
            front.close();
            paint.setColor(shirt);
            c.drawPath(front, paint);
            line(c, 0, -446, 0, -360, 15, colour ? 0xFF33415F : 0xFF303030);
            line(c, -28, -456, -6, -330, 6, 0xFF222222);
            line(c, 28, -456, 6, -330, 6, 0xFF222222);
            circle(c, 0, -310, 6, 0xFF1C1C1C);
        }
        float[][] arms; // shoulder, elbow, hand for each arm
        if (pose == POINT) {
            arms = new float[][] {{-66, -424, -90, -340, -70, -270}, {66, -424, 108, -352, 176, -388}};
        } else if (pose == REACH) {
            arms = new float[][] {{-66, -424, -150, -440, -196, -510}, {66, -424, 148, -414, 220, -470}};
        } else if (pose == REACH_OUT) {
            arms = new float[][] {{-66, -424, -100, -330, -92, -240}, {66, -424, 140, -380, 118, -372}};
        } else if (pose == BOW) {
            arms = new float[][] {{-66, -424, -96, -340, -10, -372}, {66, -424, 92, -336, 72, -250}};
        } else {
            arms = new float[][] {{-66, -424, -96, -340, -86, -260}, {66, -424, 96, -340, 86, -260}};
        }
        for (float[] arm : arms) {
            line(c, arm[0], arm[1], arm[2], arm[3], 40 + g, suit);
            line(c, arm[2], arm[3], arm[4], arm[5], 34 + g, suit);
            circle(c, arm[4], arm[5], 19 + g / 2, skin);
        }
        if (pose == POINT) line(c, 184, -392, 232, -404, 13 + g, skin);
        line(c, 0, -470, 0, -448, 36 + g, skin);
        if (edge) circle(c, 0, -530, 82, WHITE);
        else head(c, 0, -530, 74, colour ? paint : grey, 255);
        c.restore();
        c.restore();
    }

    private void head(Canvas c, float x, float y, float r, Paint with, int alpha) {
        if (face == null) {
            circle(c, x, y, r, 0xFF888888);
            return;
        }
        Path round = new Path();
        round.addCircle(x, y, r, Path.Direction.CW);
        c.save();
        c.clipPath(round);
        with.setColor(0xFFFFFFFF);
        with.setAlpha(alpha);
        c.drawBitmap(face, null, new RectF(x - r, y - r, x + r, y + r), with);
        with.setAlpha(255);
        c.restore();
    }

    private void hand(Canvas c, float x, float y, float s, float turn) {
        int skin = colour ? 0xFFE7B48F : 0xFFC6C6C6;
        c.save();
        c.translate(x, y);
        c.rotate(turn);
        c.scale(s, s);
        for (int pass = 0; pass < 2; pass++) {
            float g = pass == 0 ? 9 : 0;
            int tone = pass == 0 ? WHITE : skin;
            circle(c, 0, 0, 30 + g / 2, tone);
            for (int i = 0; i < 4; i++) {
                double a = Math.toRadians(-125 + i * 25);
                line(c, (float) Math.cos(a) * 20, (float) Math.sin(a) * 20,
                        (float) Math.cos(a) * 68, (float) Math.sin(a) * 68, 15 + g, tone);
            }
            line(c, 18, 8, 56, -4, 17 + g, tone);
        }
        c.restore();
    }

    // ---------------------------------------------------------------- props

    /** 0 pawn, 1 knight, 2 king, 3 rook; standing on (x, y). */
    private void piece(Canvas c, int kind, float x, float y, float tall, int tone) {
        c.save();
        c.translate(x, y);
        c.scale(tall / 100f, tall / 100f);
        Path p = new Path();
        p.addRoundRect(new RectF(-30, -10, 30, 0), 4, 4, Path.Direction.CW);
        Path body = new Path();
        if (kind == 0) {
            body.moveTo(-22, -9);
            body.quadTo(-8, -30, -8, -50);
            body.lineTo(8, -50);
            body.quadTo(8, -30, 22, -9);
            body.close();
            p.addCircle(0, -62, 16, Path.Direction.CW);
        } else if (kind == 1) {
            body.moveTo(-22, -9);
            body.cubicTo(-18, -45, 0, -45, -8, -55);
            body.lineTo(-30, -48);
            body.lineTo(-34, -60);
            body.lineTo(-8, -88);
            body.lineTo(0, -98);
            body.lineTo(6, -88);
            body.cubicTo(34, -74, 30, -35, 22, -9);
            body.close();
        } else if (kind == 2) {
            body.moveTo(-22, -9);
            body.quadTo(-6, -40, -18, -70);
            body.lineTo(18, -70);
            body.quadTo(6, -40, 22, -9);
            body.close();
            p.addRect(-4, -100, 4, -69, Path.Direction.CW);
            p.addRect(-12, -92, 12, -84, Path.Direction.CW);
        } else {
            body.addRect(-18, -66, 18, -9, Path.Direction.CW);
            for (int i = -1; i <= 1; i++) p.addRect(i * 18 - 6, -84, i * 18 + 6, -70, Path.Direction.CW);
            p.addRect(-24, -72, 24, -64, Path.Direction.CW);
        }
        paint.setColor(tone);
        c.drawPath(p, paint);
        c.drawPath(body, paint);
        c.restore();
    }

    private void clock(Canvas c, float x, float y, float r, float t) {
        circle(c, x, y, r, 0xFF222222);
        circle(c, x, y, r * 0.95f, 0xFFE6E6E6);
        circle(c, x, y, r * 0.7f, 0xFF555555);
        circle(c, x, y, r * 0.68f, 0xFFDADADA);
        String[] hours = {"XII", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI"};
        for (int i = 0; i < 12; i++) {
            c.save();
            c.rotate(i * 30, x, y);
            words(c, hours[i], x, y - r * 0.76f, r * 0.13f, 0xFF1A1A1A, false);
            c.restore();
        }
        for (int i = 0; i < 60; i++) {
            double a = i * Math.PI / 30;
            line(c, x + (float) Math.cos(a) * r * 0.6f, y + (float) Math.sin(a) * r * 0.6f,
                    x + (float) Math.cos(a) * r * 0.66f, y + (float) Math.sin(a) * r * 0.66f, 2, 0xFF333333);
        }
        line(c, x, y, x + (float) Math.sin(t) * r * 0.55f, y - (float) Math.cos(t) * r * 0.55f, r * 0.02f + 2, BLACK);
        line(c, x, y, x + (float) Math.sin(t / 4) * r * 0.35f, y - (float) Math.cos(t / 4) * r * 0.35f,
                r * 0.035f + 2, BLACK);
    }

    private void stars(Canvas c, float t) {
        Random sky = new Random(3);
        for (int i = 0; i < 130; i++) {
            float x = sky.nextInt(720), y = (sky.nextInt(720) + t * (4 + i % 12)) % 720;
            circle(c, x, y, i % 17 == 0 ? 5 : 1 + sky.nextFloat() * 2,
                    (int) (150 + 100 * Math.abs(Math.sin(t * 3 + i))) << 24 | 0xFFFFFF);
        }
    }

    private void planet(Canvas c, float x, float y, float r, float t) {
        Path ball = new Path();
        ball.addCircle(x, y, r, Path.Direction.CW);
        c.save();
        c.clipPath(ball);
        circle(c, x, y, r, 0xFF2D5C94);
        Random land = new Random(11);
        for (int i = 0; i < 26; i++) {
            float lx = ((land.nextFloat() * 3 + t * 0.35f) % 3 - 1.5f) * r, ly = (land.nextFloat() * 2 - 1) * r;
            float w = (0.12f + land.nextFloat() * 0.3f) * r;
            paint.setColor(i % 3 == 0 ? 0xCC5E8B54 : i % 3 == 1 ? 0xB3FFFFFF : 0x887FB2D9);
            c.drawOval(new RectF(x + lx - w, y + ly - w * 0.35f, x + lx + w, y + ly + w * 0.35f), paint);
        }
        paint.setShader(new RadialGradient(x - r * 0.4f, y - r * 0.4f, r * 1.7f, 0x00000000, 0xDD000000,
                Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, paint);
        paint.setShader(null);
        c.restore();
    }

    private void frame(Canvas c, float l, float t, float r, float b, int inside, int edge) {
        fill(c, l, t, r, b, edge);
        fill(c, l + 9, t + 9, r - 9, b - 9, inside);
        fill(c, l + 20, t + 20, r - 20, b - 20, 0xFFC9C9C9);
    }

    private void blot(Canvas c, float x, float y, float r, int tone, int seed) {
        Random spread = new Random(seed);
        for (int i = 0; i < 24; i++) {
            circle(c, x + spread.nextInt((int) r) - r / 2, y + spread.nextInt((int) r) - r / 2,
                    6 + spread.nextInt((int) r / 3), tone);
        }
    }

    /** Ragged black and white for a change of scene. */
    private void tear(Canvas c) {
        for (int i = 0; i < 26; i++) {
            Path p = new Path();
            float x = noise.nextInt(820) - 100, y = noise.nextInt(720);
            p.moveTo(x, y + 90);
            p.lineTo(x + 90 + noise.nextInt(160), y - 120 - noise.nextInt(120));
            p.lineTo(x + 40 + noise.nextInt(120), y + noise.nextInt(60));
            p.close();
            paint.setColor(i % 4 == 0 ? WHITE : BLACK);
            c.drawPath(p, paint);
        }
    }

    /** Grain and darkened corners over every frame. */
    private void finish(Canvas c) {
        for (int i = 0; i < 500; i++) {
            float x = noise.nextInt(720), y = noise.nextInt(720);
            fill(c, x, y, x + 2, y + 2, noise.nextBoolean() ? 0x30FFFFFF : 0x30000000);
        }
        paint.setShader(new RadialGradient(360, 360, 520, new int[] {0x00000000, 0x00000000, 0xAA000000},
                new float[] {0f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 720, 720, paint);
        paint.setShader(null);
    }

    /**
     * The song's words are kept beside the track, out of the repository: one phrase to a line, as
     * "start end gold WORD@time WORD@time". A build without the file has no captions.
     */
    private void readWords() {
        try (InputStream in = getContext().getAssets().open("kitsutube/game_edit.txt")) {
            for (String line : new String(in.readAllBytes(), "UTF-8").split("\n")) {
                String[] parts = line.trim().split(" ");
                if (parts.length > 3) phrases.add(parts);
            }
        } catch (Exception none) {
            android.util.Log.i("KitsuTube", "edit: no words, " + none);
        }
    }

    /** Each word comes up as it is sung; the phrase is laid out whole, so nothing shifts. */
    private void caption(Canvas c, float t) {
        for (String[] phrase : phrases) {
            if (t < Float.parseFloat(phrase[0]) || t >= Float.parseFloat(phrase[1])) continue;
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC));
            paint.setTextSize(36);
            float space = paint.measureText(" "), wide = -space;
            for (int i = 3; i < phrase.length; i++) {
                wide += paint.measureText(phrase[i].substring(0, phrase[i].indexOf('@'))) + space;
            }
            float shrink = Math.min(1, 680 / wide), x = 360 - wide / 2;
            c.save();
            c.scale(shrink, shrink, 360, 680);
            fill(c, x - 14, 654, x + wide + 14, 706, 0xEE0A0A0A);
            for (int i = 3; i < phrase.length; i++) {
                int at = phrase[i].indexOf('@');
                String word = phrase[i].substring(0, at);
                float since = t - Float.parseFloat(phrase[i].substring(at + 1));
                paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC));
                paint.setTextSize(36);
                float own = paint.measureText(word);
                if (since >= 0) {
                    float pop = 1 + Math.max(0, 0.12f - since) * 2;
                    c.save();
                    c.scale(pop, pop, x + own / 2, 680);
                    words(c, word, x + own / 2, 693, 36, "1".equals(phrase[2]) ? 0xFFFFD84A : WHITE, true);
                    c.restore();
                }
                x += own + space;
            }
            c.restore();
        }
    }

    // ---------------------------------------------------------------- strokes

    private void fill(Canvas c, float l, float t, float r, float b, int tone) {
        paint.setColor(tone);
        c.drawRect(l, t, r, b, paint);
    }

    private void circle(Canvas c, float x, float y, float r, int tone) {
        paint.setColor(tone);
        c.drawCircle(x, y, r, paint);
    }

    private void line(Canvas c, float x, float y, float x2, float y2, float wide, int tone) {
        paint.setColor(tone);
        paint.setStrokeWidth(wide);
        paint.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(x, y, x2, y2, paint);
    }

    private void stroke(Canvas c, Path p, float wide, int tone) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(wide);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(tone);
        c.drawPath(p, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void words(Canvas c, String text, float x, float y, float size, int tone, boolean slanted) {
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, slanted ? Typeface.BOLD_ITALIC : Typeface.BOLD));
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(tone);
        c.drawText(text, x, y, paint);
    }
}
