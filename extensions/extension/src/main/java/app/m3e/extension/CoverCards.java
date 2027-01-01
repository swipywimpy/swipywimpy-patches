package app.m3e.extension;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/** Cards with covers on the pages made with Jetpack Compose. Other pages share their code, but keep their look. */
@SuppressWarnings("unused")
public final class CoverCards {
    /** What draws the lists with mixed contents. Every page has its own, but of the same class. */
    private static final Set<Object> mixed = Collections.newSetFromMap(new WeakHashMap<>());
    private static boolean onPage;
    private static int index = -1, count;
    /** Tells when the item that is drawn next is pressed. */
    private static Object touches;

    private CoverCards() {
    }

    public static void addPage(Object page, Object drawsMixed) {
        String name = page.getClass().getSimpleName();
        if (name.equals("NewTabFragment") || name.equals("RadioFragment") || name.equals("CuratorLabelFragment")) mixed.add(drawsMixed);
    }

    /** Called before each item is drawn, right before the function below is used for it. */
    public static void setOwner(Object owner, boolean ofPage) {
        onPage = ofPage || mixed.contains(owner);
        index = -1;
    }

    /** The place of the item in its list, if its page is Radio. */
    public static void setIndex(int value, List<?> items, boolean ofRadio) {
        if (!ofRadio) return;
        index = value;
        count = items == null ? 0 : items.size();
    }

    /** The stations at the top of Radio, three in a row. All of them get narrower, so that the last one keeps its place. */
    public static boolean isTile(String title) {
        return onPage && title == null && index >= 0;
    }

    public static float tileShift() {
        return StationsCard.shift(index);
    }

    public static float tileShiftDown() {
        return StationsCard.shiftDown(index / StationsCard.COLUMNS);
    }

    public static float tileEnd() {
        return StationsCard.end();
    }

    private static boolean isLastRow() {
        return index / StationsCard.COLUMNS == (count - 1) / StationsCard.COLUMNS;
    }

    /** The edge of the card below the last row. */
    public static float tileBottom() {
        return isLastRow() ? StationsCard.bottom(index / StationsCard.COLUMNS) : 0;
    }

    /** What draws the card behind a row of stations, which its first one does. */
    public static Object tileCard() {
        return index % StationsCard.COLUMNS == 0 ? new StationsCard(index / StationsCard.COLUMNS, isLastRow()) : null;
    }

    public static void setTouches(Object source) {
        touches = source;
    }

    public static Object getTouches() {
        return touches;
    }

    private static boolean titled;

    /** Called when a cover begins to be drawn, and the function below when it takes its shape. */
    public static void setTitle(String title) {
        titled = title != null;
    }

    public static boolean hasTitle() {
        return titled;
    }

    /** Pictures without a title stay as they are, like the stations at the top of Radio. */
    public static boolean isCard(String title) {
        return onPage && title != null;
    }
}
