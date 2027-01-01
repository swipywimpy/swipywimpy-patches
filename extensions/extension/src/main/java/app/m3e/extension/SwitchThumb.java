package app.m3e.extension;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.AnimationUtils;

/**
 * The thumb of switches that are not made with Jetpack Compose, like the ones in the settings: it grows while it moves and
 * has a check mark when it is on. Android makes a switch at least twice as wide as its thumb, so this one says that it is
 * half as wide as the track, and draws itself where it should be. Sizes are in dp.
 */
@SuppressWarnings("unused")
public final class SwitchThumb extends Drawable {
    private static final float TRACK = 52, HEIGHT = 32, OFF = 16, ON = 24, PRESSED = 28;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private int alpha = 255;
    private boolean pressed, checked;
    /** How far the thumb has grown by being held, from 0 to 1, and when that was. */
    private float held;
    private long time;

    private static int dp(float value) {
        return Math.round(value * M3E.density());
    }

    @Override
    public int getIntrinsicWidth() {
        return dp(TRACK / 2);
    }

    @Override
    public int getIntrinsicHeight() {
        return dp(HEIGHT);
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean down = false, on = false;
        for (int each : state) {
            down |= each == android.R.attr.state_pressed;
            on |= each == android.R.attr.state_checked;
        }
        if (down == pressed && on == checked) return false;
        pressed = down;
        checked = on;
        invalidateSelf();
        return true;
    }

    @Override
    public void draw(Canvas canvas) {
        if (!(getCallback() instanceof View)) return;
        View view = (View) getCallback();
        float dp = M3E.density(), track = dp(TRACK);
        boolean reversed = view.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        float left = reversed ? view.getPaddingLeft() : view.getWidth() - view.getPaddingRight() - track;
        // How far it has moved: 0 at the left end, 1 at the right one.
        float place = Math.max(0, Math.min(1, (getBounds().left - left) / (track - getBounds().width())));
        float on = reversed ? 1 - place : place;
        float x = left + (HEIGHT / 2 + (TRACK - HEIGHT) * place) * dp, y = getBounds().exactCenterY();
        long now = AnimationUtils.currentAnimationTimeMillis();
        float step = Math.min(32, now - time) / 100f;
        time = now;
        float goal = pressed ? 1 : 0;
        held = goal > held ? Math.min(goal, held + step) : Math.max(goal, held - step);
        if (held != goal) view.postInvalidateOnAnimation();
        float size = OFF + (ON - OFF) * on;
        size += (PRESSED - size) * held;
        paint.setStyle(Paint.Style.FILL);
        // Like the switches of Jetpack Compose, which change their colors at once.
        paint.setColor(M3E.color(checked ? "m3e_on_primary" : "m3e_outline"));
        paint.setAlpha(alpha);
        canvas.drawCircle(x, y, size / 2 * dp, paint);
        if (!checked || on == 0) return;
        // The same check mark as in [SwitchCheck].
        path.rewind();
        path.moveTo(x - 4.6f * dp, y + 0.3f * dp);
        path.lineTo(x - 1.5f * dp, y + 3.4f * dp);
        path.lineTo(x + 4.6f * dp, y - 3.1f * dp);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(1.8f * dp);
        paint.setColor(M3E.color("m3e_primary"));
        paint.setAlpha(Math.round(on * alpha));
        canvas.drawPath(path, paint);
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        paint.setColorFilter(filter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
