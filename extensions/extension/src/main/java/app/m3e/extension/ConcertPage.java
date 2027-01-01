package app.m3e.extension;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The page of a single concert, which Jetpack Compose draws. It has colors from a picture and always light text, like the
 * one of an artist. Sizes are in dp, and colors are ARGB in the upper half of a long.
 */
@SuppressWarnings("unused")
public final class ConcertPage {
    private static final float OUTER_CORNER = 20, INNER_CORNER = 5;
    /** Buttons are drawn by functions for the whole app. These colors, which nothing else has, tell which one it is. */
    private static final long FIRST = 0xE6FFFFFFL << 32, SECOND = 0x735C5C5CL << 32, ALONE = 0xE7FFFFFFL << 32;
    private static final long DARK = 0xFF1D1B20L << 32, LIGHT = 0xFFFFFFFFL << 32;

    private ConcertPage() {
    }

    /** 0 for a single button, 1 for the first of two and 2 for the second one. */
    public static long container(int place) {
        return place == 0 ? ALONE : place == 1 ? FIRST : SECOND;
    }

    public static long content(int place) {
        return place == 2 ? LIGHT : DARK;
    }

    /** The side of the button that is round, or 0 if all are. */
    public static int side(long container) {
        return container == FIRST ? 1 : container == SECOND ? 2 : 0;
    }

    /** Medium buttons are 56dp high. */
    public static float height(long container) {
        return side(container) != 0 || container == ALONE ? 56 : 48;
    }

    /** The date is the first of the two cards, and the place the last one. */
    private static boolean isFirst(String tag) {
        return tag != null && tag.contains("calendar");
    }

    public static float top(String tag) {
        return isFirst(tag) ? OUTER_CORNER : INNER_CORNER;
    }

    public static float bottom(String tag) {
        return isFirst(tag) ? INNER_CORNER : OUTER_CORNER;
    }

    /** The same as for the list of concerts below. */
    public static long card() {
        return ArtistPage.GRAY_VEIL << 32;
    }

    public static long iconButton() {
        return 0x33FFFFFFL << 32;
    }

    /** Where cities are in the list of search results: how round their corners are, at the top and at the bottom. */
    private static final Map<Object, float[]> CITIES = new WeakHashMap<>();

    public static void city(Object city, int index, int last) {
        CITIES.put(city, new float[] {index == 0 ? OUTER_CORNER : INNER_CORNER, index == last ? OUTER_CORNER : INNER_CORNER});
    }

    /** The same rows are used for places that have a card already. */
    public static boolean isCity(Object city) {
        return city != null && CITIES.containsKey(city);
    }

    public static float cityTop(Object city) {
        return CITIES.get(city)[0];
    }

    public static float cityBottom(Object city) {
        return CITIES.get(city)[1];
    }

    /** They are on a sheet, which has a color of its own, so this is a veil of the text color. */
    public static long onSheet() {
        return (long) (M3E.color("m3e_on_surface") & 0xFFFFFF | 0x14 << 24) << 32;
    }

    /** Two lists have large pictures, which are not in rows. */
    public static boolean isGrid(String list) {
        return list != null && (list.contains("popular-concerts") || list.contains("favorite-artists-concerts"));
    }

    public static long primary() {
        return M3E.composeColor("m3e_primary");
    }

    /** The shapes of the buttons for city, dates and genres: each one if it is not chosen, and the one of those that are. */
    private static final Object[] FILTERS = new Object[4];
    private static final float OUTER = 20, INNER = 8;

    private static int filter(int place, boolean chosen) {
        return chosen ? FILTERS.length - 1 : place;
    }

    /** The shape that was made before, or null. Keeping it lets Compose see that nothing has changed. */
    public static Object filterShape(int place, boolean chosen) {
        return FILTERS[filter(place, chosen)];
    }

    public static void setFilterShape(int place, boolean chosen, Object shape) {
        FILTERS[filter(place, chosen)] = shape;
    }

    public static float filterStart(int place, boolean chosen) {
        return chosen || place == 0 ? OUTER : INNER;
    }

    public static float filterEnd(int place, boolean chosen) {
        return chosen || place == 2 ? OUTER : INNER;
    }

    /** Whether a chip is one of these buttons, by its shape. */
    public static boolean isFilter(Object shape) {
        if (shape != null) for (Object known : FILTERS) if (known == shape) return true;
        return false;
    }

    public static float filterHeight(float height, Object shape) {
        return isFilter(shape) ? 40 : height;
    }
}
