/*
 * KitsuTube (GPL-3.0). Letters rise into place as they are typed.
 */
package cat.kitsune.tube;

import android.animation.ValueAnimator;
import android.content.Context;
import android.text.Editable;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextWatcher;
import android.text.style.CharacterStyle;
import android.text.style.UpdateAppearance;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;

import java.util.WeakHashMap;

final class Typing implements TextWatcher {

    static final String[] STYLES = {"Всплытие", "Падение", "Проявление", "Рост", "Пружина"};

    static boolean on(Context c) { return Style.prefs(c).getBoolean("typing", true); }
    static int style(Context c) {
        int value = Style.prefs(c).getInt("typing_style", 0);
        return value >= 0 && value < STYLES.length ? value : 0;
    }
    /** How long one letter takes, in milliseconds. */
    static int time(Context c) { return Style.prefs(c).getInt("typing_time", 220); }
    /** How far the letter travels or how much it grows, in percent. */
    static int height(Context c) { return Style.prefs(c).getInt("typing_height", 60); }
    static boolean tinted(Context c) { return Style.prefs(c).getBoolean("typing_colour", false); }

    private static final WeakHashMap<View, Boolean> roots = new WeakHashMap<>();
    private static final WeakHashMap<EditText, Boolean> fields = new WeakHashMap<>();

    /** Watches every text field of this window as it gets the cursor. */
    static void attach(View root) {
        if (roots.put(root, true) != null) return;
        root.getViewTreeObserver().addOnGlobalFocusChangeListener((old, now) -> watch(now));
        watch(root.findFocus());
    }

    private static void watch(View view) {
        if (view instanceof EditText && fields.put((EditText) view, true) == null) {
            ((EditText) view).addTextChangedListener(new Typing((EditText) view));
        }
    }

    private final EditText field;

    private Typing(EditText field) {
        this.field = field;
    }

    @Override
    public void onTextChanged(CharSequence text, int start, int before, int count) {
        int added = count - before;
        // typed, not pasted or set by the app
        if (added < 1 || added > 2 || !field.hasFocus() || !on(field.getContext())) {
            return;
        }
        Editable all = field.getText();
        int from = start + before, to = start + count;
        if (to > all.length()) return;
        Context c = field.getContext();
        Rise rise = new Rise(style(c), height(c) / 100f, tinted(c) ? Style.accent(c) | 0xFF000000 : 0);
        all.setSpan(rise, from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ValueAnimator run = ValueAnimator.ofFloat(0f, 1f);
        run.setDuration(time(c));
        if (rise.style == 4) run.setInterpolator(new OvershootInterpolator(3f));
        run.addUpdateListener(step -> {
            int a = all.getSpanStart(rise), b = all.getSpanEnd(rise);
            if (a < 0) {
                run.cancel();
                return;
            }
            rise.at = (float) step.getAnimatedValue();
            // setting the span again is what makes the field draw it anew
            if ((float) step.getAnimatedFraction() < 1f) all.setSpan(rise, a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            else all.removeSpan(rise);
        });
        run.start();
    }

    @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
    @Override public void afterTextChanged(Editable text) {}

    private static final class Rise extends CharacterStyle implements UpdateAppearance {
        final int style, colour;
        private final float far;
        float at;

        Rise(int style, float far, int colour) {
            this.style = style;
            this.far = far;
            this.colour = colour;
        }

        @Override
        public void updateDrawState(TextPaint paint) {
            float done = Math.max(0f, Math.min(1f, at)), left = 1f - at, size = paint.getTextSize();
            if (colour != 0) paint.setColor(Style.mix(colour, paint.getColor(), done));
            paint.setAlpha((int) (paint.getAlpha() * done));
            if (style == 0 || style == 4) paint.baselineShift += (int) (left * size * far);
            else if (style == 1) paint.baselineShift -= (int) (left * size * far);
            else if (style == 3) paint.setTextSize(size * Math.max(0.05f, 1f - left * Math.min(1f, far)));
        }
    }
}
