/*
 * KitsuTube (GPL-3.0). Letters rise into place as they are typed.
 */
package cat.kitsune.tube;

import android.animation.ValueAnimator;
import android.text.Editable;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextWatcher;
import android.text.style.CharacterStyle;
import android.text.style.UpdateAppearance;
import android.view.View;
import android.widget.EditText;

import java.util.WeakHashMap;

final class Typing implements TextWatcher {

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
        if (added < 1 || added > 2 || !field.hasFocus() || !Style.prefs(field.getContext()).getBoolean("typing", true)) {
            return;
        }
        Editable all = field.getText();
        int from = start + before, to = start + count;
        if (to > all.length()) return;
        Rise rise = new Rise();
        all.setSpan(rise, from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ValueAnimator run = ValueAnimator.ofFloat(0f, 1f);
        run.setDuration(220);
        run.addUpdateListener(step -> {
            int a = all.getSpanStart(rise), b = all.getSpanEnd(rise);
            if (a < 0) {
                run.cancel();
                return;
            }
            rise.at = (float) step.getAnimatedValue();
            // setting the span again is what makes the field draw it anew
            if (rise.at < 1f) all.setSpan(rise, a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            else all.removeSpan(rise);
        });
        run.start();
    }

    @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
    @Override public void afterTextChanged(Editable text) {}

    private static final class Rise extends CharacterStyle implements UpdateAppearance {
        float at;

        @Override
        public void updateDrawState(TextPaint paint) {
            paint.setAlpha((int) (paint.getAlpha() * at));
            paint.baselineShift += (int) ((1 - at) * paint.getTextSize() * 0.6f);
        }
    }
}
