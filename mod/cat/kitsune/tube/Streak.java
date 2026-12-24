/*
 * KitsuTube (GPL-3.0). Motion blur of the interface: a list that is moving is
 * blurred along the way it moves, the more the faster, and sharpens as it stops.
 */
package cat.kitsune.tube;

import android.content.Context;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

final class Streak implements ViewTreeObserver.OnPreDrawListener {

    static boolean on(Context c) { return Style.prefs(c).getBoolean("motion_blur", false); }
    static int strength(Context c) { return Style.prefs(c).getInt("blur_strength", 35); }
    static int trail(Context c) { return Style.prefs(c).getInt("blur_trail", 50); }

    private static final WeakHashMap<View, Boolean> roots = new WeakHashMap<>();

    static void attach(View root) {
        if (roots.put(root, true) != null) return;
        root.getViewTreeObserver().addOnPreDrawListener(new Streak(root));
    }

    /** What was last seen of one list. */
    private static final class Seen {
        WeakReference<View> child = new WeakReference<>(null);
        int x, y;
        float across, down, setAcross, setDown;
    }

    private final WeakReference<View> root;
    private final WeakHashMap<View, Seen> lists = new WeakHashMap<>();
    private long looked;

    private Streak(View root) {
        this.root = new WeakReference<>(root);
    }

    @Override
    public boolean onPreDraw() {
        View top = root.get();
        if (top == null) return true;
        if (!on(top.getContext())) {
            for (View list : lists.keySet()) list.setRenderEffect(null);
            lists.clear();
            return true;
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (now - looked > 1500) {
            looked = now;
            List<View> found = new ArrayList<>();
            find(top, found);
            for (View list : found) {
                if (!lists.containsKey(list)) lists.put(list, new Seen());
            }
        }
        float density = top.getResources().getDisplayMetrics().density;
        float gain = strength(top.getContext()) / 100f, keep = 0.3f + trail(top.getContext()) * 0.0062f;
        for (java.util.Map.Entry<View, Seen> one : lists.entrySet()) {
            move(one.getKey(), one.getValue(), density, gain, keep);
        }
        return true;
    }

    private static void move(View list, Seen seen, float density, float gain, float keep) {
        ViewGroup group = (ViewGroup) list;
        int dx = 0, dy = 0;
        View child = seen.child.get();
        boolean rolled = list instanceof android.widget.ScrollView || list instanceof android.widget.HorizontalScrollView;
        if (rolled) {
            dx = list.getScrollX() - seen.x;
            dy = list.getScrollY() - seen.y;
            seen.x = list.getScrollX();
            seen.y = list.getScrollY();
        } else if (child != null && child.getParent() == list) {
            dx = child.getLeft() - seen.x;
            dy = child.getTop() - seen.y;
        }
        if (!rolled) {
            // the middle child stays on screen the longest
            View next = group.getChildCount() == 0 ? null : group.getChildAt(group.getChildCount() / 2);
            seen.child = new WeakReference<>(next);
            if (next != null) {
                seen.x = next.getLeft();
                seen.y = next.getTop();
            }
        }
        // a jump is not a movement
        if (Math.abs(dx) > list.getWidth() / 2) dx = 0;
        if (Math.abs(dy) > list.getHeight() / 3) dy = 0;
        boolean was = seen.across > 0 || seen.down > 0;
        seen.across = ease(seen.across, Math.abs(dx), density, gain, keep);
        seen.down = ease(seen.down, Math.abs(dy), density, gain, keep);
        if (seen.across > 0 || seen.down > 0) {
            // a new effect costs a pass of its own: kept while the radius is nearly the same
            if (was && Math.abs(seen.across - seen.setAcross) < 2 && Math.abs(seen.down - seen.setDown) < 2) {
                list.postInvalidateOnAnimation();
                return;
            }
            seen.setAcross = seen.across;
            seen.setDown = seen.down;
            list.setRenderEffect(RenderEffect.createBlurEffect(Math.max(0.01f, seen.across),
                    Math.max(0.01f, seen.down), Shader.TileMode.CLAMP));
            // one more frame, to fade after the movement stops
            list.postInvalidateOnAnimation();
        } else if (was) {
            list.setRenderEffect(null);
        }
    }

    private static float ease(float radius, int moved, float density, float gain, float keep) {
        float wanted = Math.min(20 * density * gain, moved * gain * 0.45f);
        float next = wanted > radius ? radius + (wanted - radius) * 0.6f : Math.max(wanted, radius * keep);
        return next < 0.6f ? 0 : next;
    }

    private static void find(View view, List<View> into) {
        if (view.getVisibility() != View.VISIBLE || !(view instanceof ViewGroup)) return;
        for (Class<?> type = view.getClass(); type != null && type != ViewGroup.class; type = type.getSuperclass()) {
            String name = type.getName();
            if (name.contains("RecyclerView") || name.endsWith("ScrollView") || name.endsWith("ListView")) {
                into.add(view);
                break;
            }
        }
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) find(group.getChildAt(i), into);
    }
}
