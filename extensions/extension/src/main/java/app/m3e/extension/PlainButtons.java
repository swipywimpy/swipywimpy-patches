package app.m3e.extension;

import android.animation.ValueAnimator;
import android.graphics.Color;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** The round buttons at the top of pages, and how much the page is blurred under them. */
@SuppressWarnings("unused")
public final class PlainButtons {
    /** The view of the screen that is being composed. */
    private static WeakReference<Object> screen = new WeakReference<>(null);
    /** How much of the blur can be seen, from 0 to 1: the part that depends on whether the page is scrolled, and the one of the header on Home. The smaller one counts. */
    private static float scrolled, header = 1;
    private static boolean top = true, inHeader;
    private static ValueAnimator scrollAnimator, headerAnimator;
    /** For the button that is being composed, which only happens on the main thread. */
    private static boolean confirm, hasActivity, blurred, joinedStart, joinedEnd, libraryHasTwo;
    /** How much of the page the color of a button covers when it is blurred. */
    private static final float GLASS = 0.7f;
    private static final float SEARCH = 0.35f;
    private static Object shape, source;

    /** What Compose uses for a color that is not given. */
    private static final long UNSPECIFIED = 0x10;

    private PlainButtons() {
    }

    /**
     * A button on a sheet has no glass: what the app blurs there is the page below the sheet. Compose tells its functions with a number
     * what has changed, keeps that for when it makes them again, and does not use this bit of it.
     */
    private static final int SOLID = 1 << 30;
    private static boolean solid, solidInside;

    /** The number for a button on a sheet. */
    public static int solid(int flags) {
        return flags | SOLID;
    }

    /** The function for a button with a picture calls the one for any round button, which needs to know this as well. */
    public static void outside(int flags) {
        solidInside = (flags & SOLID) != 0;
    }

    public static int inside(int flags) {
        return solidInside ? flags | SOLID : flags;
    }

    public static void look(int flags) {
        solid = (flags & SOLID) != 0;
    }

    public static void begin(Object view) {
        blurred = false;
        if (screen.get() != view) screen = new WeakReference<>(view);
    }

    /** The colors of pages that take theirs from a cover, by the object with which the app tells the buttons about them: the color, and 1 if it is dark. */
    private static final Map<Object, int[]> PAGES = new WeakHashMap<>();
    /** How much lighter or darker than the page a button is. */
    private static final float TONE = 0.16f;
    /** The page of the button that is being composed, if it has a color of its own. */
    private static int[] page;

    public static void page(Object scheme, int color, boolean dark) {
        // Without a cover, this is the color of all other pages.
        int plain = M3E.color("background_color"), difference = 0;
        for (int shift = 0; shift <= 16; shift += 8) difference = Math.max(difference, Math.abs((color >> shift & 0xFF) - (plain >> shift & 0xFF)));
        if (color >>> 24 == 0xFF && difference > 12 && !isGray(color)) PAGES.put(scheme, new int[]{color, dark ? 1 : 0});
    }

    private static boolean isGray(int color) {
        int red = Color.red(color), green = Color.green(color), blue = Color.blue(color);
        return Math.max(red, Math.max(green, blue)) - Math.min(red, Math.min(green, blue)) < 8;
    }

    /** Called when a button has read how it should look on its page. */
    public static void scheme(Object scheme) {
        page = PAGES.get(scheme);
    }

    /** The color of the buttons on the page that is open, or the given one if it has none. */
    static int pageColor(int other) {
        return page == null ? other : mix(page[0], page[1] == 1 ? Color.WHITE : Color.BLACK, TONE);
    }

    private static int mix(int color, int other, float part) {
        int result = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) {
            result = result << 8 | Math.round((color >> shift & 0xFF) * (1 - part) + (other >> shift & 0xFF) * part);
        }
        return result;
    }

    static boolean isPageDark() {
        return page == null || page[1] == 1;
    }

    /** Called before begin. Only the button that confirms something has an icon without a color. */
    public static void content(long color) {
        confirm = color == UNSPECIFIED;
    }

    /** The same for a color or object that belongs to the circle. */
    public static long color(long color) {
        if (confirm) return M3E.composeColor("m3e_primary");
        if (page != null) color = (long) pageColor(0) << 32;
        return blurred ? withAlpha(color, GLASS) : color;
    }

    /** The color of the search field. The app already gives its blur more than half of the same color. */
    public static long search(long color) {
        return withAlpha(color, SEARCH);
    }

    /** Material buttons of this kind have no outline and no shadow. */
    public static long border(long color) {
        return 0;
    }

    public static float shadow(float size) {
        return 0;
    }

    /** What blurs the page behind a button: either a view, which needs these two, or a part of Compose. */
    public static Object activity(Object activity) {
        hasActivity = activity != null;
        return activity;
    }

    public static Object target(Object target) {
        blurred = hasActivity && target != null && !solid;
        return target;
    }

    public static Object haze(Object haze) {
        blurred |= haze != null && !solid;
        return haze;
    }

    /** Where a button is among those beside it: a bit for each side that another one is on, or the edge of the screen. */
    private static final int AFTER = 1, BEFORE = 2, FIRST = 4, LAST = 8;
    /** The space at a side with another button, which is half of the gap. Nothing else has this one. */
    private static final float JOINED = 1.5f;
    /** The space to the edge of the screen. The bar has 4dp of its own, so this makes 20dp, as in the Library. */
    private static final float EDGE = 16;

    /** The number is -1 for the menu, which is after all others. */
    public static int place(List<?> actions, Object menu, int number) {
        int count = (actions == null ? 0 : actions.size()) + (menu == null ? 0 : 1);
        if (number < 0) number = count - 1;
        return (number > 0 ? AFTER : 0) | (number < count - 1 ? BEFORE : LAST);
    }

    /** The first button of the Library is only there sometimes. The second one is always made after it. */
    public static int library(int number) {
        if (number == 0) {
            libraryHasTwo = true;
            return BEFORE;
        }
        boolean two = libraryHasTwo;
        libraryHasTwo = false;
        return two ? AFTER : 0;
    }

    public static float start(float space, int place) {
        return (place & AFTER) != 0 ? JOINED : (place & FIRST) != 0 ? EDGE : space;
    }

    public static float end(float space, int place) {
        return (place & BEFORE) != 0 ? JOINED : (place & LAST) != 0 ? EDGE : space;
    }

    /** The space around the button that is being composed. */
    public static void space(float start, float end) {
        joinedStart = start == JOINED;
        joinedEnd = end == JOINED;
    }

    static void join(boolean start, boolean end) {
        joinedStart = start;
        joinedEnd = end;
    }

    public static boolean isJoined() {
        return joinedStart || joinedEnd;
    }

    /** A corner of a joined button. The ones between two buttons are sharper. */
    public static Object corner(boolean start) {
        MorphCorner corner = MorphCorner.last();
        return (start ? joinedStart : joinedEnd) ? corner.inner() : corner;
    }

    /** The shape and touch source of the button that is being composed. */
    public static void morph(Object newShape, Object newSource) {
        shape = newShape;
        source = newSource;
    }

    public static Object shape(Object circle) {
        return shape == null ? circle : shape;
    }

    public static Object source(Object original) {
        return source == null ? original : source;
    }

    /** Compose keeps ordinary ARGB colors in the upper half of a long. */
    private static long withAlpha(long color, float alpha) {
        return (color & 0x3F) != 0 ? color : color & 0x00FFFFFFFFFFFFFFL | (long) Math.round((color >>> 56) * alpha) << 56;
    }

    static void setAtTop(boolean value) {
        if (value == top) return;
        top = value;
        if (scrollAnimator != null) scrollAnimator.cancel();
        scrollAnimator = animate(scrolled, value ? 0 : 1, now -> scrolled = now);
    }

    /** The screen of the last button that was composed, or is being composed. */
    public static Object screen() {
        return screen.get();
    }

    /** How strongly the page is blurred at its top. */
    static float blur() {
        // On Home, the header alone decides. It knows sooner and more exactly how far the page is scrolled.
        return inHeader ? header : Math.min(scrolled, header);
    }

    /** On Home, the blur appears while the button moves from the header to its corner. */
    static void setHeader(float value) {
        if (headerAnimator != null) headerAnimator.cancel();
        inHeader = true;
        header = value;
        PageBlur.update();
    }

    static void leaveHeader() {
        if (!inHeader) return;
        inHeader = false;
        headerAnimator = animate(header, 1, now -> header = now);
    }

    interface Change {
        void to(float value);
    }

    static ValueAnimator animate(float from, float to, Change change) {
        ValueAnimator animator = ValueAnimator.ofFloat(from, to);
        animator.setDuration(Spring.SLOW_EFFECTS.duration);
        animator.setInterpolator(Spring.SLOW_EFFECTS);
        animator.addUpdateListener(a -> {
            change.to((float) a.getAnimatedValue());
            PageBlur.update();
        });
        animator.start();
        return animator;
    }
}
