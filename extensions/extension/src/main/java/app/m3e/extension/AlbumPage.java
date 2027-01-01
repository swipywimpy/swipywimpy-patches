package app.m3e.extension;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The page of an album, which Jetpack Compose draws. The app gives it colors from the cover. Sizes are in dp, and colors
 * are ARGB in the upper half of a long.
 */
@SuppressWarnings("unused")
public final class AlbumPage {
    private static final float OUTER_CORNER = 20, INNER_CORNER = 5;
    /** For songs whose place is not known. */
    private static final float ALONE_CORNER = 14;

    /** How round the corners of songs are, at the top and at the bottom. */
    private static final Map<Object, float[]> PLACES = new WeakHashMap<>();
    /** The song that is being drawn. Compose draws them one after another, on the main thread. */
    private static float[] place, current;

    private AlbumPage() {
    }

    /** The list also has the headings of discs and works, which songs are grouped by. */
    public static void place(Object list, int index) {
        List<?> items = (List<?>) list;
        place = new float[] {isSame(items, index, index - 1) ? INNER_CORNER : OUTER_CORNER,
                isSame(items, index, index + 1) ? INNER_CORNER : OUTER_CORNER};
    }

    private static boolean isSame(List<?> items, int index, int other) {
        if (other < 0 || other >= items.size()) return false;
        Object item = items.get(index), next = items.get(other);
        // Songs that are not loaded yet are missing.
        return item == null || next == null || item.getClass() == next.getClass();
    }

    /** What the row knows about its song. */
    public static void song(Object song) {
        PLACES.put(song, place);
    }

    public static void row(Object song) {
        current = PLACES.get(song);
    }

    public static float top() {
        return current == null ? ALONE_CORNER : current[0];
    }

    public static float bottom() {
        return current == null ? ALONE_CORNER : current[1];
    }

    /** At the end of the names of favorites, where it cannot be seen. So a name changes with it, and is drawn again. */
    private static final char MARK = '\u2060';
    /** What makes the titles of favorites. */
    private static final Map<Object, Boolean> STARRED = new WeakHashMap<>();
    private static boolean favorite, starred;

    public static void favorite(boolean value) {
        favorite = value;
    }

    /** Called right after the function above. */
    public static void keep(Object maker) {
        if (favorite) STARRED.put(maker, true);
    }

    public static void title(Object maker) {
        starred = STARRED.containsKey(maker);
    }

    /** Called right after the function above. */
    public static String mark(String name) {
        return starred && name != null ? name + MARK : name;
    }

    public static boolean isMarked(String name) {
        return name != null && !name.isEmpty() && name.charAt(name.length() - 1) == MARK;
    }

    /** With a space for the star. */
    public static String unmark(String name) {
        return isMarked(name) ? name.substring(0, name.length() - 1) + '\u00A0' : name;
    }

    /** Stars are gray: on these pages, a fainter version of the color of their titles. */
    public static long star(long title) {
        // Colors with a color space are kept in another way.
        if ((title & 0x3F) != 0) return 0x99FFFFFFL << 32;
        return title & 0xFFFFFF00000000L | 0x99L << 56;
    }

    /** What the app puts behind a title for its star. */
    private static final char STAR = '\u2014';
    private static final String NARROW = " .,:;'!|()[]-iljtfrI";
    private static boolean starFollows;

    public static void follows(String text) {
        starFollows = text != null && text.indexOf(STAR) >= 0;
    }

    /** The app has left out one letter for the dots. The space before a star needs another one, or two narrow ones. */
    public static String cut(String name) {
        int end = name.length();
        if (!starFollows) return name + '\u2026';
        if (end > 1 && NARROW.indexOf(name.charAt(--end)) >= 0 && end > 1) end--;
        return name.substring(0, end) + '\u2026' + '\u00A0';
    }

    /** The color of the buttons beside the main one, for the color of their icons. */
    public static long button(long icon) {
        return (icon & 0x3F) != 0 ? 0x33FFFFFFL << 32 : ArtistPage.tonal(icon, 0, false);
    }
}
