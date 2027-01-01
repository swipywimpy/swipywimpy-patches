package app.m3e.extension;

import android.os.Bundle;
import android.util.Log;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Material color roles and shapes for the settings, which are drawn by Jetpack Compose. All sizes are in dp. */
@SuppressWarnings("unused")
public final class SettingsLook {
    private static final float OUTER_CORNER = 20, INNER_CORNER = 5;

    private SettingsLook() {
    }

    public static float topCorner(int index) {
        return index == 0 ? OUTER_CORNER : INNER_CORNER;
    }

    public static float bottomCorner(int index, List<?> rows) {
        return index == rows.size() - 1 ? OUTER_CORNER : INNER_CORNER;
    }

    /** The place of each offer on the subscription page, whose rows do not know it, and what has such rows as its contents. */
    private static final Map<Object, Integer> OFFERS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> SPLIT = Collections.synchronizedMap(new WeakHashMap<>());
    private static final int FIRST = 1, LAST = 2;

    public static void offer(Object offer, int index, List<?> offers) {
        OFFERS.put(offer, (index == 0 ? FIRST : 0) | (index == offers.size() - 1 ? LAST : 0));
    }

    /** The chosen one is round on all sides, like in Google's segmented lists. */
    public static float offerCorner(Object offer, boolean chosen, boolean top) {
        Integer place = OFFERS.get(offer);
        return chosen || place == null || (place & (top ? FIRST : LAST)) != 0 ? OUTER_CORNER : INNER_CORNER;
    }

    public static long offerColor(boolean chosen) {
        return chosen ? secondaryContainer() : segment();
    }

    /** Called with the contents of a card whose rows have shapes of their own, so that it is not seen between them. */
    public static void split(Object contents) {
        SPLIT.put(contents, true);
    }

    public static long card(Object contents) {
        return SPLIT.containsKey(contents) ? 0 : segment();
    }

    /** The title that a page of choices was opened with. The app does not show it. */
    public static String title(Object page) {
        try {
            Bundle arguments = (Bundle) page.getClass().getMethod("getArguments").invoke(page);
            Object title = arguments == null ? null : arguments.get("title");
            if (title instanceof Integer && M3E.context != null) return M3E.context.getString((Integer) title);
            return title instanceof String ? (String) title : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w("AM M3E", "A page has no title", e);
            return null;
        }
    }

    public static long segment() {
        return M3E.composeColor("m3e_row");
    }

    public static long primary() {
        return M3E.composeColor("m3e_primary");
    }

    public static long onPrimary() {
        return M3E.composeColor("m3e_on_primary");
    }

    public static long secondaryContainer() {
        return M3E.composeColor("m3e_secondary_container");
    }

    public static long onSurfaceVariant() {
        return M3E.composeColor("m3e_on_surface_variant");
    }

    public static long outline() {
        return M3E.composeColor("m3e_outline");
    }

    public static long surfaceHighest() {
        return M3E.composeColor("m3e_surface_highest");
    }

    public static long dialog() {
        return M3E.composeColor("m3e_dialog");
    }

    public static long onSurface() {
        return M3E.composeColor("m3e_on_surface");
    }
}
