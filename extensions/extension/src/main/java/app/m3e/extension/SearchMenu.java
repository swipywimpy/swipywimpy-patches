package app.m3e.extension;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.WindowInsets;

/**
 * The menu on the Search page, which stays where it is while the title scrolls away. The search field stops beside it, so it
 * gets narrower on its way there. The patch makes this the space at the sides of the field, which Compose asks for while it
 * measures, so nothing has to be composed again for that.
 */
@SuppressWarnings("unused")
public final class SearchMenu {
    public static final Object SPACE = new SearchMenu();
    /** The button and the gap to it, in dp. */
    private static final float WIDTH = 40 + 8;
    /** How far the field is from its place at the top when it begins to get narrower, and when it is done, in dp. In between it goes around the button. */
    private static final float START = 63, END = 15;

    private static Object space;
    /** How much of the space the scrolled page asks for, and how much of that is there: none while something is searched. */
    private static float wanted, shown = 1;
    private static boolean searching;
    private static ValueAnimator animator;

    private SearchMenu() {
    }

    /** Called while the page is composed, which happens whenever the field moves. */
    public static void place(float distance, boolean isSearching, boolean isWide) {
        if (!isSearching) {
            float part = (START - distance / M3E.density()) / (START - END);
            wanted = isWide ? 0 : (float) Math.sin(Math.max(0, Math.min(1, part)) * Math.PI / 2);
        }
        if (isSearching != searching) {
            searching = isSearching;
            if (animator != null) animator.cancel();
            // The app shows the page again at once, with the menu on it.
            shown = 1;
            if (isSearching) animator = PlainButtons.animate(1, 0, now -> {
                shown = now;
                update();
            });
        }
        update();
    }

    private static void update() {
        float value = wanted * shown * WIDTH;
        if (space == null) space = ComposeState.create(value);
        else if ((float) ComposeState.get(space) != value) ComposeState.set(space, value);
    }

    /** The space after the field, in dp. */
    public static float end() {
        return space == null ? 0 : (float) ComposeState.get(space);
    }

    /** Only wide screens have no title there, and keep the menu in its row. */
    public static boolean inTitle(boolean hasMenu, String title) {
        return hasMenu && title.isEmpty();
    }

    /** Where the row with the menu is, in dp: right below the status bar. */
    public static float top(Object view) {
        WindowInsets insets = view instanceof View ? ((View) view).getRootWindowInsets() : null;
        return insets == null ? 0 : insets.getInsets(WindowInsets.Type.statusBars()).top / M3E.density();
    }
}
