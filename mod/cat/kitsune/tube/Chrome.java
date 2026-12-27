/*
 * KitsuTube (GPL-3.0).
 */
package cat.kitsune.tube;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.WeakHashMap;

/** Dresses YouTube's bottom bar in the chosen look and keeps it that way. */
final class Chrome {

    private static int barId, paneId;
    private static final WeakHashMap<View, Room> rooms = new WeakHashMap<>();
    private static Context toned;
    // weak maps rather than view tags: View.setTag(int, ...) refuses framework ids
    private static final WeakHashMap<View, Integer> seen = new WeakHashMap<>();

    static void attach(Activity activity) {
        View root = activity.getWindow().getDecorView();
        screens.put(root, new java.lang.ref.WeakReference<>(activity));
        if (seen.put(root, 0) != null) return;
        root.getViewTreeObserver().addOnPreDrawListener(() -> {
            apply(root);
            return true;
        });
        // the glass shows what is below it, so it redraws when that scrolls
        root.getViewTreeObserver().addOnScrollChangedListener(() -> {
            View bar = bar(root);
            if (bar != null && bar.getParent() instanceof View) ((View) bar.getParent()).invalidate();
        });
    }

    /** The resources keep YouTube's package name in some builds and take the app's in others. */
    private static int id(View root, String name) {
        Context context = root.getContext();
        int id = context.getResources().getIdentifier(name, "id", context.getPackageName());
        return id != 0 ? id : context.getResources().getIdentifier(name, "id", "com.google.android.youtube");
    }

    private static View bar(View root) {
        if (barId == 0) barId = id(root, "pivot_bar");
        return barId == 0 ? null : root.findViewById(barId);
    }

    private static void apply(View root) {
        View found = bar(root);
        if (!(found instanceof ViewGroup) || !(found.getParent() instanceof ViewGroup)) return;
        ViewGroup bar = (ViewGroup) found;
        ViewGroup container = (ViewGroup) bar.getParent();
        int style = Style.get(root.getContext());
        // YouTube turns the bar dark on Shorts and for its own theme setting, so
        // the tone is read off the labels rather than asked of the system
        Boolean light = lightLabels(bar);
        boolean dark = light != null ? light : Style.night(root.getContext());
        Context c = root.getContext();
        int look = java.util.Objects.hash(style, dark, Style.accentChoice(c), Style.seed(c, Style.accentChoice(c)),
                Style.fontChoice(c), Style.amoled(c), Style.prefs(c).getInt("page_light", 0),
                String.valueOf(Letters.chosen(c)), Looks.signature(c),
                Style.prefs(c).getInt("page_dark", 0));
        Integer dressed = seen.get(container);
        if (dressed == null || dressed != look || toned == null) {
            seen.put(container, look);
            toned = Style.toned(root.getContext(), dark);
            if (style == Style.GLASS) container.setBackground(new Glass(container, toned));
            else container.setBackground(new Style.Page(toned, style));
            container.setWillNotDraw(false);
        }
        clear(bar, 3);
        added(root, bar);
        tabs(bar, style);
        if (Style.fontChoice(c) != 0 || Letters.chosen(c) != null || style == Style.TERMINAL) letters(bar, c);
        shorten(bar);
        if (style == Style.GLASS && container.getBackground() instanceof Glass) settle(container, bar);
        underlap(root, container.getHeight(), style == Style.GLASS && Glass.supported());
    }

    /** "Создание видео" does not fit under its tab and is cut off mid-word. */
    private static void shorten(View view) {
        if (view instanceof TextView) {
            TextView label = (TextView) view;
            if ("Создание видео".contentEquals(label.getText())) label.setText("Создать");
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) shorten(group.getChildAt(i));
        }
    }

    /** The glass ends a little under the captions, not under the phone's gesture line. */
    private static void settle(ViewGroup container, ViewGroup bar) {
        ViewGroup tab = first(bar);
        TextView words = tab == null ? null : caption(tab);
        if (words == null || words.getHeight() == 0) return;
        float low = below(words, container);
        ((Glass) container.getBackground()).floor(low + 8 * container.getResources().getDisplayMetrics().density);
    }

    /** Where a view ends, counted from the top of one that holds it. */
    private static float below(View view, View holder) {
        float low = view.getHeight();
        for (View v = view; v != holder && v.getParent() instanceof View; v = (View) v.getParent()) low += v.getTop();
        return low;
    }

    /**
     * YouTube ends its pages where the bar begins, which leaves glass nothing to
     * look through. In the glass look the pages are let run on under the bar; the
     * space taken away is remembered and given back with another look.
     */
    private static void underlap(View root, int barHeight, boolean on) {
        if (paneId == 0) paneId = id(root, "pane_fragment_container");
        View found = paneId == 0 ? null : root.findViewById(paneId);
        if (!(found instanceof ViewGroup) || barHeight <= 0) return;
        ViewGroup pane = (ViewGroup) found;
        room(pane, barHeight, on);
        for (int i = 0; i < pane.getChildCount(); i++) room(pane.getChildAt(i), barHeight, on);
    }

    private static void room(View view, int barHeight, boolean on) {
        Room taken = rooms.get(view);
        ViewGroup.LayoutParams params = view.getLayoutParams();
        ViewGroup.MarginLayoutParams margins = params instanceof ViewGroup.MarginLayoutParams
                ? (ViewGroup.MarginLayoutParams) params : null;
        if (on) {
            int padding = view.getPaddingBottom();
            int margin = margins == null ? 0 : margins.bottomMargin;
            if (padding != barHeight && margin != barHeight) return;
            rooms.put(view, new Room(padding == barHeight, margin == barHeight));
            if (padding == barHeight) {
                view.setPadding(view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(), 0);
            }
            if (margin == barHeight) {
                margins.bottomMargin = 0;
                view.setLayoutParams(margins);
            }
        } else if (taken != null) {
            rooms.remove(view);
            if (taken.padding) {
                view.setPadding(view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(), barHeight);
            }
            if (taken.margin && margins != null) {
                margins.bottomMargin = barHeight;
                view.setLayoutParams(margins);
            }
        }
    }

    private static final class Room {
        final boolean padding, margin;

        Room(boolean padding, boolean margin) {
            this.padding = padding;
            this.margin = margin;
        }
    }

    /** Whether the first label in the bar is written in a light colour; null if there is none yet. */
    private static Boolean lightLabels(View view) {
        if (view instanceof TextView) {
            int colour = ((TextView) view).getCurrentTextColor();
            return (Color.red(colour) * 3 + Color.green(colour) * 6 + Color.blue(colour)) / 10 > 140;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Boolean found = lightLabels(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void letters(View view, Context c) {
        if (view instanceof TextView) {
            TextView label = (TextView) view;
            android.graphics.Typeface face = Style.font(c, false);
            if (!face.equals(label.getTypeface())) label.setTypeface(face);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) letters(group.getChildAt(i), c);
        }
    }

    /** YouTube paints its own fill inside the bar; ours is on the container. */
    private static void clear(ViewGroup group, int depth) {
        Drawable own = group.getBackground();
        if (own != null && !(own instanceof Mark) && !group.isClickable()) group.setBackground(null);
        if (depth == 0) return;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof ViewGroup && !child.isClickable()) clear((ViewGroup) child, depth - 1);
        }
    }

    /** A tab is the smallest clickable view that holds an icon. */
    private static void tabs(ViewGroup group, int style) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (!(child instanceof ViewGroup)) continue;
            if (child.isClickable() && hidden((ViewGroup) child)) continue;
            ImageView icon = child.isClickable() ? icon((ViewGroup) child) : null;
            if (icon == null) tabs((ViewGroup) child, style);
            else mark((ViewGroup) child, icon, style);
        }
    }

    private static final WeakHashMap<View, java.lang.ref.WeakReference<Activity>> screens = new WeakHashMap<>();
    /** Our tabs in a row of YouTube's, by that row. */
    private static final WeakHashMap<ViewGroup, java.util.List<View>> extra = new WeakHashMap<>();

    /** The plugins' tabs, after YouTube's own. */
    private static void added(View root, ViewGroup bar) {
        java.util.List<Plugins.Shared> wanted = Plugins.tabs;
        if (wanted.isEmpty()) return;
        ViewGroup first = first(bar);
        if (first == null || !(first.getParent() instanceof android.widget.LinearLayout)) return;
        android.widget.LinearLayout strip = (android.widget.LinearLayout) first.getParent();
        java.util.List<View> mine = extra.get(strip);
        if (mine == null || mine.get(0).getParent() != strip) {
            mine = new java.util.ArrayList<>();
            for (Plugins.Shared item : wanted.subList(0, Math.min(2, wanted.size()))) {
                View tab = tab(root, item);
                strip.addView(tab, new android.widget.LinearLayout.LayoutParams(
                        (android.widget.LinearLayout.LayoutParams) first.getLayoutParams()));
                mine.add(tab);
            }
            extra.put(strip, mine);
        }
        // written in the colour of YouTube's own captions, which turns with its theme
        TextView theirs = caption(first);
        if (theirs == null) return;
        int colour = theirs.getCurrentTextColor();
        for (View tab : mine) {
            android.widget.LinearLayout own = (android.widget.LinearLayout) tab;
            TextView label = (TextView) own.getChildAt(1);
            if (label.getCurrentTextColor() != colour) {
                label.setTextColor(colour);
                ((ImageView) own.getChildAt(0)).setImageDrawable(new Glyph("star", colour));
            }
        }
    }

    private static View tab(View root, Plugins.Shared item) {
        Context c = root.getContext();
        float unit = c.getResources().getDisplayMetrics().density;
        android.widget.LinearLayout tab = new android.widget.LinearLayout(c);
        tab.setOrientation(android.widget.LinearLayout.VERTICAL);
        tab.setGravity(android.view.Gravity.CENTER);
        ImageView icon = new ImageView(c);
        tab.addView(icon, (int) (24 * unit), (int) (24 * unit));
        TextView label = new TextView(c);
        label.setText(item.label);
        label.setTextSize(10);
        label.setSingleLine();
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setGravity(android.view.Gravity.CENTER);
        label.setTextColor(0);
        tab.addView(label, -2, -2);
        tab.setContentDescription(item.label);
        tab.setClickable(true);
        tab.setOnClickListener(v -> {
            java.lang.ref.WeakReference<Activity> screen = screens.get(root);
            Activity activity = screen == null ? null : screen.get();
            if (activity != null) Plugins.tab(activity, item);
        });
        return tab;
    }

    private static ViewGroup first(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (!(child instanceof ViewGroup) || child.getVisibility() != View.VISIBLE) continue;
            if (child.isClickable() && icon((ViewGroup) child) != null) return (ViewGroup) child;
            ViewGroup found = first((ViewGroup) child);
            if (found != null) return found;
        }
        return null;
    }

    private static TextView caption(View view) {
        if (view instanceof TextView && ((TextView) view).length() > 0) return (TextView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = caption(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /** The tabs taken out of the bar, by the settings; true while this one is. */
    private static final WeakHashMap<View, Boolean> gone = new WeakHashMap<>();

    private static boolean hidden(ViewGroup tab) {
        android.content.SharedPreferences own = Style.prefs(tab.getContext());
        String name = label(tab);
        boolean hide = name != null
                && (name.equals("Shorts") && own.getBoolean("hide_shorts", false)
                || (name.equals("Subscriptions") || name.equals("Подписки")) && own.getBoolean("hide_subs", false)
                || (name.equals("Create") || name.equals("Создать") || name.equals("Создание видео")) && own.getBoolean("hide_create", false)
                || (name.equals("You") || name.equals("Вы")) && own.getBoolean("hide_you", false));
        if (hide) {
            gone.put(tab, true);
            tab.setVisibility(View.GONE);
        } else if (gone.remove(tab) != null) {
            tab.setVisibility(View.VISIBLE);
        }
        return hide;
    }

    /** What a tab is called: its caption, or what it says to a screen reader. */
    private static String label(View view) {
        if (view instanceof TextView && ((TextView) view).length() > 0) return ((TextView) view).getText().toString();
        if (view.getContentDescription() != null) return view.getContentDescription().toString();
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                String found = label(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static ImageView icon(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child instanceof ImageView && child.getWidth() > 0) return (ImageView) child;
            if (child instanceof ViewGroup) {
                ImageView found = icon((ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean selected(View view) {
        if (view.isSelected()) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (selected(group.getChildAt(i))) return true;
            }
        }
        return false;
    }

    private static void mark(ViewGroup tab, ImageView icon, int style) {
        Drawable held = tab.getBackground();
        Mark mark = held instanceof Mark ? (Mark) held : new Mark(tab);
        if (held != mark) tab.setBackground(mark);
        float cx = icon.getWidth() / 2f, cy = icon.getHeight() / 2f;
        for (View v = icon; v != tab; v = (View) v.getParent()) {
            cx += v.getLeft();
            cy += v.getTop();
        }
        TextView words = caption(tab);
        float low = words == null || words.getHeight() == 0 ? 0 : below(words, tab);
        mark.place(style, cx, cy, low, selected(tab));
    }

    /** What sits behind a tab's icon. */
    private static final class Mark extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final View owner;
        private final float unit;
        private float cx, cy, low, amount;
        private int style;
        private Context tone;
        private boolean on;
        private android.animation.ValueAnimator motion;

        Mark(View owner) {
            this.owner = owner;
            this.unit = owner.getResources().getDisplayMetrics().density;
        }

        void place(int newStyle, float x, float y, float under, boolean selected) {
            if (x != cx || y != cy || under != low || newStyle != style || tone != toned) {
                low = under;
                tone = toned;
                cx = x;
                cy = y;
                style = newStyle;
                owner.invalidate();
            }
            if (selected == on) return;
            on = selected;
            if (motion != null) motion.cancel();
            motion = android.animation.ValueAnimator.ofFloat(amount, selected ? 1f : 0f);
            motion.setDuration(350);
            motion.setInterpolator(new OvershootInterpolator(selected ? 2f : 0f));
            motion.addUpdateListener(a -> {
                amount = (Float) a.getAnimatedValue();
                owner.invalidate();
            });
            motion.start();
        }

        /** Every style marks the open tab in a shape of its own. */
        @Override
        public void draw(Canvas canvas) {
            Context context = toned;
            float grow = Math.max(0f, amount);
            if (grow <= 0f || !Style.prefs(context).getBoolean("pill", true)) return;
            boolean night = Style.night(context);
            paint.reset();
            paint.setAntiAlias(true);
            paint.setStyle(Paint.Style.FILL);
            switch (Looks.mark(context, style)) {
                case Style.GLASS: glass(canvas, night, grow); break;
                case Style.NEUMO:
                    // a soft dimple, round
                    around(16 * grow, 16 * grow);
                    Style.neumorph(canvas, paint, box, box.width() / 2, Style.page(context, style), night, true, unit);
                    break;
                case Style.ACRYLIC:
                    // a frosted square with a thin lit edge
                    around(22 * grow, 15 * grow);
                    paint.setColor(Style.container(context));
                    canvas.drawRoundRect(box, 7 * unit, 7 * unit, paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(unit);
                    paint.setColor(night ? 0x55FFFFFF : 0x33000000);
                    canvas.drawRoundRect(box, 7 * unit, 7 * unit, paint);
                    break;
                case Style.TERMINAL:
                    // [ brackets ], as a shell marks a choice
                    around(20 * grow, 14);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(2 * unit);
                    paint.setColor(Style.accent(context));
                    float foot = 5 * unit;
                    canvas.drawLines(new float[] {
                            box.left, box.top, box.left, box.bottom, box.left, box.top, box.left + foot, box.top,
                            box.left, box.bottom, box.left + foot, box.bottom,
                            box.right, box.top, box.right, box.bottom, box.right, box.top, box.right - foot, box.top,
                            box.right, box.bottom, box.right - foot, box.bottom}, paint);
                    break;
                case Style.DOTS:
                    // a ring of dots that opens out
                    paint.setColor(Style.accent(context));
                    for (int i = 0; i < 12; i++) {
                        double turn = Math.PI * 2 * i / 12 + (1 - grow);
                        canvas.drawCircle(cx + (float) Math.cos(turn) * 17 * unit * grow,
                                cy + (float) Math.sin(turn) * 17 * unit * grow, 1.6f * unit, paint);
                    }
                    break;
                default:
                    // Material 3's pill behind the icon
                    around(28 * grow, 14);
                    paint.setColor(Style.container(context));
                    canvas.drawRoundRect(box, box.height() / 2, box.height() / 2, paint);
            }
        }

        private void around(float halfWidth, float halfHeight) {
            box.set(cx - halfWidth * unit, cy - halfHeight * unit, cx + halfWidth * unit, cy + halfHeight * unit);
        }

        /** A drop of glass around the icon and its caption together. */
        private void glass(Canvas canvas, boolean night, float grow) {
            float half = Math.min(getBounds().width() / 2f - 2 * unit, 40 * unit) * grow;
            float top = cy - 17 * unit;
            float bottom = Math.min(getBounds().height(), low > 0 ? low + 4 * unit : cy + 17 * unit);
            box.set(cx - half, top, cx + half, bottom);
            float round = box.height() / 2;
            paint.setColor(night ? 0x2EFFFFFF : 0x14000000);
            canvas.drawRoundRect(box, round, round, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(unit);
            paint.setShader(new android.graphics.LinearGradient(0, top, 0, bottom,
                    night ? 0x66FFFFFF : 0xCCFFFFFF, night ? 0x14FFFFFF : 0x22000000,
                    android.graphics.Shader.TileMode.CLAMP));
            canvas.drawRoundRect(box, round, round, paint);
            paint.setShader(null);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
