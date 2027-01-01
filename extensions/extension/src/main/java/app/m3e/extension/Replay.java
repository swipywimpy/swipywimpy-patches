package app.m3e.extension;

import android.graphics.Color;

import java.util.List;

/** The Replay pages: shapes and colors of their rows, months and cards, which Jetpack Compose draws. All sizes are in dp. */
@SuppressWarnings("unused")
public final class Replay {
    private static final float OUTER_CORNER = 20, INNER_CORNER = 5;
    private static final float CAROUSEL_EDGE = 10, LIST_EDGE = 20;
    private static final float TAB_OUTER_CORNER = 20, TAB_INNER_CORNER = 8;

    /** The item that is drawn next. */
    private static Object item;
    private static boolean carousel;
    private static float top, bottom;

    private static boolean selected, firstTab, lastTab;

    private Replay() {
    }

    /** Called before each item is drawn. Returns if the item keeps its divider, which songs do not. */
    public static boolean setItem(int index, List<?> items, Object layout, boolean divider) {
        item = items.get(index);
        carousel = layout instanceof Enum && ((Enum<?>) layout).name().equals("Swiping");
        String type = String.valueOf(GridRows.call(item, "getType"));
        boolean song = type.endsWith("songs") || type.endsWith("song-period-summaries");
        if (carousel) {
            // Ordinary songs come here through the code for other carousels, which has already taken the divider away.
            float[] corners = GridRows.corners(divider, items, index);
            top = corners[0];
            bottom = corners[1];
        } else {
            top = index == 0 ? OUTER_CORNER : INNER_CORNER;
            bottom = index == items.size() - 1 ? OUTER_CORNER : INNER_CORNER;
        }
        return divider && !song;
    }

    public static float top() {
        return top;
    }

    public static float bottom() {
        return bottom;
    }

    /** Carousels begin where their headings do. The pages with all items have a title that begins at the edge of the list. */
    public static float shift() {
        return carousel ? ShiftedItem.INSET : 0;
    }

    /** Rows begin at the edge of the screen, with space beside their covers. In carousels, their cards move to the headings. */
    public static float rowShift() {
        return carousel ? CAROUSEL_EDGE + ShiftedItem.INSET : 0;
    }

    public static float rowStart() {
        return carousel ? CAROUSEL_EDGE : LIST_EDGE;
    }

    /** Lists already have this space at their end. */
    public static float rowEnd() {
        return carousel ? CAROUSEL_EDGE : 0;
    }

    public static long rowColor(String currentId, boolean playing) {
        boolean current = false;
        if (playing && currentId != null) {
            Object song = item.getClass().getSimpleName().equals("MusicSummaries") ? GridRows.call(item, "unwrapEntity") : item;
            current = song != null && currentId.equals(GridRows.call(song, "getId"));
        }
        return M3E.composeColor(current ? "m3e_row_playing" : "m3e_row");
    }

    public static void setTab(boolean isSelected, int index, List<?> tabs) {
        selected = isSelected;
        firstTab = index == 0;
        lastTab = index == tabs.size() - 1;
    }

    /** A connected button group: the selected button is fully round, the others only at the ends of the group. */
    public static float tabStart() {
        return selected || firstTab ? TAB_OUTER_CORNER : TAB_INNER_CORNER;
    }

    public static float tabEnd() {
        return selected || lastTab ? TAB_OUTER_CORNER : TAB_INNER_CORNER;
    }

    public static long tabColor() {
        return M3E.composeColor(selected ? "m3e_primary" : "m3e_secondary_container");
    }

    public static long selectedText() {
        return M3E.composeColor("m3e_on_primary");
    }

    public static long tonal() {
        return M3E.composeColor("m3e_secondary_container");
    }

    /** The button on the picture of the highlight reel has white text in both themes, so it takes the darker of two colors. */
    public static long underWhite() {
        boolean lightTheme = Color.luminance(M3E.color("m3e_primary")) < Color.luminance(M3E.color("m3e_secondary_container"));
        return M3E.composeColor(lightTheme ? "m3e_primary" : "m3e_secondary_container");
    }

    public static long onTonal() {
        return M3E.composeColor("m3e_on_secondary_container");
    }
}
