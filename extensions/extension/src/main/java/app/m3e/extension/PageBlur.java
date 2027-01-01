package app.m3e.extension;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Path;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * Blurs the end of the pages, under the floating bars. The blur starts at the middle of the mini player and grows toward the bottom.
 * Scrolled pages are blurred the same way toward the top, from the middle of the buttons and the search field, which stay sharp.
 */
final class PageBlur {
    /** Over how much of the page it grows, in dp. */
    private static final float RAMP = 120;
    /** How slowly it begins. The first line of text stays almost sharp, so that no edge can be seen. */
    private static final float SOFTNESS = 2.4f;
    /** Behind the mini player it grows faster, so that what comes out below it is clearly blurred. It still begins without an edge. */
    private static final float HIDDEN_RAMP = 96;
    /** How strong it is at the bottom, in dp. */
    private static final float STRENGTH = 13;
    /** The same at the top. */
    private static final float TOP_STRENGTH = 16;
    /** In pixels. */
    private static final float EDGE = 2;
    /** Blurred parts are drawn this much smaller. That cannot be seen in them, and is a fraction of the work. */
    private static final int SCALE = Build.VERSION.SDK_INT >= 33 ? 2 : 1;
    /** For Android 12: the radius of each blur in dp, and between which parts of the height it fades in. */
    private static final float[][] STEPS = {{1.5f, 0.1f, 0.4f}, {4, 0.3f, 0.6f}, {9, 0.5f, 0.8f}, {18, 0.7f, 1}};
    /** The one of the tabs. */
    private static WeakReference<PageBlur> current = new WeakReference<>(null);

    private final ScrollHost host;
    private final boolean hasBars;
    private final RenderNode page = new RenderNode("m3e_page"), end = new RenderNode("m3e_page_end"), start = new RenderNode("m3e_page_start");
    private final int[] place = new int[2];
    private final Path sharp = new Path(), cover = new Path();
    private int width, height;
    private float hidden;
    private int startWidth, startHeight;
    private float startAmount;

    private WeakReference<View> behindPlayer = new WeakReference<>(null);
    private boolean covered;

    /** How visible the blur at the top was meant to be when it was drawn last. */
    private float amount;

    PageBlur(ScrollHost host, boolean hasBars) {
        this.host = host;
        this.hasBars = hasBars;
        // It is needed several times for each frame, but only has to be drawn once this way.
        page.setUseCompositingLayer(true, null);
        if (hasBars) current = new WeakReference<>(this);
    }

    /** The bars have moved, or the page has begun to scroll. */
    static void update() {
        PageBlur blur = current.get();
        if (blur != null) blur.refresh();
    }

    void refresh() {
        if (isCovered() != covered || !covered && (top() != host.getHeight() - height || amount != host.amount())) host.invalidate();
    }

    /** The app puts solid black between the pages and the open player. It gets transparent as soon as that moves. */
    private boolean isCovered() {
        if (!hasBars) return false;
        View player = behindPlayer.get();
        if (player == null || !player.isAttachedToWindow()) {
            player = host.getRootView().findViewById(host.getResources().getIdentifier("player_coordinator", "id", host.getContext().getPackageName()));
            if (player == null) return false;
            behindPlayer = new WeakReference<>(player);
        }
        if (!(player.getBackground() instanceof ColorDrawable) || ((ColorDrawable) player.getBackground()).getColor() >>> 24 != 0xFF) return false;
        if (!player.isShown() || player.getAlpha() < 1 || player.getTranslationX() != 0 || player.getTranslationY() != 0) return false;
        host.getLocationInWindow(place);
        int left = place[0], top = place[1];
        player.getLocationInWindow(place);
        return place[0] <= left && place[1] <= top && place[0] + player.getWidth() >= left + host.getWidth() && place[1] + player.getHeight() >= top + host.getHeight();
    }

    private int top() {
        float middle = hasBars ? FloatingBar.playerMiddle() : Float.NaN;
        if (Float.isNaN(middle)) return host.getHeight();
        host.getLocationInWindow(place);
        return Math.max(0, Math.min(host.getHeight(), Math.round(middle - place[1])));
    }

    void draw(Canvas canvas, Consumer<Canvas> pages) {
        // Nothing of this can be seen then, but it would be drawn again for every frame of the player.
        covered = isCovered();
        if (covered) return;
        int width = host.getWidth(), full = host.getHeight(), top = top();
        amount = host.amount();
        boolean scrolled = amount > 0.01f;
        if (!canvas.isHardwareAccelerated() || width == 0 || top >= full && !scrolled) {
            height = 0;
            pages.accept(canvas);
            return;
        }
        page.setPosition(0, 0, width, full);
        RecordingCanvas recording = page.beginRecording(width, full);
        try {
            pages.accept(recording);
        } finally {
            page.endRecording();
        }
        canvas.drawRenderNode(page);
        // Compose gives the buttons their places while it draws.
        List<RectF> buttons = scrolled ? SharpArea.in(host) : Collections.emptyList();
        if (!buttons.isEmpty()) drawStart(canvas, buttons);
        if (top >= full) {
            height = 0;
            return;
        }

        float hidden = hasBars ? FloatingBar.playerShown() : 0;
        if (full - top != height || width != this.width || hidden != this.hidden || !end.hasDisplayList()) {
            this.width = width;
            this.hidden = hidden;
            height = full - top;
            float density = host.getResources().getDisplayMetrics().density;
            end.setRenderEffect(Build.VERSION.SDK_INT >= 33 ? Growing.effect(width, height, density, STRENGTH, hidden, false) : steps(height, density, false));
        }
        end.setPosition(0, 0, small(width), small(height));
        recording = end.beginRecording(small(width), small(height));
        try {
            // Without it, the sharp page would be visible through the empty parts of the blurred one.
            recording.drawColor(M3E.color("background_color"));
            recording.scale(1f / SCALE, 1f / SCALE);
            recording.translate(0, -top);
            recording.drawRenderNode(page);
        } finally {
            end.endRecording();
        }
        int all = canvas.save();
        canvas.translate(0, top);
        canvas.scale(SCALE, SCALE);
        canvas.drawRenderNode(end);
        canvas.restoreToCount(all);
    }

    /** Fills a strip with a single line of pixels of the page. */
    private void stretch(Canvas canvas, int width, float top, float bottom, float line) {
        int saved = canvas.save();
        canvas.clipRect(0, top, width, bottom);
        canvas.translate(0, top);
        canvas.scale(1, bottom - top);
        canvas.translate(0, -line);
        canvas.drawRenderNode(page);
        canvas.restoreToCount(saved);
    }

    private static int small(int size) {
        return (size + SCALE - 1) / SCALE;
    }

    private void drawStart(Canvas canvas, List<RectF> buttons) {
        float density = host.getResources().getDisplayMetrics().density;
        RectF lowest = buttons.get(0);
        for (RectF button : buttons) if (button.bottom > lowest.bottom) lowest = button;
        int width = host.getWidth(), height = (int) Math.min(SharpArea.limit(host), lowest.centerY());
        if (height <= 0) return;
        boolean shaded = Build.VERSION.SDK_INT >= 33;
        if (height != startHeight || width != startWidth || shaded && amount != startAmount || !start.hasDisplayList()) {
            startWidth = width;
            startHeight = height;
            startAmount = amount;
            start.setRenderEffect(shaded ? Growing.effect(width, height, density, TOP_STRENGTH * amount, 0, true) : steps(height, density, true));
        }
        if (!shaded) start.setAlpha(amount);
        start.setPosition(0, 0, small(width), small(height));
        SharpArea.outline(buttons, density, sharp);
        // A little larger, for the soft edges of the buttons.
        List<RectF> covered = new ArrayList<>();
        for (RectF button : buttons) covered.add(new RectF(button.left - EDGE, button.top - EDGE, button.right + EDGE, button.bottom + EDGE));
        SharpArea.outline(covered, density, cover);
        RecordingCanvas recording = start.beginRecording(small(width), small(height));
        try {
            recording.drawColor(M3E.color("background_color"));
            recording.scale(1f / SCALE, 1f / SCALE);
            recording.drawRenderNode(page);
            // The buttons would glow around their own edges.
            recording.clipPath(cover);
            if (shaded) {
                // The blur leaves out what is empty, so next to a button it is made of the visible page around it alone.
                recording.drawColor(Color.TRANSPARENT, BlendMode.CLEAR);
                covered.clear();
            }
            // Otherwise the lines of pixels right above and below them, stretched, take their place.
            float above = Float.NaN;
            for (RectF button : covered) {
                if (button.top == above) continue;
                above = button.top;
                stretch(recording, width, button.top, button.centerY(), button.top - 1);
                stretch(recording, width, button.centerY(), button.bottom, button.bottom);
            }
        } finally {
            start.endRecording();
        }
        int all = canvas.save();
        canvas.clipOutPath(sharp);
        canvas.clipRect(0, 0, width, height);
        canvas.scale(SCALE, SCALE);
        canvas.drawRenderNode(start);
        canvas.restoreToCount(all);
    }

    /** A blur whose radius grows with the height, first sideways and then up and down. Where it starts, it fades in over the sharp page. */
    private static final class Growing {
        private static final String CODE = "uniform shader content; uniform float2 size; uniform float2 way; uniform float strength; uniform float up; uniform float last; uniform float ramp; uniform float softness; uniform float hidden; uniform float fast;"
                + "half4 main(float2 p) {"
                + "  float depth = mix(p.y, size.y - p.y, up);"
                + "  float sigma = strength * mix(pow(clamp(depth / ramp, 0.0, 1.0), softness), smoothstep(0.0, fast, depth), hidden);"
                + "  float shown = mix(1.0, smoothstep(0.05, 1.6, sigma), last);"
                + "  if (shown <= 0.0) return half4(0.0);"
                + "  half4 sum = content.eval(p); float total = 1.0;"
                + "  if (sigma > 0.05) for (int i = 1; i <= 24; i++) {"
                // Between two pixels, so that each of these is the average of both and none is left out.
                + "    float off = float(i) * 2.0 - 0.5; if (off > sigma * 2.5 + 1.0) break;"
                + "    float weight = 2.0 * exp(-off * off / (2.0 * sigma * sigma));"
                + "    sum += (content.eval(clamp(p + way * off, float2(0.5), size - 0.5))"
                + "        + content.eval(clamp(p - way * off, float2(0.5), size - 0.5))) * half(weight);"
                + "    total += 2.0 * weight;"
                + "  }"
                + "  return last > 0.5 ? half4(sum.rgb / max(sum.a, half(0.002)), 1.0) * half(shown) : sum / half(total);"
                + "}";

        static RenderEffect effect(int width, int height, float density, float strength, float hidden, boolean up) {
            return RenderEffect.createChainEffect(pass(width, height, density, strength, hidden, up, 0, 1), pass(width, height, density, strength, hidden, up, 1, 0));
        }

        private static RenderEffect pass(int width, int height, float density, float strength, float hidden, boolean up, float x, float y) {
            RuntimeShader shader = new RuntimeShader(CODE);
            shader.setFloatUniform("size", small(width), small(height));
            shader.setFloatUniform("way", x, y);
            shader.setFloatUniform("strength", strength * density / SCALE);
            shader.setFloatUniform("up", up ? 1 : 0);
            shader.setFloatUniform("ramp", Math.min(small(height), RAMP * density / SCALE));
            shader.setFloatUniform("softness", SOFTNESS);
            shader.setFloatUniform("hidden", hidden);
            shader.setFloatUniform("fast", HIDDEN_RAMP * density / SCALE);
            // The second pass is the one that is seen.
            shader.setFloatUniform("last", y);
            return RenderEffect.createRuntimeShaderEffect(shader, "content");
        }
    }

    /** Stronger and stronger blurs that are faded in over each other, where a radius cannot change. */
    private static RenderEffect steps(int height, float density, boolean up) {
        RenderEffect all = null;
        for (float[] step : STEPS) {
            RenderEffect blurred = RenderEffect.createBlurEffect(step[0] * density, step[0] * density, Shader.TileMode.CLAMP);
            RenderEffect mask = RenderEffect.createShaderEffect(new LinearGradient(0, (up ? 1 - step[1] : step[1]) * height, 0, (up ? 1 - step[2] : step[2]) * height,
                    Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP));
            RenderEffect part = RenderEffect.createBlendModeEffect(mask, blurred, BlendMode.SRC_IN);
            all = all == null ? part : RenderEffect.createBlendModeEffect(all, part, BlendMode.SRC_OVER);
        }
        return all;
    }
}
