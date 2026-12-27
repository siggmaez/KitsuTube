/*
 * KitsuTube (GPL-3.0). Fonts from the person's own files, and the emoji font.
 */
package cat.kitsune.tube;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.icu.lang.UCharacter;
import android.icu.lang.UProperty;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.TextPaint;
import android.text.style.MetricAffectingSpan;
import android.text.style.TypefaceSpan;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Arrays;

final class Letters {

    static final String TEXT = "kitsutube_fonts", EMOJI = "kitsutube_emoji";
    static final String[] EMOJI_NAMES = {"Системные", "Noto Color (Google)", "Twemoji", "Noto чёрно-белые"};
    static final String[] EMOJI_KEYS = {"", "asset:noto.ttf", "asset:twemoji.ttf", "asset:mono.ttf"};
    private static final long LIMIT = 128L << 20;

    private static String faceOf, emojiOf;
    private static Typeface face, emoji;
    /** The emoji font the running app was started with; null leaves the phone's own. */
    private static Typeface running;
    /** The text font the running app was started with; null leaves YouTube's own. */
    private static Typeface words;

    static File[] list(Context c, String folder) {
        File[] files = new File(c.getFilesDir(), folder).listFiles();
        if (files == null) return new File[0];
        Arrays.sort(files);
        return files;
    }

    // ------------------------------------------------------------------ text

    /** The chosen font file, or null. It gives way when one of the built-in fonts is chosen elsewhere. */
    static File chosen(Context c) {
        String name = Style.prefs(c).getString("font_file", "");
        if (name.isEmpty() || Style.prefs(c).getInt("font_was", 0) != Style.fontChoice(c)) return null;
        File file = new File(new File(c.getFilesDir(), TEXT), name);
        return file.isFile() ? file : null;
    }

    static void choose(Context c, String name) {
        Style.prefs(c).edit().putString("font_file", name).putInt("font_was", Style.fontChoice(c)).apply();
    }

    static synchronized Typeface face(Context c) {
        File file = chosen(c);
        if (file == null) return null;
        if (!file.getPath().equals(faceOf)) {
            faceOf = file.getPath();
            face = build(file);
        }
        return face;
    }

    static String label(Context c) {
        File file = chosen(c);
        return file == null ? Style.FONT_NAMES[Style.fontChoice(c)] : title(file);
    }

    static String title(File file) {
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static Typeface build(File file) {
        try {
            return new Typeface.Builder(file).build();
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    // ----------------------------------------------------------------- emoji

    static String emojiKey(Context c) {
        return Style.prefs(c).getString("emoji_font", "");
    }

    static synchronized Typeface emoji(Context c) {
        String key = emojiKey(c);
        if (!key.equals(emojiOf)) {
            emojiOf = key;
            emoji = null;
            try {
                if (key.startsWith("asset:")) {
                    emoji = new Typeface.Builder(c.getAssets(), "kitsutube/emoji/" + key.substring(6)).build();
                } else if (key.startsWith("file:")) {
                    File file = new File(new File(c.getFilesDir(), EMOJI), key.substring(5));
                    if (file.isFile()) emoji = build(file);
                }
            } catch (RuntimeException unreadable) {
                emoji = null;
            }
        }
        return emoji;
    }

    static void start(Context c, Typeface text) {
        words = text;
        running = emoji(c);
    }

    /** Whether YouTube's texts are to be changed at all. */
    static boolean dresses() {
        return words != null || running != null;
    }

    /** For YouTube's texts, the feed's included: see Badges. */
    static CharSequence dress(CharSequence text) {
        if (words != null && text != null && text.length() > 0) {
            SpannableStringBuilder with = new SpannableStringBuilder(text);
            with.setSpan(new Face(words), 0, with.length(), Spannable.SPAN_INCLUSIVE_INCLUSIVE);
            text = with;
        }
        // after the font, so that the emoji keep theirs
        return emojify(text, running);
    }

    /**
     * The chosen font in place of whichever the text was to be drawn with. Set last, so it also
     * outranks the fonts YouTube's own spans and paints ask for; their weight and slant stay.
     */
    private static final class Face extends MetricAffectingSpan {
        private final Typeface family;

        Face(Typeface family) {
            this.family = family;
        }

        @Override
        public void updateMeasureState(TextPaint paint) {
            apply(paint);
        }

        @Override
        public void updateDrawState(TextPaint paint) {
            apply(paint);
        }

        private void apply(TextPaint paint) {
            Typeface old = paint.getTypeface();
            if (old == Typeface.MONOSPACE) return;
            paint.setTypeface(Typeface.create(family, old == null ? 400 : old.getWeight(),
                    old != null && old.isItalic()));
        }
    }

    static CharSequence emojify(CharSequence text, Typeface font) {
        if (font == null || text == null || text.length() == 0) return text;
        java.util.List<int[]> runs = EmojiRuns.find(text,
                c -> UCharacter.hasBinaryProperty(c, UProperty.EMOJI_PRESENTATION));
        if (runs.isEmpty()) return text;
        SpannableStringBuilder with = new SpannableStringBuilder(text);
        for (int[] run : runs) {
            with.setSpan(new TypefaceSpan(font), run[0], run[1], Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return with;
    }

    // ---------------------------------------------------------------- import

    /** Keeps a copy of the picked font; returns its file name. Say why it cannot be, in words for the person. */
    static String add(Context c, Uri from, String folder) throws IOException {
        File into = new File(c.getFilesDir(), folder);
        into.mkdirs();
        File part = new File(c.getCacheDir(), "font.part");
        try {
            copy(c, from, part, LIMIT);
            byte[] head = new byte[4];
            try (InputStream in = Files.newInputStream(part.toPath())) {
                if (in.read(head) != 4) throw new IOException("Это не файл шрифта");
            }
            String magic = new String(head, java.nio.charset.StandardCharsets.ISO_8859_1);
            String ending;
            if (magic.equals("\0\1\0\0") || magic.equals("true")) ending = ".ttf";
            else if (magic.equals("OTTO")) ending = ".otf";
            else if (magic.equals("ttcf")) ending = ".ttc";
            else if (magic.equals("wOFF")) {
                if (part.length() > 32 << 20) throw new IOException("Файл слишком большой");
                byte[] plain = Woff.unpack(Files.readAllBytes(part.toPath()));
                Files.write(part.toPath(), plain);
                ending = plain[0] == 'O' ? ".otf" : ".ttf";
            } else if (magic.equals("wOF2")) {
                throw new IOException("WOFF2 Android не читает. Возьмите TTF или OTF");
            } else {
                throw new IOException("Это не файл шрифта. Подходят TTF, OTF, TTC, WOFF");
            }
            try {
                new Font.Builder(part).build();
            } catch (RuntimeException | IOException bad) {
                throw new IOException("Android не смог прочитать этот шрифт");
            }
            String name = name(c, from).replaceAll("\\.[A-Za-z0-9]{1,5}$", "").replaceAll("[/\\\\\\p{Cntrl}]", "");
            if (name.length() > 48) name = name.substring(0, 48);
            if (name.trim().isEmpty() || name.startsWith(".")) name = "font";
            name += ending;
            File file = new File(into, name);
            Files.move(part.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            synchronized (Letters.class) {
                faceOf = emojiOf = null;
            }
            return name;
        } finally {
            part.delete();
        }
    }

    static void copy(Context c, Uri from, File to, long limit) throws IOException {
        try (InputStream in = c.getContentResolver().openInputStream(from);
             OutputStream out = new FileOutputStream(to)) {
            if (in == null) throw new IOException("Файл не открылся");
            byte[] block = new byte[1 << 16];
            long all = 0;
            for (int n; (n = in.read(block)) > 0; ) {
                if ((all += n) > limit) throw new IOException("Файл слишком большой");
                out.write(block, 0, n);
            }
        }
    }

    private static String name(Context c, Uri from) {
        try (Cursor found = c.getContentResolver().query(from,
                new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (found != null && found.moveToFirst() && found.getString(0) != null) return found.getString(0);
        } catch (RuntimeException nameless) {
            // the file still counts
        }
        return "font";
    }
}
