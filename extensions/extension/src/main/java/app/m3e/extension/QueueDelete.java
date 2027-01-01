package app.m3e.extension;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;

/** What appears beside a song of the queue while it is swiped away: a card with a bin. All sizes are in dp. */
@SuppressWarnings("unused")
public final class QueueDelete {
    private static final int GAP = 2;
    private static final Path CARD = new Path();
    private static int iconColor;
    private static float inset;

    private QueueDelete() {
    }

    /** The bounds are the part of the row that is free, from the edge of the list to the edge of the row. */
    public static void drawCard(ColorDrawable card, Canvas canvas) {
        float dp = M3E.context.getResources().getDisplayMetrics().density;
        Rect free = card.getBounds();
        boolean atStart = free.left == 0;
        // The cards end before the edges of their rows.
        inset = RowBackground.QUEUE_SIDE * dp * (atStart ? 1 : -1);
        float left = free.left + inset + (atStart ? 0 : GAP * dp), right = free.right + inset - (atStart ? GAP * dp : 0);
        float corner = Math.min(RowBackground.OUTER_CORNER * dp, Math.max(right - left, 0) / 2);
        CARD.rewind();
        if (right > left) {
            CARD.addRoundRect(left, free.top + RowBackground.HALF_GAP * dp, right, free.bottom - RowBackground.HALF_GAP * dp,
                    corner, corner, Path.Direction.CW);
        }
        iconColor = Color.luminance(card.getColor()) > 0.4f ? 0xDE000000 : Color.WHITE;
        int saved = canvas.save();
        canvas.clipPath(CARD);
        canvas.drawColor(card.getColor());
        canvas.restoreToCount(saved);
    }

    /** Called right after [drawCard]. The bin shows as far as the card has room for it. */
    public static void drawIcon(Drawable icon, Canvas canvas) {
        int saved = canvas.save();
        canvas.clipPath(CARD);
        canvas.translate(inset, 0);
        icon.setTint(iconColor);
        icon.draw(canvas);
        canvas.restoreToCount(saved);
    }
}
