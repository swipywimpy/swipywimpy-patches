package app.m3e.extension;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.WeakHashMap;

/**
 * Sizes, colors and touches of the buttons on top of videos. The three in the middle are a connected group, like the ones
 * of the full player.
 */
@SuppressWarnings("unused")
public final class VideoButtons {
    /** The play button is touched in one place and drawn in another, which have only its style in common. */
    private static final WeakHashMap<Object, Object> SOURCES = new WeakHashMap<>();

    /** The heights of the small buttons, and of the ones beside the play button and that one itself. Those two only differ to tell them apart. */
    private static final float SMALL = 40, SKIP = 79.99f, PLAY = 80;
    private static final float SKIP_WIDTH = 64, PLAY_WIDTH = 120, SKIP_ICON = 32, PLAY_ICON = 40, GAP = 4;

    /** A button beside the play button, by its style. Both have the same one, so they are told apart by the object. */
    private static final class Side {
        final WeakReference<Object> style;
        final boolean forward;

        Side(Object style, boolean forward) {
            this.style = new WeakReference<>(style);
            this.forward = forward;
        }
    }

    private static final List<Side> SIDES = new ArrayList<>();
    private static boolean nextForward;

    private VideoButtons() {
    }

    private static boolean isPlay(float size) {
        return size > 76;
    }

    private static boolean isSmall(float size) {
        return size <= 48;
    }

    /** The sizes that the app gives a button, in dp, become those of Material. */
    public static float size(float size) {
        return isSmall(size) ? SMALL : isPlay(size) ? PLAY : SKIP;
    }

    /** The icons of small buttons have different amounts of empty space around them, so they keep their share of the button. */
    public static float icon(float icon, float size) {
        return isSmall(size) ? icon * SMALL / size : isPlay(size) ? PLAY_ICON : SKIP_ICON;
    }

    public static float width(float height) {
        return height == PLAY ? PLAY_WIDTH : height == SKIP ? SKIP_WIDTH : height;
    }

    public static long iconColor(long color, float size) {
        return isPlay(size) ? compose(M3E.palette.onPrimary) : color;
    }

    public static long background(long color, float height) {
        return compose(height == PLAY ? M3E.palette.primary : M3E.palette.miniDark & 0xFFFFFF | 0xCC000000);
    }

    /** The corner of what stays behind the play button while it fades to its other icon. */
    public static Object round() {
        return MorphCorner.round();
    }

    private static long compose(int color) {
        return (long) color << 32;
    }

    /** These two are called for a button beside the play button. */
    public static void side(boolean forward) {
        nextForward = forward;
    }

    public static void sideStyle(Object style) {
        for (Iterator<Side> all = SIDES.iterator(); all.hasNext(); ) {
            Object known = all.next().style.get();
            if (known == null || known == style) all.remove();
        }
        SIDES.add(new Side(style, nextForward));
    }

    private static Side find(Object style) {
        for (Side side : SIDES) {
            if (side.style.get() == style) return side;
        }
        return null;
    }

    /** Tells which corners of the next shape are beside another button. */
    public static void join(Object style) {
        Side side = find(style);
        PlainButtons.join(side != null && side.forward, side != null && !side.forward);
    }

    /** The space before and after a button. */
    public static float before(Object style) {
        Side side = find(style);
        return side != null && side.forward ? GAP : 0;
    }

    public static float after(Object style) {
        Side side = find(style);
        return side != null && !side.forward ? GAP : 0;
    }

    public static void link(Object style, Object source) {
        SOURCES.put(style, source);
    }

    public static Object source(Object style, Object own) {
        Object source = SOURCES.get(style);
        return source == null ? own : source;
    }
}
