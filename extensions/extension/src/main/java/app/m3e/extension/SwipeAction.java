package app.m3e.extension;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;

import java.lang.ref.WeakReference;

/**
 * What appears beside a row that is pulled to a side: a card in the place that the row leaves, with an icon in its middle that grows
 * as soon as there is room. Lists made of views draw it with the methods for a canvas. For Jetpack Compose the patch makes this a
 * Kotlin function, which draws the card and what is in it. All sizes are in dp.
 */
@SuppressWarnings("unused")
public final class SwipeAction {
    /** The space between the card and the row, and the one beside the cards of a list. */
    private static final int GAP = 2, SIDE = RowBackground.QUEUE_SIDE;
    /** The icon starts to grow in a card of this width, and has its full size as soon as the card is wider by that size. */
    private static final int EMPTY = 20, ICON = 24;
    private static final String[] COLORS = {"primary_container", "secondary_container", "tertiary_container", "error_container"};

    private static final RectF card = new RectF();
    private static final Rect page = new Rect();
    private static final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), layer = new Paint();
    /** The color of what is on the card. */
    private static int content;
    /** What a list says about the row before it draws. */
    private static WeakReference<View> row = new WeakReference<>(null);
    private static float pull = Float.NaN;

    private final int color;

    private SwipeAction(int color) {
        this.color = color;
    }

    public static void item(View item) {
        row = new WeakReference<>(item);
    }

    /** How far the row is pulled. Some lists only give their area a size while there is a finger on the row, so it was gone at once after that. */
    public static void pull(float distance) {
        pull = distance;
    }

    /** The bounds are the part of the row that is free, from the edge of the list to the edge of the row. */
    public static void drawCard(Drawable free, Canvas canvas) {
        View item = row.get();
        Rect bounds = free.getBounds();
        if (item != null && !Float.isNaN(pull)) {
            int width = Math.round(pull);
            bounds = new Rect(width < 0 ? item.getRight() + width : item.getLeft(), item.getTop(), width < 0 ? item.getRight() : item.getLeft() + width, item.getBottom());
        }
        boolean atStart = item == null ? bounds.left == 0 : Float.isNaN(pull) ? bounds.left == item.getLeft() && item.getTranslationX() >= 0 : pull >= 0;
        row.clear();
        pull = Float.NaN;
        // The cards of a list end before the edges of their rows.
        float move = SIDE * M3E.density() * (atStart ? 1 : -1);
        place(atStart, bounds.left + move, bounds.top + RowBackground.spaceAbove(item), bounds.right + move, bounds.bottom);
        if (bounds.isEmpty()) card.setEmpty();
        draw(canvas, ((ColorDrawable) free).getColor());
    }

    /** Called right after [drawCard]. */
    public static void drawIcon(Drawable icon, Canvas canvas) {
        float size = growth();
        if (size == 0) return;
        float half = ICON * M3E.density() / 2, x = card.centerX(), y = card.centerY();
        icon.mutate().setTint(content);
        icon.setBounds(Math.round(x - half), Math.round(y - half), Math.round(x + half), Math.round(y + half));
        int saved = canvas.save();
        canvas.scale(size, size, x, y);
        icon.draw(canvas);
        canvas.restoreToCount(saved);
    }

    /** The same for a list that has a word instead of an icon. It appears as soon as all of it fits. */
    public static void drawText(Canvas canvas, String text, float x, float y, Paint own) {
        float dp = M3E.density(), width;
        own.setColorFilter(null);
        own.setTextSize(M3E.resources().getDisplayMetrics().scaledDensity * 14);
        width = own.measureText(text);
        float shown = Math.max(0, Math.min((card.width() - width - 8 * dp) / (16 * dp), 1));
        own.setColor(content);
        own.setAlpha(Math.round(Color.alpha(content) * shown));
        if (shown > 0) canvas.drawText(text, card.centerX() - width / 2, card.centerY() - (own.ascent() + own.descent()) / 2, own);
    }

    public static Object create(long color) {
        return new SwipeAction((int) (color >>> 32));
    }

    public Object invoke(Object scope) {
        try {
            Canvas canvas = ComposeDraw.canvas(scope);
            long size = ComposeDraw.size(scope);
            float dp = M3E.density(), width = Float.intBitsToFloat((int) (size >> 32)), height = Float.intBitsToFloat((int) size);
            if (!canvas.getClipBounds(page)) return null;
            // Some lists already end where their cards do, others at the edge of the screen. What can be seen from here may only be
            // the row itself, so the rest of the screen is beside it: at its end, or at both sides if there is room for that.
            float side = SIDE * dp, beside = Math.max(0, M3E.resources().getDisplayMetrics().widthPixels - page.width());
            float before = -page.left + (beside > 1.5f * side ? side : 0), after = page.right - width + beside;
            boolean atStart = -page.left < page.right - width;
            float move = Math.max(0, side - (atStart ? before : after)) * (atStart ? 1 : -1);
            place(atStart, move, 0, width + move, height);
            draw(canvas, color);
            float shown = growth();
            if (shown == 0) return null;
            layer.setColorFilter(new PorterDuffColorFilter(content, PorterDuff.Mode.SRC_IN));
            int saved = canvas.saveLayer(card, layer);
            canvas.translate(card.centerX() - width / 2, card.centerY() - height / 2);
            canvas.scale(shown, shown, width / 2, height / 2);
            ComposeDraw.content(scope);
            canvas.restoreToCount(saved);
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not draw the card beside a row", e);
        }
        return null;
    }

    private static void place(boolean atStart, float left, float top, float right, float bottom) {
        float gap = GAP * M3E.density(), half = RowBackground.HALF_GAP * M3E.density();
        card.set(left + (atStart ? 0 : gap), top + half, right - (atStart ? gap : 0), bottom - half);
        if (card.isEmpty()) card.setEmpty();
    }

    private static void draw(Canvas canvas, int color) {
        // The queue and the downloads have the color of the app for what removes something, because that of Apple is red.
        if (color == M3E.color("m3e_primary")) color = M3E.color("m3e_error_container");
        content = Color.luminance(color) > 0.4f ? 0xDE000000 : Color.WHITE;
        for (String name : COLORS) {
            if (M3E.color("m3e_" + name) != color) continue;
            content = M3E.color("m3e_on_" + name);
            break;
        }
        float corner = Math.min(RowBackground.OUTER_CORNER * M3E.density(), card.width() / 2);
        paint.setColor(color);
        canvas.drawRoundRect(card, corner, corner, paint);
    }

    /** From 0 to 1. */
    private static float growth() {
        float dp = M3E.density();
        return Math.max(0, Math.min((card.width() / dp - EMPTY) / ICON, 1));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SwipeAction && ((SwipeAction) other).color == color;
    }

    @Override
    public int hashCode() {
        return color;
    }
}
