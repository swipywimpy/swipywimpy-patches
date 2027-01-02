package app.m3e.extension;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.Log;

import java.util.Objects;

/**
 * Takes the place of a thin line between two rows of a card. It draws a gap in the color of the page, with the small round corners
 * that rows have elsewhere, so that the card looks like one for each row. The patch makes this a Kotlin function, which Jetpack
 * Compose calls to draw. All sizes are in dp.
 */
@SuppressWarnings("unused")
public final class RowGap {
    /** How far the card goes on beside the line. */
    private final float start, end;
    private final String color;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    private RowGap(float start, float end, String color) {
        this.start = start;
        this.end = end;
        this.color = color;
    }

    public static Object create(float start, float end, String color) {
        return new RowGap(start, end, color);
    }

    public Object invoke(Object scope) {
        Context context = M3E.context;
        if (context == null) return null;
        try {
            float dp = context.getResources().getDisplayMetrics().density;
            boolean mirrored = context.getResources().getConfiguration().getLayoutDirection() == 1;
            long size = ComposeDraw.size(scope);
            float width = Float.intBitsToFloat((int) (size >> 32)), middle = Float.intBitsToFloat((int) size) / 2;
            float left = -(mirrored ? end : start) * dp, right = width + (mirrored ? start : end) * dp;
            float gap = RowBackground.HALF_GAP * dp, corner = RowBackground.INNER_CORNER * dp;
            path.rewind();
            for (int side = -1; side <= 1; side += 2) {
                // From the middle of the gap to the row above or below it, with what its two corners leave free.
                float edge = middle + side * gap, far = edge + side * corner;
                path.moveTo(left, middle);
                path.lineTo(left, far);
                path.quadTo(left, edge, left + corner, edge);
                path.lineTo(right - corner, edge);
                path.quadTo(right, edge, right, far);
                path.lineTo(right, middle);
                path.close();
            }
            paint.setColor(M3E.color(color));
            ComposeDraw.canvas(scope).drawPath(path, paint);
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not draw a gap between rows", e);
        }
        return null;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof RowGap && ((RowGap) other).start == start && ((RowGap) other).end == end && ((RowGap) other).color.equals(color);
    }

    @Override
    public int hashCode() {
        return Objects.hash(start, end, color);
    }
}
