/*
 * KitsuTube (GPL-3.0). A Material 3 Expressive slider: a thick track, parted where the bar of the handle stands.
 */
package cat.kitsune.tube;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

final class Slide extends View {

    interface Moved {
        void to(int value);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float unit;
    private final int from, to;
    private final Moved moved;
    private int value;
    private boolean held;

    Slide(Context context, int value, int from, int to, Moved moved) {
        super(context);
        this.from = from;
        this.to = to;
        this.moved = moved;
        this.value = Math.max(from, Math.min(to, value));
        this.unit = context.getResources().getDisplayMetrics().density;
        setFocusable(true);
    }

    @Override
    protected void onMeasure(int width, int height) {
        setMeasuredDimension(MeasureSpec.getSize(width), Math.round(48 * unit));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), middle = getHeight() / 2f, half = 8 * unit;
        float x = 4 * unit + (w - 8 * unit) * (value - from) / Math.max(1, to - from);
        int accent = Style.accent(getContext()) | 0xFF000000;
        float gap = 8 * unit;
        paint.setColor(accent);
        piece(canvas, 0, x - gap, middle, half, half, 2 * unit);
        paint.setColor(Style.night(getContext()) ? 0xFF3A383F : 0xFFDDD8E3);
        piece(canvas, x + gap, w, middle, half, 2 * unit, half);
        paint.setColor(accent);
        if (w - 6 * unit > x + gap) canvas.drawCircle(w - 8 * unit, middle, 2 * unit, paint);
        float thin = (held ? 1 : 2) * unit;
        canvas.drawRoundRect(x - thin, middle - 22 * unit, x + thin, middle + 22 * unit, thin, thin, paint);
    }

    private void piece(Canvas canvas, float left, float right, float middle, float half, float start, float end) {
        if (right - left < 1) return;
        path.reset();
        path.addRoundRect(left, middle - half, right, middle + half,
                new float[] {start, start, end, end, end, end, start, start}, Path.Direction.CW);
        canvas.drawPath(path, paint);
    }

    private void set(int next) {
        next = Math.max(from, Math.min(to, next));
        if (next == value) return;
        value = next;
        moved.to(value);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        held = action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL;
        // the page does not scroll while the handle is held
        getParent().requestDisallowInterceptTouchEvent(held);
        if (action != MotionEvent.ACTION_CANCEL) {
            set(from + Math.round((to - from) * (event.getX() - 4 * unit) / (getWidth() - 8 * unit)));
        }
        invalidate();
        return true;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent event) {
        if (code == KeyEvent.KEYCODE_DPAD_LEFT) set(value - 1);
        else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) set(value + 1);
        else return super.onKeyDown(code, event);
        return true;
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        info.setContentDescription(String.valueOf(value));
    }
}
