/*
 * KitsuTube (GPL-3.0). An on/off switch. Its knob rides on springs: in Liquid Glass it is a pill that
 * swells into a drop of glass while held or travelling, elsewhere a Material 3 handle that grows.
 */
package cat.kitsune.tube;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

final class Toggle extends View {

    /** A value drawn towards a target by a damped spring. */
    private static final class Spring {
        float at, speed, to;

        Spring(float at) {
            this.at = at;
            this.to = at;
        }

        /** Moves it on by dt seconds; false once it has come to rest. */
        boolean step(float dt, float stiffness, float damping) {
            float brake = 2 * damping * (float) Math.sqrt(stiffness);
            // small steps, so that a late frame cannot throw the spring about
            for (float left = dt; left > 0; left -= 0.004f) {
                float part = Math.min(left, 0.004f);
                speed += ((to - at) * stiffness - speed * brake) * part;
                at += speed * part;
            }
            if (Math.abs(to - at) < 0.002f && Math.abs(speed) < 0.02f) {
                at = to;
                speed = 0;
                return false;
            }
            return true;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path drop = new Path();
    private final float unit;
    private final int style;
    private boolean on, held;
    /** Where the knob is (0 off, 1 on), how far it is lifted, and how far pressed. */
    private final Spring slide, lift, press;
    private long frame;

    Toggle(Context context, boolean on) {
        super(context);
        this.on = on;
        this.style = Style.get(context);
        this.slide = new Spring(on ? 1 : 0);
        this.lift = new Spring(0);
        this.press = new Spring(0);
        this.unit = context.getResources().getDisplayMetrics().density;
    }

    void set(boolean value) {
        if (value == on) return;
        on = value;
        slide.to = value ? 1 : 0;
        wake();
    }

    /** A finger is down on the switch or on its row, or has left. */
    void hold(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) held = true;
        else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) held = false;
        else return;
        wake();
    }

    private void wake() {
        if (frame == 0) frame = System.nanoTime();
        postInvalidateOnAnimation();
    }

    private void advance() {
        if (frame == 0) return;
        long now = System.nanoTime();
        float dt = Math.min((now - frame) / 1e9f, 0.064f);
        frame = now;
        boolean glass = style == Style.LIQUID;
        float stiffness = glass ? 380 : 800, damping = glass ? 0.8f : 0.6f;
        boolean moving = slide.step(dt, stiffness, damping);
        // the drop stays glass for as long as it is held or still far from its place
        lift.to = held || Math.abs(slide.to - slide.at) > 0.12f ? 1 : 0;
        press.to = held ? 1 : 0;
        moving |= lift.step(dt, stiffness, damping);
        moving |= press.step(dt, stiffness, damping);
        if (moving || held) postInvalidateOnAnimation();
        else frame = 0;
    }

    @Override
    protected void onMeasure(int width, int height) {
        // the drop of glass is larger than its track: the view leaves it room
        boolean glass = style == Style.LIQUID;
        setMeasuredDimension(Math.round((glass ? 80 : 52) * unit), Math.round((glass ? 48 : 32) * unit));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        advance();
        if (style == Style.LIQUID) drawGlass(canvas);
        else if (style == Style.TERMINAL) drawSquare(canvas);
        else drawMaterial(canvas);
    }

    private static float between(float from, float to, float part) {
        return from + (to - from) * part;
    }

    private static float within(float value) {
        return Math.max(0, Math.min(1, value));
    }

    private static int faded(int colour, float alpha) {
        return colour & 0x00FFFFFF | Math.round(((colour >>> 24) * within(alpha))) << 24;
    }

    private void drawGlass(Canvas canvas) {
        Context c = getContext();
        boolean night = Style.night(c);
        int accent = Style.accent(c) | 0xFF000000;
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float half = 32 * unit, tall = 14 * unit;
        int track = Style.mix(night ? 0xFF39393D : 0xFFD9D9DE, accent, within(slide.at));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(track);
        canvas.drawRoundRect(cx - half, cy - tall, cx + half, cy + tall, tall, tall, paint);

        float raised = within(lift.at);
        // the faster it travels, the longer and flatter it gets
        float stretch = Math.min(Math.abs(slide.speed) * 0.02f, 0.18f) * raised;
        float w = between(36, 54, raised) * (1 + stretch) * unit;
        float h = between(24, 36, raised) / (1 + stretch) * unit;
        float x = cx + between(-12, 12, slide.at) * unit;
        float left = x - w / 2, right = x + w / 2, top = cy - h / 2, bottom = cy + h / 2, round = h / 2;

        // its shadow, taking the colour of the track as it turns to glass
        paint.setColor(night ? 0xFF2C2C2E : 0xFFF7F7F9);
        paint.setShadowLayer(between(3, 9, raised) * unit, 0, between(1, 3, raised) * unit,
                Style.mix(0x40000000, faded(accent, 0.45f), raised * within(slide.at)));
        canvas.drawRoundRect(left, top, right, bottom, round, round, paint);
        paint.clearShadowLayer();

        if (raised > 0.01f) {
            // through the glass: the track, drawn smaller, as a lens would show it
            drop.rewind();
            drop.addRoundRect(left, top, right, bottom, round, round, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(drop);
            canvas.scale(0.82f, 0.82f, x, cy);
            paint.setColor(faded(track, 0.9f));
            canvas.drawRoundRect(cx - half, cy - tall, cx + half, cy + tall, tall, tall, paint);
            canvas.restore();
        }
        // at rest it is solid white
        paint.setColor(faded(0xFFFFFFFF, 1 - raised));
        canvas.drawRoundRect(left, top, right, bottom, round, round, paint);

        if (raised > 0.01f) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f * unit);
            paint.setColor(faded(Style.mix(0xFF8E8E93, accent, within(slide.at)), 0.55f * raised));
            canvas.drawRoundRect(left, top, right, bottom, round, round, paint);
            paint.setStrokeWidth(unit);
            paint.setColor(faded(0xFFFFFFFF, 0.9f * raised));
            float in = 2 * unit;
            canvas.drawRoundRect(left + in, top + in, right - in, bottom - in, round - in, round - in, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    private void drawMaterial(Canvas canvas) {
        Context c = getContext();
        boolean night = Style.night(c);
        float w = getWidth(), h = getHeight(), on = within(slide.at);
        int accent = Style.accent(c), line = night ? 0xFF938F99 : 0xFF79747E;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Style.mix(night ? 0xFF36343B : 0xFFE6E0E9, accent, on));
        canvas.drawRoundRect(0, 0, w, h, h / 2, h / 2, paint);
        if (on < 1) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2 * unit);
            paint.setColor(faded(line, 1 - on));
            canvas.drawRoundRect(unit, unit, w - unit, h - unit, h / 2, h / 2, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        // 16 off, 24 on, 28 under a finger
        float size = between(between(16, 24, on), 28, within(press.at)) * unit;
        paint.setColor(Style.mix(line, Style.onAccent(c), on));
        canvas.drawCircle(h / 2 + (w - h) * slide.at, h / 2, size / 2, paint);
    }

    private void drawSquare(Canvas canvas) {
        Context c = getContext();
        boolean night = Style.night(c);
        float w = getWidth(), h = getHeight(), on = within(slide.at);
        int accent = Style.accent(c), line = night ? 0xFF938F99 : 0xFF79747E;
        float corner = 3 * unit, knob = (8 + 4 * on) * unit, x = h / 2 + (w - h) * on;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Style.mix(night ? 0xFF36343B : 0xFFE6E0E9, accent, on));
        canvas.drawRoundRect(0, 0, w, h, corner, corner, paint);
        paint.setColor(Style.mix(line, Style.onAccent(c), on));
        canvas.drawRect(x - knob, h / 2 - knob, x + knob, h / 2 + knob, paint);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.Switch");
        info.setCheckable(true);
        info.setChecked(on);
    }
}
