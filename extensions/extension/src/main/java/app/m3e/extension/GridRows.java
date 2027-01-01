package app.m3e.extension;

import android.util.Log;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Shapes and colors of song rows in carousels, which Jetpack Compose draws in columns. All sizes are in dp. */
@SuppressWarnings("unused")
public final class GridRows {
    private static final float OUTER_CORNER = 20;
    private static final float INNER_CORNER = 5;
    /** Set right before each row is drawn, by the same code that draws it. */
    private static final ThreadLocal<Integer> LAST = new ThreadLocal<>();

    /** What draws the items of pages whose covers have to be moved. Other pages share its class. */
    private static final Map<Object, Boolean> MARKED = Collections.synchronizedMap(new WeakHashMap<>());

    private GridRows() {
    }

    public static void mark(Object drawer) {
        MARKED.put(drawer, true);
    }

    public static boolean isMarked(Object drawer) {
        return MARKED.containsKey(drawer);
    }

    public static void setLast(int index) {
        LAST.set(index);
    }

    /** Grids like this can also hold tiles, which must stay as they are. */
    public static boolean isRow(List<?> items, int index) {
        Object type = call(items.get(index), "getType");
        return type instanceof String && (((String) type).endsWith("songs") || type.equals("stations")
                || ((String) type).endsWith("music-videos") || ((String) type).endsWith("episodes"));
    }

    /** Songs have space beside their covers, but the larger covers of radio shows and videos would touch the edge. */
    public static float inside(List<?> items, int index) {
        Object type = call(items.get(index), "getType");
        return type instanceof String && ((String) type).endsWith("songs") ? 0 : 8;
    }

    /** The space that the app leaves between the larger rows. They are cards now, with space inside of them instead. */
    public static float gap(float gap, List<?> items, int index) {
        return isRow(items, index) ? 0 : gap;
    }

    /** Songs have 20dp before their covers, and playlists only 12dp. */
    public static float pull(List<?> items, int index) {
        return inside(items, index) == 0 ? -8 : 0;
    }

    /**
     * Moves the rows to where their heading is. Every column has 10dp before it. Lists of songs begin at the edge of the
     * screen, and the others where the heading does.
     */
    public static float shift(List<?> items, int index) {
        return (inside(items, index) == 0 ? 10 : -10) + ShiftedItem.INSET;
    }

    /** Keeps the last column of songs away from the other edge. */
    public static float end(List<?> items, int index) {
        return inside(items, index) == 0 ? 10 : 0;
    }

    /** The space after the last item, so that it is as far from the edge as the first one. The items are moved within their places. */
    public static float rowEnd(float end, List<?> items, int rows, float start) {
        // A single item can be as wide as the page. With more space it would no longer fit, and could be dragged.
        if (items == null || items.size() < 2) return end;
        if (rows > 1 && start < 10 && !isRow(items, 0)) WIDE.put(System.identityHashCode(items), true);
        // With a single row, songs and videos are large cards like any other.
        float moved = rows > 1 && isRow(items, 0) ? shift(items, 0) - end(items, 0) : ShiftedItem.INSET;
        return Math.max(0, end + ShiftedItem.INSET + moved);
    }

    /** Lists that are meant for songs, which begin at the edge of the screen, but have albums in them. */
    private static final Map<Integer, Boolean> WIDE = Collections.synchronizedMap(new java.util.LinkedHashMap<Integer, Boolean>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, Boolean> eldest) {
            return size() > 50;
        }
    });

    public static boolean isWide(List<?> items) {
        return WIDE.containsKey(System.identityHashCode(items));
    }

    /** How far the covers in rows on artist pages move, to begin where the heading does. Columns of songs have moved already. */
    public static float coverShift(List<?> items, int index) {
        Object type = call(items.get(index), "getType");
        return type instanceof String && ((String) type).endsWith("songs") ? 0 : ShiftedItem.INSET;
    }

    /** The app shows a divider above every row but the first of a column. */
    public static float topCorner(boolean hasDivider) {
        return hasDivider ? INNER_CORNER : OUTER_CORNER;
    }

    /** The corners of each row, by its list and place. A single row can be drawn again, without the code that knows its place. */
    private static final Map<Long, float[]> CORNERS = Collections.synchronizedMap(new java.util.LinkedHashMap<Long, float[]>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, float[]> eldest) {
            return size() > 1000;
        }
    });

    public static void remember(float top, float bottom, List<?> items, int index) {
        CORNERS.put((long) System.identityHashCode(items) << 32 | index, new float[] {top, bottom});
    }

    /** The corners at the top and the bottom. */
    static float[] corners(boolean hasDivider, List<?> items, int index) {
        float[] known = CORNERS.get((long) System.identityHashCode(items) << 32 | index);
        if (known != null) return known;
        remember(topCorner(hasDivider), bottomCorner(index), items, index);
        return corners(hasDivider, items, index);
    }

    public static float bottomCorner(int index) {
        Integer last = LAST.get();
        return last != null && index < last ? INNER_CORNER : OUTER_CORNER;
    }

    /** Returns a Compose color, which keeps ordinary ARGB colors in the upper half of a long. */
    public static long color(List<?> items, int index, String currentId, boolean playing) {
        boolean current = playing && currentId != null && currentId.equals(call(items.get(index), "getId"));
        return M3E.composeColor(current ? "m3e_row_playing" : "m3e_row");
    }

    static Object call(Object item, String getter) {
        try {
            return item.getClass().getMethod(getter).invoke(item);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w("AM M3E", "A row has no " + getter, e);
            return null;
        }
    }
}
