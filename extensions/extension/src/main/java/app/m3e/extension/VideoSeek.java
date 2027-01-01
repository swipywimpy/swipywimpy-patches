package app.m3e.extension;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.util.Log;
import android.view.Choreographer;

/**
 * The seek bar on top of videos, which looks like the one of the full player. The patch makes this a Kotlin function,
 * which Jetpack Compose calls to draw it instead of the one of the app.
 */
@SuppressWarnings("unused")
public final class VideoSeek {
    private static final int TRACK = 0x4DFFFFFF;
    /** The round ends of the lines, in dp. With them, the bar is as wide as the times below it. */
    private static final float SIDE = 2;
    /** Changes with every frame of the wave, so that the bar is drawn again. */
    private static final Object FRAME = ComposeState.create(0L);
    private static boolean waiting, playing;
    /** Of the wave, like in WavySeekBar. There is only one video at a time. */
    private static float amplitude, phase;
    private static long lastFrame;

    private final float value;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    private VideoSeek(float value) {
        this.value = value;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    public static Object of(float value) {
        return new VideoSeek(value >= 0 ? Math.min(value, 1) : 0);
    }

    /** Called when the play button is made, and again when it changes. */
    public static void playing(boolean value) {
        if (value == playing) return;
        playing = value;
        ComposeState.set(FRAME, SystemClock.uptimeMillis());
    }

    /** What the function does. */
    public Object invoke(Object scope) {
        try {
            long size = ComposeDraw.size(scope);
            draw(ComposeDraw.canvas(scope), Float.intBitsToFloat((int) (size >> 32)), Float.intBitsToFloat((int) size));
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not draw the seek bar of a video", e);
        }
        return null;
    }

    private void draw(Canvas canvas, float width, float height) {
        ComposeState.get(FRAME);
        long now = SystemClock.uptimeMillis();
        float elapsed = lastFrame == 0 ? 0 : Math.min(50, now - lastFrame), goal = playing ? 1 : 0;
        if (M3E.animationsEnabled()) {
            amplitude += (goal - amplitude) * Math.min(1, elapsed / 120);
            if (Math.abs(goal - amplitude) < 0.01f) amplitude = goal;
            phase = (phase + elapsed * 0.004f * amplitude) % (float) (2 * Math.PI);
        } else {
            amplitude = goal;
        }
        boolean moves = M3E.animationsEnabled() && (amplitude > 0 || goal > 0);
        lastFrame = moves ? now : 0;
        float dp = M3E.density(), left = SIDE * dp, right = width - left, middle = height / 2, gap = 7 * dp;
        float x = left + (right - left) * value, end = x - gap;
        paint.setStrokeWidth(4 * dp);
        if (x + gap < right) {
            paint.setColor(TRACK);
            canvas.drawLine(x + gap, middle, right, middle, paint);
        }
        paint.setColor(M3E.palette.primary);
        if (end > left) {
            float high = 3.5f * dp * amplitude;
            path.rewind();
            path.moveTo(left, middle + high * (float) Math.sin(-phase));
            for (float at = left; at < end; ) {
                at = Math.min(at + 2 * dp, end);
                path.lineTo(at, middle + high * (float) Math.sin((at - left) / (6 * dp) - phase));
            }
            canvas.drawPath(path, paint);
        }
        canvas.drawLine(x, middle - 7 * dp, x, middle + 7 * dp, paint);
        if (moves && !waiting) {
            waiting = true;
            Choreographer.getInstance().postFrameCallback(time -> {
                waiting = false;
                ComposeState.set(FRAME, time);
            });
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof VideoSeek && ((VideoSeek) other).value == value;
    }

    @Override
    public int hashCode() {
        return Float.hashCode(value);
    }
}
