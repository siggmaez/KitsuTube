/*
 * KitsuTube (GPL-3.0). The word of a status ("VIP", "Premium") as a small filled label after a
 * channel's name and badges. It stays inside the line's own height: YouTube's rows are of a fixed
 * height, and anything put over or under a name is cut off.
 */
package cat.kitsune.tube;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.style.ReplacementSpan;

final class Title extends ReplacementSpan {

    private final String word;

    Title(String word) {
        this.word = word.toUpperCase(java.util.Locale.ROOT);
    }

    private static Paint letters(Paint p) {
        Paint letters = new Paint(Paint.ANTI_ALIAS_FLAG);
        letters.setTextSize(p.getTextSize() * 0.68f);
        letters.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        letters.setTextAlign(Paint.Align.CENTER);
        letters.setLetterSpacing(0.04f);
        return letters;
    }

    private float width(Paint p) {
        return letters(p).measureText(word) + p.getTextSize() * 0.7f;
    }

    @Override
    public int getSize(Paint p, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
        if (fm != null) p.getFontMetricsInt(fm);
        return Math.round(width(p));
    }

    @Override
    public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y,
                     int bottom, Paint p) {
        float size = p.getTextSize();
        RectF pill = new RectF(x, y - size * 0.86f, x + width(p), y + size * 0.14f);
        boolean vip = word.equals("VIP");
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new LinearGradient(pill.left, pill.top, pill.right, pill.bottom,
                vip ? 0xFFFFD54F : 0xFF7C4DFF, vip ? 0xFFFFA000 : 0xFFE040FB, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(pill, pill.height() / 2, pill.height() / 2, fill);
        Paint letters = letters(p);
        letters.setColor(vip ? 0xFF3E2700 : 0xFFFFFFFF);
        canvas.drawText(word, pill.centerX(), pill.centerY() - (letters.ascent() + letters.descent()) / 2, letters);
    }
}
