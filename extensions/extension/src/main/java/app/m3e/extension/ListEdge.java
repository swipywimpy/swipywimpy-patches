package app.m3e.extension;

import android.view.View;
import android.view.ViewGroup;

import java.util.Map;
import java.util.WeakHashMap;

/** The top of lists: how they fade out there, and the circle that is pulled down to refresh them. */
public final class ListEdge {
    /** In dp. */
    private static final float LENGTH = 32;
    /** How long the whole fade takes at least, in milliseconds. */
    private static final float DURATION = 150;
    /** How strong the fade of each list was when it was drawn last, and when that was. */
    private static final Map<View, float[]> SHOWN = new WeakHashMap<>();

    private ListEdge() {
    }

    /** Android has the whole fade there as soon as a list is scrolled by one pixel. This one comes in along with the scrolling. */
    public static float fade(View list, int scrolled) {
        float wanted = strength(list, scrolled);
        long now = list.getDrawingTime();
        float[] shown = SHOWN.get(list);
        if (shown == null) {
            SHOWN.put(list, new float[] {wanted, now % (1 << 20)});
            return wanted;
        }
        // How far a list is scrolled is only estimated from the size of its rows, and that can jump.
        float step = Math.max(8, Math.min(32, now % (1 << 20) - shown[1])) / DURATION;
        shown[1] = now % (1 << 20);
        shown[0] += Math.max(-step, Math.min(step, wanted - shown[0]));
        if (shown[0] != wanted) list.postInvalidateOnAnimation();
        return shown[0];
    }

    private static float strength(View list, int scrolled) {
        int length = list.getVerticalFadingEdgeLength();
        if (length <= 0 || scrolled <= 0) return 0;
        float way = Math.min(1, scrolled / (1.5f * length));
        return way * way * (3 - 2 * way);
    }

    /** A list begins below something that stays, like a title or a search field. The others go on behind the buttons, which are blurred. */
    static void setFading(View list, boolean fading) {
        // The fade would begin below an empty space that the list scrolls through.
        if (list.getPaddingTop() > 0) fading = false;
        if (list.isVerticalFadingEdgeEnabled() == fading) return;
        if (fading) list.setFadingEdgeLength(Math.round(LENGTH * list.getResources().getDisplayMetrics().density));
        list.setVerticalFadingEdgeEnabled(fading);
        list.invalidate();
    }

    public static int circle() {
        return M3E.color("m3e_surface_highest");
    }

    public static int[] arrow() {
        return new int[] {M3E.color("m3e_primary")};
    }

    /** The circle waits right above the list, where its shadow could still be seen. */
    public static void flatten(ViewGroup layout) {
        layout.getChildAt(0).setElevation(0);
    }

    /** A finger is never quite still, so the circle grows along with the pull instead of looking out with its full size right away. */
    public static void grow(View circle, float pulled) {
        float size = Math.min(1, Math.abs(pulled) / (40 * circle.getResources().getDisplayMetrics().density));
        circle.setScaleX(size);
        circle.setScaleY(size);
    }
}
