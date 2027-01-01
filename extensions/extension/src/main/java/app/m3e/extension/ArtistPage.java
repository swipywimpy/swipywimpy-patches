package app.m3e.extension;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The page of an artist, which Jetpack Compose draws. The app gives it colors from a picture of the artist, and always
 * light text, so cards are a light veil here instead of a color of their own. All sizes are in dp.
 */
@SuppressWarnings("unused")
public final class ArtistPage {
    private static final float OUTER_CORNER = 20, INNER_CORNER = 5;
    private static final int WHITE = 0xFFFFFFFF;
    /** How strong the color of a quiet button is, compared to that of its icon. */
    private static final float TONAL = 0.2f;

    /** The colors of concert pages can be pale or black. This gray makes the first ones darker, and the others lighter. */
    static final long GRAY_VEIL = 0x59505050L;
    private static final Map<Object, Boolean> TINTED = new WeakHashMap<>();

    /** The button that is being drawn. Compose draws them one after another, on the main thread. */
    private static int icon;
    private static boolean main;
    private static int infoIcon;
    /** The side of a button that is drawn next, if another page already knows it. */
    private static int nextSide;

    private ArtistPage() {
    }

    /** Lists of songs, concerts and shows. The others are tiles. */
    public static boolean isRow(List<?> items, int index) {
        return GridRows.isRow(items, index) || isConcert(items, index);
    }

    /** Songs begin at the edge of the screen, and the others where the headings do. Both have 10dp less at their end. */
    private static boolean isSong(List<?> items, int index) {
        Object type = GridRows.call(items.get(index), "getType");
        return type instanceof String && ((String) type).endsWith("songs");
    }

    public static float outside(List<?> items, int index) {
        return isSong(items, index) ? 20 : 0;
    }

    public static float inside(List<?> items, int index) {
        if (isSong(items, index)) return 0;
        // The large covers of shows are 8dp from the top and bottom.
        return isConcert(items, index) ? 12 : 8;
    }

    /** The dates of concerts have only 2dp above and below them. */
    public static float height(List<?> items, int index) {
        return isConcert(items, index) ? 6 : 0;
    }

    private static boolean isConcert(List<?> items, int index) {
        return "concerts".equals(GridRows.call(items.get(index), "getType"));
    }

    /**
     * A concert on the page with all concerts of an artist. The artist page draws its concerts with a class made from the
     * one that is used there, and has put them on cards before.
     */
    public static boolean isConcertOfRoom(Object page, List<?> items, int index) {
        return page.getClass().getSuperclass() == Object.class && isConcert(items, index);
    }

    /** Pages of single concerts have light text on colors from a picture, like the ones of artists. */
    public static void tint(Object page) {
        TINTED.put(page, true);
    }

    public static long room(Object page) {
        return TINTED.containsKey(page) ? GRAY_VEIL << 32 : M3E.composeColor("m3e_row");
    }

    /** The color behind a date. In lists, which have the small size, it is a veil on the card. */
    public static long date(long color, float size) {
        boolean isDark = (color & 0x3F) == 0 && (color >>> 40 & 0xFF) < 0x80;
        if (size == 48) return isDark ? 0x1AFFFFFFL << 32 : color;
        // On pictures it looks like the round buttons at the top.
        return (color >>> 56) == 0xFF && (color & 0x3F) == 0 ? M3E.composeColor("m3e_nav_container") : color;
    }

    /** No line around it. */
    public static long dateEdge(long color, float size) {
        return 0;
    }

    public static float pull(List<?> items, int index) {
        return isSong(items, index) ? -8 : 0;
    }

    public static float top(int index) {
        return index == 0 ? OUTER_CORNER : INNER_CORNER;
    }

    public static float bottom(List<?> items, int index) {
        return index == items.size() - 1 ? OUTER_CORNER : INNER_CORNER;
    }

    public static long row(List<?> items, int index, String currentId, boolean playing) {
        boolean current = playing && currentId != null && currentId.equals(GridRows.call(items.get(index), "getId"));
        return (long) RowColors.veil(WHITE, current) << 32;
    }

    public static void button(int iconId, boolean isMain) {
        icon = iconId;
        main = isMain;
    }

    /** The color of a button next to the main one. Compose keeps ordinary colors in the upper half of a long. */
    public static long tonal(long content, long container, boolean isMain) {
        if (isMain || (content & 0x3F) != 0) return container;
        int color = (int) (content >>> 32);
        int alpha = Math.round((color >>> 24) * TONAL);
        return (long) (color & 0x00FFFFFF | alpha << 24) << 32;
    }

    public static boolean isMain() {
        return main;
    }

    /**
     * Notes on which side of the main button this one is. It is kept with the touches of the button, because the function
     * that draws its surface can run again without the one that called it.
     */
    public static void mark(int number) {
        if (infoIcon == 0 && M3E.resources() != null) {
            infoIcon = M3E.resources().getIdentifier("artist_headerbutton_info", "drawable", M3E.app());
        }
        // The one before the main button is for information, and the one after it has a star or other icons.
        RoundButtons.source(number).side = main ? 0 : icon == infoIcon ? 1 : 2;
    }

    /** 0 for a button of its own, 1 for the one before the main button and 2 for the one after it. */
    public static int side(int number) {
        PressSource source = RoundButtons.source(number);
        if (nextSide != 0) source.side = nextSide;
        nextSide = 0;
        return source.side;
    }

    public static void next(int side) {
        nextSide = side;
    }

    /** The corners of the button next to the main one: round on the outside, small on the side of the main button. */
    public static Object corner(boolean inner) {
        return inner ? MorphCorner.last().inner() : MorphCorner.round();
    }
}
