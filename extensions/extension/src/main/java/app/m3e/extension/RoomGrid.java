package app.m3e.extension;

import android.graphics.Rect;
import android.view.View;

/** The space around the covers on pages with a grid of them, such as the genres: in dp, and equal for all covers. */
@SuppressWarnings("unused")
public final class RoomGrid {
    /** To the sides of the screen, where the covers of other pages begin as well, and between two covers. */
    private static final float SIDE = 22, GAP = 12;

    private RoomGrid() {
    }

    /** Every column is as wide as the others, so the covers are moved within theirs. Anything wider than a column stays. */
    public static void place(Rect space, View item, int columns, int column, int span) {
        if (columns < 2 || span != 1 || column < 0) return;
        float taken = (2 * SIDE + (columns - 1) * GAP) / columns, dp = M3E.density();
        int start = Math.round((SIDE + column * (GAP - taken)) * dp), end = Math.round(taken * dp) - start;
        boolean mirrored = item.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        space.left = mirrored ? end : start;
        space.right = mirrored ? start : end;
    }
}
