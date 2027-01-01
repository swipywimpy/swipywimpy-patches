package app.m3e.extension;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** The lists of links at the end of the New and Radio pages, as rows that form a group. All sizes are in dp. */
@SuppressWarnings("unused")
public final class LinkRows {
    private static final float OUTER_CORNER = 20, INNER_CORNER = 5, TEXT_START = 16;
    private static final int FIRST = 1, LAST = 2;
    /** The place of each row in its list, by the function that is called when the row is tapped. */
    private static final Map<Object, Integer> PLACES = Collections.synchronizedMap(new WeakHashMap<>());

    private LinkRows() {
    }

    public static void add(Object onClick, int index, List<?> links) {
        PLACES.put(onClick, (index == 0 ? FIRST : 0) | (index == links.size() - 1 ? LAST : 0));
    }

    private static float corner(Object onClick, int end) {
        Integer place = PLACES.get(onClick);
        return place != null && (place & end) != 0 ? OUTER_CORNER : INNER_CORNER;
    }

    public static float topCorner(Object onClick) {
        return corner(onClick, FIRST);
    }

    public static float bottomCorner(Object onClick) {
        return corner(onClick, LAST);
    }

    /** Other pages have the same rows without a backdrop, where the text starts at the edge. */
    public static float textStart(Object onClick) {
        return PLACES.containsKey(onClick) ? TEXT_START : 0;
    }
}
