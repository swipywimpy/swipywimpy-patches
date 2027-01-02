package app.m3e.extension;

import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

/**
 * The loading indicator of Material 3 Expressive: a shape that turns and changes into the next one of seven. Used in
 * layouts and styles in place of the circle of Android.
 */
@SuppressWarnings("unused")
public final class LoadingShape extends Drawable implements Animatable {
    /** From Google's library: the size of the shape in its container, the time per shape and the time of a full turn. */
    private static final float SIZE = 48, ACTIVE = 38 / 48f, MORPH = 650, TURN = 4666;
    private static final int POINTS = 120;
    /** Soft burst, nine-sided cookie, pentagon, pill, sunny, four-sided cookie and oval, as distances from the center. */
    private static final float[][] SHAPES = new float[7][POINTS];

    static {
        for (int i = 0; i < POINTS; i++) {
            double angle = 2 * Math.PI * i / POINTS;
            SHAPES[0][i] = (float) (0.91 + 0.09 * Math.cos(10 * angle));
            SHAPES[1][i] = (float) (0.94 + 0.06 * Math.cos(9 * angle));
            SHAPES[2][i] = pentagon(angle);
            SHAPES[3][i] = pill(angle + Math.PI / 4);
            SHAPES[4][i] = (float) (0.9 + 0.1 * Math.cos(8 * angle));
            SHAPES[5][i] = (float) (0.87 + 0.13 * Math.cos(4 * angle));
            double x = Math.cos(angle + Math.PI / 4), y = Math.sin(angle + Math.PI / 4) / 0.68;
            SHAPES[6][i] = (float) (1 / Math.sqrt(x * x + y * y));
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private boolean running;
    private long start;
    private ColorStateList tint;

    public LoadingShape() {
        paint.setColor(M3E.context == null ? 0xFF888888 : M3E.color("m3e_primary"));
    }

    /** With round corners: the sides blend into each other. */
    private static float pentagon(double angle) {
        double sum = 0;
        for (int side = 0; side < 5; side++) {
            double toward = Math.cos(angle - Math.PI / 5 - side * 2 * Math.PI / 5);
            if (toward > 0) sum += Math.pow(toward, 18);
        }
        return (float) (0.86 * Math.pow(sum, -1 / 18.0));
    }

    private static float pill(double angle) {
        double round = 0.64, flat = 1 - round, x = Math.abs(Math.cos(angle)), y = Math.abs(Math.sin(angle));
        if (y > 0 && round * x / y <= flat) return (float) (round / y);
        return (float) (flat * x + Math.sqrt(round * round - flat * flat * y * y));
    }

    /** The spring that Google uses for each change: damping 0.6 and stiffness 200. */
    private static float spring(float seconds) {
        double natural = Math.sqrt(200), damped = natural * 0.8;
        return (float) (1 - Math.exp(-0.6 * natural * seconds) * (Math.cos(damped * seconds) + 0.75 * Math.sin(damped * seconds)));
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        draw(canvas, bounds.exactCenterX(), bounds.exactCenterY(), Math.min(bounds.width(), bounds.height()),
                running ? SystemClock.uptimeMillis() - start : 0, path, paint);
        if (running && isVisible()) invalidateSelf();
    }

    static void draw(Canvas canvas, float x, float y, float size, long time, Path path, Paint paint) {
        int step = (int) (time / MORPH);
        float progress = spring((time - step * MORPH) / 1000);
        float[] from = SHAPES[step % SHAPES.length], to = SHAPES[(step + 1) % SHAPES.length];
        float radius = size / 2 * ACTIVE;
        path.rewind();
        for (int i = 0; i < POINTS; i++) {
            float distance = radius * (from[i] + (to[i] - from[i]) * progress);
            double angle = 2 * Math.PI * i / POINTS;
            float px = (float) Math.cos(angle) * distance, py = (float) Math.sin(angle) * distance;
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
        }
        path.close();
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate((step + progress) * 90 + time % (long) TURN / TURN * 360);
        canvas.drawPath(path, paint);
        canvas.restore();
    }

    /** Before it loads: a circle that becomes the first shape, and turns, the further a list is pulled. */
    static void pulled(Canvas canvas, float x, float y, float size, float pulled, Path path, Paint paint) {
        float progress = Math.max(0, Math.min(1, pulled)), radius = size / 2 * ACTIVE;
        path.rewind();
        for (int i = 0; i < POINTS; i++) {
            float distance = radius * (1 + (SHAPES[0][i] - 1) * progress);
            double angle = 2 * Math.PI * i / POINTS;
            float px = (float) Math.cos(angle) * distance, py = (float) Math.sin(angle) * distance;
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
        }
        path.close();
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate((progress - 1) * 180);
        canvas.drawPath(path, paint);
        canvas.restore();
    }

    private static final Path composePath = new Path();
    private static final Paint composePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static long composeStart, composeLast;

    /** The same in Jetpack Compose, which draws again by itself. Small ones are inside of buttons and keep their color. */
    public static void compose(Object scope, long color) {
        Canvas canvas = ComposeDraw.canvas(scope);
        long size = ComposeDraw.size(scope);
        float width = Float.intBitsToFloat((int) (size >> 32)), height = Float.intBitsToFloat((int) size);
        if (canvas == null || M3E.context == null) return;
        long now = SystemClock.uptimeMillis();
        if (now - composeLast > 500) composeStart = now;
        composeLast = now;
        boolean own = Math.min(width, height) < 28 * M3E.density() || (int) (color >>> 32) == M3E.color("m3e_on_primary_container");
        composePaint.setColor(own ? (int) (color >>> 32) : M3E.color("m3e_primary"));
        draw(canvas, width / 2, height / 2, Math.min(width, height) * 1.2f, now - composeStart, composePath, composePaint);
    }

    /** The same in Jetpack Compose for a list that is being pulled. */
    public static void composePulled(Object scope, long color, float pulled) {
        Canvas canvas = ComposeDraw.canvas(scope);
        long size = ComposeDraw.size(scope);
        float width = Float.intBitsToFloat((int) (size >> 32)), height = Float.intBitsToFloat((int) size);
        if (canvas == null) return;
        composePaint.setColor((int) (color >>> 32));
        pulled(canvas, width / 2, height / 2, Math.min(width, height) * 1.2f, pulled, composePath, composePaint);
    }

    @Override
    public void start() {
        // Without animations, the first shape stands still.
        if (running || !ValueAnimator.areAnimatorsEnabled()) return;
        running = true;
        start = SystemClock.uptimeMillis();
        invalidateSelf();
    }

    @Override
    public void stop() {
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getIntrinsicWidth() {
        return Math.round(SIZE * android.content.res.Resources.getSystem().getDisplayMetrics().density);
    }

    @Override
    public int getIntrinsicHeight() {
        return getIntrinsicWidth();
    }

    @Override
    public void setTintList(ColorStateList tint) {
        this.tint = tint;
        if (tint != null) paint.setColor(tint.getColorForState(getState(), tint.getDefaultColor()));
        invalidateSelf();
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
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
