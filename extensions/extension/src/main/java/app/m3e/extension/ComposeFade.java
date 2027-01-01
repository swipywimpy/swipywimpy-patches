package app.m3e.extension;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;

import java.util.Map;
import java.util.WeakHashMap;

/** The fade at the top of lists that are made with Jetpack Compose and begin below something that stays, like in the search. */
final class ComposeFade extends Drawable {
    /** In dp, like the one of the other lists. */
    private static final float LENGTH = 32;
    private static final Map<View, ComposeFade> ALL = new WeakHashMap<>();

    private final Paint paint = new Paint();
    private ValueAnimator animator;
    /** Where the list begins, in pixels, or 0 if it goes on behind the buttons. */
    private int top;
    private int color;
    private boolean visible;
    private float shown;

    private ComposeFade() {
    }

    /** Called now and then while a page changes. */
    static void update(View page, boolean scrolled) {
        ComposeFade fade = ALL.get(page);
        if (fade == null) {
            if (!scrolled || !(page instanceof ViewGroup)) return;
            ALL.put(page, fade = new ComposeFade());
            page.getOverlay().add(fade);
        }
        if (scrolled) fade.place(page);
        fade.show(scrolled && fade.top > page.getHeight() / 10);
    }

    private static boolean canScroll(View page, int y) {
        long x = Float.floatToRawIntBits(page.getWidth() / 2f);
        return ComposeState.canScroll(page, x << 32 | Float.floatToRawIntBits(y) & 0xFFFFFFFFL, -1);
    }

    private void place(View page) {
        int found = top;
        // Usually it is still where it was.
        if (found > 0 ? !canScroll(page, found + 1) || canScroll(page, found - 2) : !canScroll(page, 1)) {
            int above = 0, inside = page.getHeight() / 2;
            if (canScroll(page, 1)) inside = 0;
            while (inside - above > 1) {
                int middle = (above + inside) / 2;
                if (canScroll(page, middle)) inside = middle;
                else above = middle;
            }
            found = inside;
        }
        int background = M3E.color("background_color");
        int length = Math.round(LENGTH * page.getResources().getDisplayMetrics().density);
        if (found == top && background == color && getBounds().width() == page.getWidth()) return;
        top = found;
        color = background;
        setBounds(0, top, page.getWidth(), top + length);
        paint.setShader(new LinearGradient(0, top, 0, top + length, color, color & 0xFFFFFF, Shader.TileMode.CLAMP));
        invalidateSelf();
    }

    private void show(boolean value) {
        if (value == visible) return;
        visible = value;
        if (animator != null) animator.cancel();
        animator = PlainButtons.animate(shown, value ? 1 : 0, now -> {
            shown = now;
            invalidateSelf();
        });
    }

    @Override
    public void draw(Canvas canvas) {
        if (shown <= 0) return;
        paint.setAlpha(Math.round(255 * Math.min(1, shown)));
        canvas.drawRect(getBounds(), paint);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
