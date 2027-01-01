package app.m3e.extension;

import android.animation.ArgbEvaluator;

import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The tabs above search results, as a group of buttons: the chosen one is filled and round, the others have small corners.
 * Sizes are in dp, and colors are ARGB in the upper half of a long.
 */
@SuppressWarnings("unused")
public final class SearchTabs {
    /** The margin of the page, and half of the gap between two buttons. */
    private static final float SIDE = 20, HALF_GAP = 1;

    private static final PressSource CHOSEN = PressSource.still(0), OTHER = PressSource.still(1);
    private static final ArgbEvaluator BLEND = new ArgbEvaluator();
    /** Where a tab is if there are only two, by what happens on a click. */
    private static final Map<Object, Boolean> FIRST = new WeakHashMap<>();
    private static final Map<Class<?>, Object> NOTHING = new WeakHashMap<>();

    private SearchTabs() {
    }

    public static void place(Object click, Object tab) {
        FIRST.put(click, ((Enum<?>) tab).ordinal() == 0);
    }

    public static float start(Object click) {
        return Boolean.TRUE.equals(FIRST.get(click)) ? SIDE : HALF_GAP;
    }

    public static float end(Object click) {
        return Boolean.FALSE.equals(FIRST.get(click)) ? SIDE : HALF_GAP;
    }

    /** Whether it is one of the two tabs that stay below the search field. */
    static boolean isPinned(Object click) {
        return FIRST.containsKey(click);
    }

    /** What the shape goes by. It is animated when this changes. */
    public static Object source(boolean chosen) {
        return chosen ? CHOSEN : OTHER;
    }

    /** Follows the shape that was made last, so that both change together. */
    public static long container() {
        int color = (int) BLEND.evaluate(MorphCorner.last().progress(), M3E.color("m3e_primary"), M3E.color("m3e_row"));
        return (long) color << 32;
    }

    public static long chosenText() {
        return M3E.composeColor("m3e_on_primary");
    }

    public static long otherText() {
        return M3E.composeColor("m3e_on_surface_variant");
    }

    public static long button() {
        return M3E.composeColor("m3e_secondary_container");
    }

    public static long buttonText() {
        return M3E.composeColor("m3e_on_secondary_container");
    }

    /** Stands in for the line below the tabs, and the one under the chosen tab: a function that draws nothing. */
    public static Object nothing(Class<?> function) {
        Object known = NOTHING.get(function);
        if (known == null) {
            known = Proxy.newProxyInstance(function.getClassLoader(), new Class<?>[] {function}, (proxy, method, arguments) -> {
                switch (method.getName()) {
                    case "equals":
                        return proxy == arguments[0];
                    case "hashCode":
                        return System.identityHashCode(proxy);
                    case "toString":
                        return "nothing";
                    default:
                        return null;
                }
            });
            NOTHING.put(function, known);
        }
        return known;
    }
}
