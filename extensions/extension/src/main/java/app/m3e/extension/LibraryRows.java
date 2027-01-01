package app.m3e.extension;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Shapes and colors of the menu on the Library screen, which is drawn by Jetpack Compose. All sizes are in dp. */
@SuppressWarnings("unused")
public final class LibraryRows {
    private static final float OUTER_CORNER = 20;
    private static final float INNER_CORNER = 5;
    /** The rows of each version of the menu: normal, being edited, and downloads. */
    private static final Map<Object, List<?>> MENUS = new ConcurrentHashMap<>();

    private LibraryRows() {
    }

    public static void setRows(Object menu, List<?> rows) {
        if (menu != null && rows != null) MENUS.put(menu, rows);
    }

    public static float topCorner(Object menu, Object row) {
        LibraryOpening.onRow();
        List<?> rows = rows(menu);
        return rows == null || rows.indexOf(row) <= 0 ? OUTER_CORNER : INNER_CORNER;
    }

    public static float bottomCorner(Object menu, Object row) {
        List<?> rows = rows(menu);
        int index = rows == null ? -1 : rows.indexOf(row);
        return index == -1 || index == rows.size() - 1 ? OUTER_CORNER : INNER_CORNER;
    }

    private static List<?> rows(Object menu) {
        return menu == null ? null : MENUS.get(menu);
    }

    public static long rowColor() {
        return M3E.composeColor("m3e_row");
    }

    public static long tileColor() {
        return M3E.composeColor("m3e_icon_tile");
    }

    public static long iconColor() {
        return M3E.composeColor("m3e_tab_active");
    }
}
