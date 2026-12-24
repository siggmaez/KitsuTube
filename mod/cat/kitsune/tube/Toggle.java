/*
 * KitsuTube (GPL-3.0). An on/off switch.
 */
package cat.kitsune.tube;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

final class Toggle extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float unit;
    private boolean on;
    private float slide;

    Toggle(Context context, boolean on) {
        super(context);
        this.on = on;
        this.slide = on ? 1 : 0;
        this.unit = context.getResources().getDisplayMetrics().density;
    }

    void set(boolean value) {
        if (value == on) return;
        on = value;
        ObjectAnimator.ofFloat(this, "slide", slide, value ? 1 : 0).setDuration(220).start();
    }

    /** Used by the animator. */
    public void setSlide(float value) {
        slide = value;
        invalidate();
    }

    @Override
    protected void onMeasure(int width, int height) {
        setMeasuredDimension(Math.round(52 * unit), Math.round(32 * unit));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        boolean terminal = Style.get(getContext()) == Style.TERMINAL;
        float w = getWidth(), h = getHeight();
        float corner = terminal ? 3 * unit : h / 2;
        // Material 3: off is an outlined track with a small knob, on is filled with a large ticked one
        boolean night = Style.night(getContext());
        int accent = Style.accent(getContext()), line = night ? 0xFF938F99 : 0xFF79747E;
        int off = night ? 0xFF36343B : 0xFFE6E0E9;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Style.mix(off, accent, slide));
        canvas.drawRoundRect(0, 0, w, h, corner, corner, paint);
        if (slide < 1) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2 * unit);
            paint.setColor(line);
            paint.setAlpha(Math.round(255 * (1 - slide)));
            canvas.drawRoundRect(unit, unit, w - unit, h - unit, corner, corner, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        float knob = (8 + 4 * slide) * unit, x = h / 2 + (w - h) * slide;
        paint.setColor(Style.mix(line, Style.onAccent(getContext()), slide));
        if (terminal) canvas.drawRect(x - knob, h / 2 - knob, x + knob, h / 2 + knob, paint);
        else canvas.drawCircle(x, h / 2, knob, paint);
        if (slide > 0.5f) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2 * unit);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(accent);
            paint.setAlpha(Math.round(255 * (slide - 0.5f) * 2));
            canvas.drawLine(x - 4.5f * unit, h / 2, x - 1.5f * unit, h / 2 + 3 * unit, paint);
            canvas.drawLine(x - 1.5f * unit, h / 2 + 3 * unit, x + 4.5f * unit, h / 2 - 3.5f * unit, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.Switch");
        info.setCheckable(true);
        info.setChecked(on);
    }
}
