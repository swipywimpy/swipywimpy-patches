package app.m3e.extension;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.Log;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Objects;

/**
 * The card behind a row of a list that is made with Jetpack Compose: round at both ends of the list, with small round corners in
 * between. The patch makes this a Kotlin function, which Jetpack Compose calls to draw. All sizes are in dp.
 */
@SuppressWarnings("unused")
public final class RowCard {
    private static final int OUTER_CORNER = 20;
    /**
     * Where a row is in its list. Every function of Jetpack Compose gets a number that says what has changed. It keeps these two
     * bits of it without using them, also when it makes a row again without the rest of the list.
     */
    private static final int BELOW_ANOTHER = 1 << 30, ABOVE_ANOTHER = 1 << 31;

    /** What the patch says about the row that is being made, just before it asks for its card. */
    private static int count, place;
    private static float side;
    private static String color;

    private final boolean first, last;
    /** How far the card is from the sides of what it is drawn behind. */
    private final float inset;
    private final String name;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    private RowCard(boolean first, boolean last, float inset, String name) {
        this.first = first;
        this.last = last;
        this.inset = inset;
        this.name = name;
    }

    public static int first() {
        return ABOVE_ANOTHER;
    }

    public static int middle() {
        return BELOW_ANOTHER | ABOVE_ANOTHER;
    }

    public static int last() {
        return BELOW_ANOTHER;
    }

    /** Called when a list makes one of its rows. The function that does so has the list with all of them in one of its fields. */
    public static void list(Object rows, Object scope, Object index) {
        count = 0;
        for (Field field : rows.getClass().getDeclaredFields()) {
            try {
                field.setAccessible(true);
                Object value = field.get(rows);
                if (value instanceof List) count = ((List<?>) value).size();
            } catch (ReflectiveOperationException | RuntimeException e) {
                Log.w("AM M3E", "Could not count the rows", e);
            }
            if (count > 0) break;
        }
        at(index instanceof Number ? ((Number) index).intValue() : 0);
    }

    public static void at(int index) {
        sides(index == 0, index < count - 1);
    }

    public static void sides(boolean first, boolean more) {
        onSheet((first ? 0 : BELOW_ANOTHER) | (more ? ABOVE_ANOTHER : 0));
    }

    /** Where the row is that the list is making. */
    public static int place() {
        return place;
    }

    public static void onPage(int flags) {
        row(flags, 20, "m3e_row");
    }

    public static void onSheet(int flags) {
        row(flags, 20, "m3e_sheet_row");
    }

    /** For rows that are in something with its own space at the sides, which is a bit more than what cards have. */
    public static void inColumn(int flags) {
        row(flags, -4, "m3e_sheet_row");
    }

    private static void row(int flags, float inset, String name) {
        place = flags & (BELOW_ANOTHER | ABOVE_ANOTHER);
        side = inset;
        color = name;
    }

    public static Object create() {
        return new RowCard((place & BELOW_ANOTHER) == 0, (place & ABOVE_ANOTHER) == 0, side, color);
    }

    /** The app gives a row a color of its own while it is moved to another place. */
    public static Object create(long background) {
        return background >>> 56 == 0 ? create() : new RowCard(true, true, side, "m3e_surface_highest");
    }

    public Object invoke(Object scope) {
        Canvas canvas = null;
        int saved = 0;
        try {
            canvas = ComposeDraw.canvas(scope);
            saved = canvas.save();
            long size = ComposeDraw.size(scope);
            float dp = M3E.density(), above = (first ? OUTER_CORNER : RowBackground.INNER_CORNER) * dp, below = (last ? OUTER_CORNER : RowBackground.INNER_CORNER) * dp;
            path.rewind();
            path.addRoundRect(
                    inset * dp, RowBackground.HALF_GAP * dp,
                    Float.intBitsToFloat((int) (size >> 32)) - inset * dp, Float.intBitsToFloat((int) size) - RowBackground.HALF_GAP * dp,
                    new float[] {above, above, above, above, below, below, below, below}, Path.Direction.CW);
            paint.setColor(M3E.color(name));
            canvas.drawPath(path, paint);
            canvas.clipPath(path);
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not draw the card behind a row", e);
        }
        ComposeDraw.content(scope);
        if (canvas != null) canvas.restoreToCount(saved);
        return null;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof RowCard)) return false;
        RowCard card = (RowCard) other;
        return card.first == first && card.last == last && card.inset == inset && card.name.equals(name);
    }

    @Override
    public int hashCode() {
        return Objects.hash(first, last, inset, name);
    }
}
