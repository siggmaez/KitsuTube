/*
 * KitsuTube (GPL-3.0). The word of a status ("VIP", "Premium") by a channel's name: over it under
 * videos and in comments, under it in the channel's profile. It is drawn with the name's first
 * letter, so the text stays one text and only its line grows.
 */
package cat.kitsune.tube;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.style.ReplacementSpan;

import java.util.regex.Pattern;

final class Title extends ReplacementSpan {

    // a profile's line says how many subscribers or videos the channel has, or offers to open it
    private static final Pattern PROFILE = Pattern.compile(
            "subscriber|\\bvideos?\\b|view channel|подписчик|\\bвидео\\b|посмотреть канал"
                    + "|підписник|переглянути канал|жазылушы|бейне|арнаны көру",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private final String word;
    private final boolean below;

    Title(String word, boolean below) {
        this.word = word;
        this.below = below;
    }

    /** Whether the line with the name is the profile's: a handle alone, or with the channel's counts. */
    static boolean belongsBelow(String line) {
        String bare = line.trim();
        return (bare.startsWith("@") && bare.indexOf(' ') < 0) || PROFILE.matcher(bare).find();
    }

    private static Paint small(Paint p) {
        Paint small = new Paint(p);
        small.setTextSize(p.getTextSize() * 0.75f);
        small.setTypeface(Typeface.create(p.getTypeface(), Typeface.BOLD));
        small.setUnderlineText(false);
        return small;
    }

    @Override
    public int getSize(Paint p, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
        if (fm != null) {
            p.getFontMetricsInt(fm);
            int more = Math.round(small(p).getFontSpacing());
            if (below) {
                fm.descent += more;
                fm.bottom += more;
            } else {
                fm.ascent -= more;
                fm.top -= more;
            }
        }
        return Math.round(p.measureText(text, start, end));
    }

    @Override
    public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y,
                     int bottom, Paint p) {
        canvas.drawText(text, start, end, x, y, p);
        Paint small = small(p);
        small.setColor(word.equals("VIP") ? 0xFFF2A900 : 0xFFA970FF);
        float line = below ? y + p.descent() - small.ascent() : y + p.ascent() - small.descent();
        canvas.drawText(word, x, line, small);
    }
}
