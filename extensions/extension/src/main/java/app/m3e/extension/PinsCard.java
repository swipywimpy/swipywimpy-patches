package app.m3e.extension;

import android.content.Context;
import android.graphics.Paint;
import android.util.Log;

import java.util.List;

/**
 * The card behind the pinned covers on the Library screen. The covers are separate cells of the grid that makes up the
 * whole screen, so the card is drawn behind that grid, around the cells it has at the moment. The patch makes this a
 * Kotlin function, which Jetpack Compose calls to draw, and fills in the methods that need obfuscated names.
 */
@SuppressWarnings("unused")
public final class PinsCard {
    private static final float CORNER = 20;
    /** Half of the space between a name and the cover below it. It is larger, so that names belong to the cover above. */
    private static final float HALF_ROW_GAP = 8;
    private static final String KEY = "library-pin_item";

    private static int columns = 3, count;
    private static String firstKey, lastKey;

    private final Object state;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public PinsCard(Object state) {
        this.state = state;
    }

    public static void setColumns(int count) {
        columns = count;
    }

    /** Called for each cell. */
    public static void onCell(String key, int index, List<?> pins) {
        LibraryOpening.onPin();
        if (index == 0) firstKey = key;
        count = pins.size();
        if (index == count - 1) lastKey = key;
    }

    public static float shift(int index) {
        return CoverGrid.shift(index % columns, columns);
    }

    public static float end() {
        return CoverGrid.narrower(columns);
    }

    public static float above(int index) {
        return index < columns ? CoverGrid.SPACE : HALF_ROW_GAP;
    }

    public static float below(int index) {
        return index / columns == (count - 1) / columns ? CoverGrid.SPACE : HALF_ROW_GAP;
    }

    public Object invoke(Object scope) {
        try {
            draw(scope);
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not draw the card behind the pins", e);
        }
        return null;
    }

    private void draw(Object scope) {
        Context context = M3E.context;
        Object layout = layout(state);
        if (context == null || layout == null) return;
        int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right = Integer.MIN_VALUE, bottom = Integer.MIN_VALUE;
        boolean first = false, last = false;
        for (Object item : items(layout)) {
            Object key = key(item);
            if (!(key instanceof String) || !((String) key).startsWith(KEY)) continue;
            // Both are two numbers in one: horizontal in the upper half, vertical in the lower one.
            long offset = offset(item), size = size(item);
            int x = (int) (offset >> 32), y = (int) offset + paddingBefore(layout);
            left = Math.min(left, x);
            top = Math.min(top, y);
            right = Math.max(right, x + (int) (size >> 32));
            bottom = Math.max(bottom, y + (int) size);
            first |= key.equals(firstKey);
            last |= key.equals(lastKey);
        }
        if (left > right) return;
        float density = context.getResources().getDisplayMetrics().density;
        float corner = CORNER * density;
        // The grid only has the rows that are on the screen, but the card goes on.
        float above = first ? 0 : corner * 4, below = last ? 0 : corner * 4;
        // A single row that is not full still gets a card of the full width.
        if (columns > 1 && M3E.isMirrored()) left = 0;
        else if (columns > 1) right = Math.max(right, width(layout));
        paint.setColor(M3E.color("m3e_row"));
        ComposeDraw.canvas(scope).drawRoundRect(left, top - above, right, bottom + below, corner, corner, paint);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PinsCard && ((PinsCard) other).state == state;
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(state);
    }

    private static Object layout(Object state) {
        return null;
    }

    private static List<?> items(Object layout) {
        return null;
    }

    /** Items count from the end of the padding that comes before the first one. */
    private static int paddingBefore(Object layout) {
        return 0;
    }

    /** The size of the visible part. */
    private static long viewport(Object layout) {
        return 0;
    }

    private static int width(Object layout) {
        return (int) (viewport(layout) >> 32);
    }

    private static Object key(Object item) {
        return null;
    }

    private static long offset(Object item) {
        return 0;
    }

    private static long size(Object item) {
        return 0;
    }
}
