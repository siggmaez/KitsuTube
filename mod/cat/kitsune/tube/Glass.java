/*
 * KitsuTube (GPL-3.0). The optics below are a port to AGSL of the container shader of
 * Liquid Glass JS, https://github.com/dashersw/liquid-glass-js (MIT, (c) 2025 Armagan Amcalar):
 * the capsule distance, the edge, rim and corner refraction, the ripple, the two tint
 * gradients, and its default numbers. The blur is the system's own.
 */
package cat.kitsune.tube;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

/** A floating pane of liquid glass behind the bottom bar, showing what is under it. */
final class Glass extends Drawable {

    // The bar is always a capsule, so only that shape of the library's three is here. Its refraction is
    // in parts of the page's size ("page" here: the screen), its distances are in CSS pixels (dp here).
    private static final String SHADER = ""
            + "uniform shader content;\n"
            + "uniform float2 origin;\n"
            + "uniform float2 size;\n"
            + "uniform float2 page;\n"
            + "uniform float unit;\n"
            + "uniform float floorY;\n"
            + "uniform float scrim;\n"
            + "uniform float scrimTone;\n"
            + "half3 at(float2 q) {\n"
            + "  return content.eval(float2(q.x, min(q.y, floorY))).rgb;\n"
            + "}\n"
            + "half3 band(float y) {\n"
            + "  half3 sum = half3(0.0);\n"
            + "  for (int i = 0; i < 8; i++) {\n"
            + "    sum += at(float2(origin.x + size.x * (float(i) + 0.5) / 8.0, y));\n"
            + "  }\n"
            + "  return sum / 8.0;\n"
            + "}\n"
            + "half4 main(float2 xy) {\n"
            + "  float2 p = xy - origin;\n"
            + "  float2 coord = p / size;\n"
            + "  float r = min(size.x, size.y) * 0.5;\n"
            + "  float2 axis = float2(clamp(p.x, r, max(r, size.x - r)), size.y * 0.5);\n"
            + "  float2 away = p - axis;\n"
            + "  float far = length(away);\n"
            + "  float mask = 1.0 - smoothstep(-1.0, 1.0, far - r);\n"
            + "  if (mask <= 0.0) return half4(0.0);\n"
            + "  float2 normal = far > 0.001 ? away / far : float2(0.0, 1.0);\n"
            + "  float inside = max(r - far, 0.0) / unit;\n"
            + "  float fromEdge = inside * unit / min(size.x, size.y);\n"
            // warp is off by default, so there is no base component
            + "  float edge = exp(-inside * 0.15);\n"
            + "  float rim = exp(-inside * 0.8);\n"
            + "  float2 side = min(coord, 1.0 - coord);\n"
            + "  float corner = exp(-max(side.x, side.y) * min(size.x, size.y) / unit * 0.3) * 0.02;\n"
            + "  float2 bend = normal * (edge * 0.01 + rim * 0.05 + corner)\n"
            + "      + float2(-normal.y, normal.x) * sin(fromEdge * 25.0) * 0.1 * rim;\n"
            + "  half3 color = at(xy + bend * page);\n"
            + "  color = mix(color, half3(half(mix(1.0, 0.7, coord.y))), 0.2);\n"
            + "  half3 top = band(origin.y + size.y * 0.1);\n"
            + "  half3 mid = band(origin.y + size.y * 0.5);\n"
            + "  half3 bottom = band(origin.y + size.y * 0.9);\n"
            + "  float g = clamp((coord.y - 0.1) / 0.8, 0.0, 1.0);\n"
            + "  half3 sampled = g < 0.5 ? mix(top, mid, half(g * 2.0)) : mix(mid, bottom, half(g * 2.0 - 1.0));\n"
            + "  color = mix(color, sampled, 0.06);\n"
            // ours, not the library's: enough of the theme's tone that the bar's icons stay readable
            + "  color = mix(color, half3(half(scrimTone)), half(scrim));\n"
            + "  return half4(color, 1.0) * half(mask);\n"
            + "}\n";

    private final ViewGroup owner;
    private final android.content.Context tone;
    private final RenderNode node = new RenderNode("kitsutube-glass");
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF panel = new RectF();
    private RuntimeShader shader;
    private boolean broken;
    private boolean drawing;

    /** Where the pane is to end, or 0 for the bar's own height. */
    private float floor;

    void floor(float value) {
        if (value == floor) return;
        floor = value;
        owner.invalidate();
    }

    Glass(ViewGroup owner, android.content.Context tone) {
        this.owner = owner;
        this.tone = tone;
    }

    static boolean supported() {
        return Build.VERSION.SDK_INT >= 33;
    }

    @Override
    public void draw(Canvas canvas) {
        if (drawing) return;
        float unit = owner.getResources().getDisplayMetrics().density;
        panel.set(getBounds());
        panel.inset(8 * unit, unit);
        if (floor > panel.top) panel.bottom = Math.min(panel.bottom, floor);
        float radius = panel.height() / 2f;
        boolean night = Style.night(tone);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(night ? 0xFF202124 : 0xFFF4F4F6);
        paint.setShadowLayer(10 * unit, 0, 2 * unit, 0x55000000);
        boolean optics = supported() && canvas.isHardwareAccelerated()
                && panel.width() >= 1 && panel.height() >= 1;
        if (!optics) {
            paint.setAlpha(0xE0);
            canvas.drawRoundRect(panel, radius, radius, paint);
            paint.clearShadowLayer();
            return;
        }
        canvas.drawRoundRect(panel, radius, radius, paint);
        paint.clearShadowLayer();
        if (broken) return;
        try {
            record(unit, night);
            canvas.drawRenderNode(node);
        } catch (IllegalArgumentException refused) {
            // a shader this phone will not compile: the plain panel stays, YouTube goes on
            broken = true;
            android.util.Log.w("KitsuTube", "glass", refused);
        }
    }

    /** Draw the views under the bar into our own node and run the lens over it. */
    private void record(float unit, boolean night) {
        // the rim bends far: what it looks at has to be recorded too
        int pad = Math.round(64 * unit);
        int left = Math.round(panel.left) - pad, top = Math.round(panel.top) - pad;
        int width = Math.round(panel.width()) + pad * 2, height = Math.round(panel.height()) + pad * 2;
        node.setPosition(left, top, left + width, top + height);
        RecordingCanvas into = node.beginRecording(width, height);
        drawing = true;
        try {
            into.drawColor(night ? 0xFF0F0F0F : Color.WHITE);
            ViewGroup parent = (ViewGroup) owner.getParent();
            // only what is drawn before the bar, so the bar never draws itself
            for (int i = 0; i < parent.getChildCount(); i++) {
                View below = parent.getChildAt(i);
                if (below == owner) break;
                if (below.getVisibility() != View.VISIBLE) continue;
                int save = into.save();
                into.translate(below.getLeft() + below.getTranslationX() - owner.getLeft() - left,
                        below.getTop() + below.getTranslationY() - owner.getTop() - top);
                below.draw(into);
                into.restoreToCount(save);
            }
        } finally {
            drawing = false;
            node.endRecording();
        }
        if (shader == null) shader = new RuntimeShader(SHADER);
        shader.setFloatUniform("origin", pad, pad);
        shader.setFloatUniform("size", panel.width(), panel.height());
        ViewGroup screen = (ViewGroup) owner.getParent();
        shader.setFloatUniform("page", screen.getWidth(), screen.getHeight());
        shader.setFloatUniform("unit", unit);
        // below the screen there is nothing to look at
        shader.setFloatUniform("floorY", screen.getHeight() - owner.getTop() - top - 1f);
        shader.setFloatUniform("scrim", night ? 0.35f : 0.45f);
        shader.setFloatUniform("scrimTone", night ? 0.06f : 1f);
        node.setRenderEffect(RenderEffect.createChainEffect(
                RenderEffect.createRuntimeShaderEffect(shader, "content"),
                RenderEffect.createBlurEffect(8 * unit, 8 * unit, Shader.TileMode.CLAMP)));
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
