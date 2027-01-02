package app.m3e.extension;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.Log;

/**
 * The card behind the stations at the top of Radio, like the one behind the pinned covers in Library. The first station
 * of every row draws the part of its row. The patch makes this a Kotlin function, which Jetpack Compose calls to draw.
 */
@SuppressWarnings("unused")
public final class StationsCard {
    static final int COLUMNS = 3;
    private static final float INSET = CoverGrid.SPACE, GAP = CoverGrid.COLUMN_GAP;
    /** What the app leaves between two rows. */
    private static final float ROW_GAP = 18;
    private static final float CORNER = 20;

    private final int row;
    private final boolean last;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    StationsCard(int row, boolean last) {
        this.row = row;
        this.last = last;
    }

    /** The stations get narrower to make room for the edges of the card. */
    static float end() {
        return CoverGrid.narrower(COLUMNS);
    }

    static float shift(int index) {
        return CoverGrid.shift(index % COLUMNS, COLUMNS);
    }

    /** Moves the rows closer together. The card itself begins 8dp above its place, like the one in Library. */
    static float shiftDown(int row) {
        return INSET - 8 + row * (INSET - ROW_GAP);
    }

    /** Room for the edge of the card below the last row, unless that has moved up far enough. */
    static float bottom(int row) {
        return Math.max(0, INSET + shiftDown(row));
    }

    public Object invoke(Object scope) {
        try {
            draw(scope);
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not draw the card behind the stations", e);
        }
        return null;
    }

    private void draw(Object scope) {
        Context context = M3E.context;
        if (context == null) return;
        float dp = context.getResources().getDisplayMetrics().density;
        // This is the size of the station with the space it gave up. Below the last row, that can include the edge.
        boolean first = row == 0;
        long size = ComposeDraw.size(scope);
        float width = Float.intBitsToFloat((int) (size >> 32)), height = Float.intBitsToFloat((int) size);
        float left = -INSET * dp, right = left + COLUMNS * width + (COLUMNS - 1) * GAP * dp;
        if (M3E.isMirrored()) {
            float start = left;
            left = width - right;
            right = width - start;
        }
        float top = first ? -INSET * dp : 0;
        // The next row is drawn over this one, so the space between them only has to be large enough.
        float bottom = height + (last ? INSET - bottom(row) : 2 * GAP) * dp;
        float above = first ? CORNER * dp : 0, below = last ? CORNER * dp : 0;
        Path path = new Path();
        path.addRoundRect(left, top, right, bottom,
                new float[] {above, above, above, above, below, below, below, below}, Path.Direction.CW);
        // The color of rows can be transparent, which would show where the parts overlap.
        paint.setColor(over(M3E.color("m3e_row"), M3E.color("background_color")));
        ComposeDraw.canvas(scope).drawPath(path, paint);
    }

    private static int over(int color, int page) {
        int alpha = color >>> 24, result = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int part = ((color >> shift & 0xFF) * alpha + (page >> shift & 0xFF) * (255 - alpha) + 127) / 255;
            result = result << 8 | part;
        }
        return result;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof StationsCard && ((StationsCard) other).row == row && ((StationsCard) other).last == last;
    }

    @Override
    public int hashCode() {
        return 2 * row + (last ? 1 : 0);
    }
}
