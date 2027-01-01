package app.m3e.extension;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.animation.PathInterpolator;
import android.widget.SeekBar;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Draws the player's seek bar as a wave that flattens when paused or dragged. While a song loads, it is the indeterminate
 * progress indicator of Material 3, with its official timing: two waves that run across the track.
 */
@SuppressWarnings("unused")
public final class WavySeekBar {
    /** How long the two waves take together, and when the head and tail of each start and how long they move, in ms. */
    private static final int LOADING = 1750;
    private static final int[] DELAYS = {0, 250, 650, 900}, DURATIONS = {1000, 1000, 850, 850};
    private static final PathInterpolator ACCELERATE = new PathInterpolator(0.3f, 0, 0.8f, 0.15f);
    private static final int TRACK = 0x4DFFFFFF;

    private static final Map<SeekBar, WavySeekBar> states = new WeakHashMap<>();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private float amplitude;
    private float phase;
    private long lastFrame;
    private long loadingSince;

    private WavySeekBar() {
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    /** Returns false if the app should draw the bar itself. */
    public static boolean draw(SeekBar bar, Canvas canvas) {
        WavySeekBar state = states.get(bar);
        if (state == null) {
            state = new WavySeekBar();
            states.put(bar, state);
            M3E.register(bar);
        }
        state.render(bar, canvas);
        return true;
    }

    private void render(SeekBar bar, Canvas canvas) {
        float density = bar.getResources().getDisplayMetrics().density;
        boolean animate = M3E.animationsEnabled();
        float goal = bar.isIndeterminate() || M3E.playing && !bar.isPressed() ? 1f : 0f;
        long now = SystemClock.uptimeMillis();
        float elapsed = lastFrame == 0 ? 0 : Math.min(50, now - lastFrame);
        lastFrame = now;

        if (animate) {
            amplitude += (goal - amplitude) * Math.min(1f, elapsed / 120f);
            if (Math.abs(goal - amplitude) < 0.01f) amplitude = goal;
            phase = (phase + elapsed * 0.004f * amplitude) % (float) (2 * Math.PI);
        } else {
            amplitude = goal;
        }

        float left = bar.getPaddingLeft();
        float width = bar.getWidth() - left - bar.getPaddingRight();
        if (width <= 0) return;
        float middle = bar.getHeight() / 2f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4 * density);
        if (bar.isIndeterminate()) {
            if (loadingSince == 0) loadingSince = now;
            // Without animations, it stands still where the first wave is long.
            load(canvas, left, left + width, middle, density, animate ? (now - loadingSince) % LOADING : 900);
            if (animate) bar.postInvalidateOnAnimation();
            return;
        }
        loadingSince = 0;

        float range = Math.max(1, bar.getMax() - bar.getMin());
        float x = left + width * (bar.getProgress() - bar.getMin()) / range;
        float right = left + width;
        float gap = 7 * density;

        if (x + gap < right) {
            paint.setColor(TRACK);
            canvas.drawLine(x + gap, middle, right, middle, paint);
        }

        paint.setColor(M3E.palette.primary);
        float end = x - gap;
        if (end > left) {
            wave(canvas, left, left, end, middle, density);
        }

        float handle = (bar.isPressed() ? 12 : 9) * density;
        canvas.drawLine(x, middle - handle, x, middle + handle, paint);

        if (animate && (amplitude > 0 || goal > 0)) bar.postInvalidateOnAnimation();
        else lastFrame = 0;
    }

    /** A wave between two points. Its shape depends on the distance from the start of the bar only. */
    private void wave(Canvas canvas, float left, float from, float to, float middle, float density) {
        float height = 3.5f * density * amplitude;
        path.rewind();
        for (float px = from; ; px += 2 * density) {
            float at = Math.min(px, to);
            float y = middle + height * (float) Math.sin((at - left) / (6 * density) - phase);
            if (px == from) path.moveTo(at, y);
            else path.lineTo(at, y);
            if (px >= to) break;
        }
        canvas.drawPath(path, paint);
    }

    private static float moved(long time, int part) {
        return ACCELERATE.getInterpolation(Math.max(0, Math.min(1, (time - DELAYS[part]) / (float) DURATIONS[part])));
    }

    private void load(Canvas canvas, float left, float right, float middle, float density, long time) {
        // Round ends reach 2dp over the ends of a line, so 8dp between lines leave a gap of 4dp.
        float gap = 8 * density, width = right - left;
        float start = left;
        // From left to right. The second wave starts later, so it is on the left.
        for (int part = 2; part >= 0; part -= 2) {
            float head = left + width * moved(time, part), tail = left + width * moved(time, part + 1);
            if (head - tail < 1) continue;
            if (tail - gap > start) line(canvas, start, tail - gap, middle);
            paint.setColor(M3E.palette.primary);
            wave(canvas, left, tail, head, middle, density);
            start = head + gap;
        }
        if (start < right) line(canvas, start, right, middle);
    }

    private void line(Canvas canvas, float from, float to, float middle) {
        paint.setColor(TRACK);
        canvas.drawLine(from, middle, to, middle, paint);
    }
}
