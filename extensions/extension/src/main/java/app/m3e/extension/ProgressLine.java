package app.m3e.extension;

import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.animation.PathInterpolator;

import org.xmlpull.v1.XmlPullParser;

/**
 * The linear progress indicator of Material 3 Expressive for Android's own progress bar: a wave for what is done, a
 * straight line for the rest, and a dot at the end. In bars that are not high enough for a wave, both lines are straight.
 */
@SuppressWarnings("unused")
public class ProgressLine extends Drawable implements Animatable {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    /** From Google's library, in dp: the thickness, the height and length of the wave, the space and the dot. */
    private static final float THICK = 4, AMPLITUDE = 3, WAVE = 40, GAP = 4, DOT = 4;
    /** The wave is flat at both ends. */
    private static final float FROM = 0.1f, UNTIL = 0.95f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private float dp = 1;
    private int active = 0xFF888888, rest = 0x40888888;
    boolean running;
    long start;

    public ProgressLine() {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override
    public void inflate(Resources resources, XmlPullParser parser, AttributeSet attrs, Resources.Theme theme) {
        dp = resources.getDisplayMetrics().density;
        int first = attrs.getAttributeResourceValue(ANDROID, "color", 0), second = attrs.getAttributeResourceValue(ANDROID, "colorBackground", 0);
        if (first != 0) active = resources.getColor(first, theme);
        if (second != 0) rest = resources.getColor(second, theme);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;
        float done = getLevel() / 10000f;
        float thick = Math.min(THICK * dp, bounds.height());
        paint.setStrokeWidth(thick);
        float left = bounds.left + thick / 2, right = bounds.right - thick / 2;
        lines(canvas, left, right, bounds.exactCenterY(), thick, done);
    }

    void lines(Canvas canvas, float left, float right, float middle, float thick, float done) {
        float end = left + (right - left) * done, next = done <= 0 ? left : end + GAP * dp + thick;
        if (next < right) {
            paint.setColor(rest);
            canvas.drawLine(next, middle, right, middle, paint);
        }
        if (done < 1) dot(canvas, right, middle, thick);
        if (done > 0) {
            float high = Math.min(AMPLITUDE * dp, (getBounds().height() - thick) / 2f);
            boolean waves = high >= 2 * dp && done > FROM && done < UNTIL;
            line(canvas, left, end, middle, waves ? high : 0);
            // It moves by the length of one wave every second.
            if (waves && M3E.animationsEnabled()) invalidateSelf();
        }
    }

    void line(Canvas canvas, float from, float to, float middle, float high) {
        paint.setColor(active);
        if (high <= 0) {
            canvas.drawLine(from, middle, Math.max(to, from + 0.1f), middle, paint);
            return;
        }
        float phase = M3E.animationsEnabled() ? SystemClock.uptimeMillis() % 1000 / 1000f : 0;
        path.rewind();
        for (float x = from; ; x = Math.min(x + 2 * dp, to)) {
            float y = middle + high * (float) Math.sin(2 * Math.PI * ((x - getBounds().left) / (WAVE * dp) - phase));
            if (x == from) path.moveTo(x, y);
            else path.lineTo(x, y);
            if (x >= to) break;
        }
        canvas.drawPath(path, paint);
    }

    void track(Canvas canvas, float from, float to, float middle) {
        if (to <= from) return;
        paint.setColor(rest);
        canvas.drawLine(from, middle, to, middle, paint);
    }

    private void dot(Canvas canvas, float right, float middle, float thick) {
        paint.setColor(active);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(right, middle, Math.min(DOT * dp, thick) / 2, paint);
        paint.setStyle(Paint.Style.STROKE);
    }

    float density() {
        return dp;
    }

    float gap(float thick) {
        return GAP * dp + thick;
    }

    @Override
    protected boolean onLevelChange(int level) {
        invalidateSelf();
        return true;
    }

    @Override
    public void start() {
        if (running) return;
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
    public void setTintList(ColorStateList tint) {
        // The app gives some of them Apple's color.
    }

    @Override
    public int getIntrinsicHeight() {
        return Math.round((THICK + 2 * AMPLITUDE) * dp);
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

    /** For bars on small pictures, which have no room for a wave. */
    public static final class Flat extends ProgressLine {
        @Override
        void line(Canvas canvas, float from, float to, float middle, float high) {
            super.line(canvas, from, to, middle, 0);
        }

        @Override
        public int getIntrinsicHeight() {
            return Math.round(THICK * density());
        }
    }

    /** The one for waiting without knowing how long: two lines that run from one end to the other. */
    public static final class Endless extends ProgressLine {
        private static final float TURN = 1800;
        private static final PathInterpolator FIRST_HEAD = new PathInterpolator(0.2f, 0, 0.8f, 1), FIRST_TAIL = new PathInterpolator(0.4f, 0, 1, 1),
                SECOND_HEAD = new PathInterpolator(0, 0, 0.65f, 1), SECOND_TAIL = new PathInterpolator(0.1f, 0, 0.45f, 1);

        private static float part(PathInterpolator curve, float now, float delay, float length) {
            return curve.getInterpolation(Math.max(0, Math.min(1, (now - delay) / length)));
        }

        @Override
        void lines(Canvas canvas, float left, float right, float middle, float thick, float done) {
            float now = running ? (SystemClock.uptimeMillis() - start) % (long) TURN : 500, width = right - left;
            float[] ends = {
                left + width * part(SECOND_TAIL, now, 1267, 533), left + width * part(SECOND_HEAD, now, 1000, 567),
                left + width * part(FIRST_TAIL, now, 333, 850), left + width * part(FIRST_HEAD, now, 0, 750),
            };
            float from = left, gap = gap(thick);
            for (int i = 0; i < 4; i += 2) {
                if (ends[i + 1] - ends[i] < 1) continue;
                track(canvas, from, ends[i] - gap, middle);
                line(canvas, ends[i], ends[i + 1], middle, 0);
                from = ends[i + 1] + gap;
            }
            track(canvas, from, right, middle);
            if (running) invalidateSelf();
        }
    }
}
