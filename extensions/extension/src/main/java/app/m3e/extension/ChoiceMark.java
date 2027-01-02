package app.m3e.extension;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.Log;

/**
 * The check boxes and radio buttons of Material, with the sizes from its specification. They take the place of circles that the
 * app draws itself. The patch makes this a Kotlin function, which Jetpack Compose calls to draw.
 */
@SuppressWarnings("unused")
public final class ChoiceMark {
    private static final float LINE = 2, BOX = 18, BOX_CORNER = 2, CIRCLE = 20, DOT = 10;

    private final boolean box, chosen;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tick = new Path();

    private ChoiceMark(boolean box, boolean chosen) {
        this.box = box;
        this.chosen = chosen;
    }

    public static Object box(boolean chosen) {
        return new ChoiceMark(true, chosen);
    }

    public static Object circle(boolean chosen) {
        return new ChoiceMark(false, chosen);
    }

    public Object invoke(Object scope) {
        try {
            long size = ComposeDraw.size(scope);
            float x = Float.intBitsToFloat((int) (size >> 32)) / 2, y = Float.intBitsToFloat((int) size) / 2;
            Canvas canvas = ComposeDraw.canvas(scope);
            paint.setColor(M3E.color(chosen ? "m3e_primary" : "m3e_on_surface_variant"));
            paint.setStrokeWidth(LINE * M3E.density());
            paint.setStyle(box && chosen ? Paint.Style.FILL : Paint.Style.STROKE);
            if (box) drawBox(canvas, x, y, M3E.density());
            else drawCircle(canvas, x, y, M3E.density());
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not draw a choice", e);
        }
        return null;
    }

    private void drawBox(Canvas canvas, float x, float y, float dp) {
        // A line is drawn on both sides of an edge, and must not stand out.
        float half = (chosen ? BOX : BOX - LINE) / 2 * dp, corner = (chosen ? BOX_CORNER : BOX_CORNER - LINE / 2) * dp;
        canvas.drawRoundRect(x - half, y - half, x + half, y + half, corner, corner, paint);
        if (!chosen) return;
        float left = x - BOX / 2 * dp, top = y - BOX / 2 * dp, unit = BOX * dp;
        tick.rewind();
        tick.moveTo(left + 0.2f * unit, top + 0.5f * unit);
        tick.lineTo(left + 0.4f * unit, top + 0.7f * unit);
        tick.lineTo(left + 0.8f * unit, top + 0.3f * unit);
        paint.setColor(M3E.color("m3e_on_primary"));
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(tick, paint);
    }

    private void drawCircle(Canvas canvas, float x, float y, float dp) {
        canvas.drawCircle(x, y, (CIRCLE - LINE) / 2 * dp, paint);
        if (!chosen) return;
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(x, y, DOT / 2 * dp, paint);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ChoiceMark && ((ChoiceMark) other).box == box && ((ChoiceMark) other).chosen == chosen;
    }

    @Override
    public int hashCode() {
        return (box ? 2 : 0) + (chosen ? 1 : 0);
    }
}
