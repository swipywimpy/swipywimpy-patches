package app.m3e.extension;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

/**
 * Sits invisibly in a song row and gives that row its backdrop. Rows that touch form a group with large outer and small
 * inner corners, and the row of the current song gets an accent color. The horizontal padding of this view is the space
 * between the backdrop and the edges of the row.
 */
public class RowBackground extends View implements ViewTreeObserver.OnPreDrawListener {
    static final int OUTER_CORNER = 20;
    static final int INNER_CORNER = 5;
    /** Half of the space between two rows. */
    static final int HALF_GAP = 1;
    /** The space beside the cards of the queue, which is also the padding in their layouts. */
    static final int QUEUE_SIDE = 20;
    /** Backdrops by the list item that contains them. */
    private static final Map<View, RowBackground> ROWS = new WeakHashMap<>();

    /** Ids of views and colors by name. */
    private static final Map<String, Integer> IDS = new HashMap<>();
    private final float dp = getResources().getDisplayMetrics().density;
    private final Shape backdrop = new Shape();
    private final Shape mask = new Shape();
    private int rowColor;
    private final int playingColor = color("m3e_row_playing");
    private ViewGroup row;
    private View item;
    private View bars;
    /** Only in sheets with choices: the mark of the one that is chosen. */
    private View mark;
    private boolean joinsAbove;
    private boolean joinsBelow;
    private int color;
    /** Only in playlists and the queue of the player, whose pages can have any color. */
    private TextView title;
    private boolean inQueue;
    private boolean dragged;
    private final boolean inSheet;
    /** The app puts the space above such a row inside of it. */
    private boolean isSwitch;
    private boolean moved;
    /** How far the row has let go of its neighbours because it is pulled to a side, from 0 to 1. */
    private float pulled;
    private static final int PULL = 48;

    public RowBackground(Context context, AttributeSet attrs) {
        super(context, attrs);
        setVisibility(GONE);
        // Rows on top of a sheet have a color of their own, which their layout gives here.
        ColorStateList own = getBackgroundTintList();
        rowColor = own == null ? color("m3e_row") : own.getDefaultColor();
        inSheet = own != null;
    }

    /** The page with a whole chart has the rows of its carousel, but less space beside them, so these were not in the middle. */
    private void move() {
        if (moved || item.getParent().getClass().getSimpleName().equals("SwipingListView") || row.findViewById(id("swiping_chart_item_a2_subtitle", "id")) == null) return;
        moved = true;
        int more = Math.round(6 * dp);
        row.setPaddingRelative(row.getPaddingStart() + more, row.getPaddingTop(), row.getPaddingEnd(), row.getPaddingBottom());
        setPaddingRelative(getPaddingStart() + more, getPaddingTop(), getPaddingEnd(), getPaddingBottom());
    }

    /**
     * The page that adds songs to a playlist suggests some of them in columns. The app takes away the space beside such a row, so its
     * cover would begin before the card. That page is in a window, where cards have another color.
     */
    private boolean isSuggested() {
        if (item != row || row.getId() != id("collection_list_item", "id") || !ShiftedItem.isInRow(item)) return false;
        int side = Math.round(4 * dp);
        setPaddingRelative(side, getPaddingTop(), side, getPaddingBottom());
        row.setPaddingRelative(0, row.getPaddingTop(), side, row.getPaddingBottom());
        rowColor = color("m3e_sheet_row");
        return true;
    }

    private int color(String name) {
        int color = id(name, "color");
        return color == 0 ? 0 : getContext().getColor(color);
    }

    private int id(String name, String type) {
        // Looking a name up is slow, and a list makes many rows at once.
        Integer known = IDS.get(name);
        if (known == null) IDS.put(name, known = getResources().getIdentifier(name, type, getContext().getPackageName()));
        return known;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        item = findItem();
        if (item != null) ROWS.put(item, this);
        row = (ViewGroup) getParent();
        bars = findBars(row);
        if (item == row) move();
        if (inSheet) {
            isSwitch = row.getId() == id("small_switch", "id");
            mark = row.findViewById(id("checkmark", "id"));
            if (mark == null) mark = row.findViewById(id("list_checkmark", "id"));
        }
        inQueue = row.getId() == id("upnext_item_container", "id") || row.getId() == id("history_item_container", "id");
        if (inQueue || !inSheet && row.getId() == id("collection_list_item", "id") && !isSuggested()) title = row.findViewById(id("title", "id"));
        else if (row.getId() == id("new_playlist_add_music_container", "id")) title = row.findViewById(id("list_title", "id"));
        int ripple = (inQueue && title != null ? title.getCurrentTextColor() : color("m3e_tab_active")) & 0x00FFFFFF | 0x24000000;
        // Rows are attached before they are measured. Later, a new background would have the queue laid out once more, and
        // it would then show the heading of the wrong songs.
        if (inQueue) row.setBackground(backdrop);
        row.setForeground(new RippleDrawable(ColorStateList.valueOf(ripple), null, mask));
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        // Lists use their rows again.
        if (inQueue && item != null) item.setClipBounds(null);
        if (item != null) ROWS.remove(item, this);
        super.onDetachedFromWindow();
    }

    /** Some lists have a space above their first row, which the app puts inside of that row. */
    static int spaceAbove(View item) {
        RowBackground own = ROWS.get(item);
        return own == null || own.row == null || own.inSheet && !own.isSwitch ? 0 : own.row.getPaddingTop();
    }

    /** Whether this item of a list has a backdrop. */
    static boolean isRow(View item) {
        return ROWS.containsKey(item);
    }

    /** Returns the direct child of the list that this row is in, or null outside of lists. Some lists have columns of rows. */
    private View findItem() {
        View view = this;
        for (ViewParent parent = getParent(); parent instanceof View; parent = parent.getParent()) {
            if (parent.getClass().getSimpleName().equals("SwipingListView")) return view;
            for (Class<?> type = parent.getClass(); type != null; type = type.getSuperclass()) {
                if (type.getName().equals("androidx.recyclerview.widget.RecyclerView")) return view;
            }
            view = (View) parent;
        }
        return null;
    }

    /** The app shows these moving bars on the current song only. */
    private static View findBars(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getClass().getSimpleName().equals("DancingProgressBar")) return child;
            View found = child instanceof ViewGroup ? findBars((ViewGroup) child) : null;
            if (found != null) return found;
        }
        return null;
    }

    @Override
    public boolean onPreDraw() {
        // Playlists and albums set a background of their own after the row is created.
        if (row.getBackground() != backdrop) row.setBackground(backdrop);
        if (item == null || !(item.getParent() instanceof ViewGroup)) return true;
        ViewGroup list = (ViewGroup) item.getParent();
        // Rows past the edge of the screen do not exist, so a list that scrolls further continues there.
        boolean above = item.getTop() <= list.getPaddingTop() && list.canScrollVertically(-1)
                && !(inQueue && QueueHeading.isFirst(item));
        boolean below = item.getBottom() >= list.getHeight() - list.getPaddingBottom() && list.canScrollVertically(1);
        for (int i = 0; i < list.getChildCount() && !(above && below); i++) {
            View other = list.getChildAt(i);
            if (other == item || other.getLeft() != item.getLeft() || !ROWS.containsKey(other)) continue;
            if (Math.abs(other.getBottom() - item.getTop()) <= 2 * dp) above = true;
            if (Math.abs(other.getTop() - item.getBottom()) <= 2 * dp) below = true;
        }
        if (inQueue) {
            dragged = isDragged(item);
            // A song on the move is a card of its own.
            if (dragged) above = below = false;
            makeRoom(list);
        }
        boolean playing = bars != null && bars.isShown(), picked = mark != null && mark.getVisibility() == VISIBLE;
        boolean lifted = inSheet && isDragged(item);
        if (picked || lifted) above = below = false;
        int now = picked ? color("m3e_secondary_container") : lifted ? color("m3e_surface_highest") : inQueue && title != null ? title.getCurrentTextColor() & 0x00FFFFFF | (dragged ? 0x40 : 0x1E) << 24
                : title != null ? RowColors.veil(title.getCurrentTextColor(), playing)
                : playing ? playingColor : rowColor;
        float pull = Math.min(Math.abs(item.getTranslationX()) / (PULL * dp), 1);
        // The list moves the row after this, so there has to be one more look at it.
        if (pull != pulled) row.postInvalidateOnAnimation();
        if (above != joinsAbove || below != joinsBelow || now != color || pull != pulled) {
            joinsAbove = above;
            joinsBelow = below;
            color = now;
            pulled = pull;
            backdrop.invalidateSelf();
            mask.invalidateSelf();
        }
        return true;
    }

    /** The list raises the row that is being dragged above the others, until it has settled. */
    private static boolean isDragged(View item) {
        return item.getElevation() > 0;
    }

    /** The cards of the queue let the page through, so a row ends where the one that is dragged over it begins. */
    private void makeRoom(ViewGroup list) {
        Rect visible = null;
        for (int i = 0; i < list.getChildCount() && !dragged; i++) {
            View other = list.getChildAt(i);
            if (other == item || !isDragged(other)) continue;
            int top = Math.round(other.getY() - item.getY()), bottom = top + other.getHeight();
            if (bottom <= 0 || top >= item.getHeight()) continue;
            visible = top > item.getHeight() - bottom ? new Rect(0, 0, item.getWidth(), Math.max(top, 0))
                    : new Rect(0, Math.min(bottom, item.getHeight()), item.getWidth(), item.getHeight());
        }
        if (!Objects.equals(visible, item.getClipBounds())) item.setClipBounds(visible);
    }

    /** Used for the backdrop, and to limit the touch feedback of the row to the same shape. */
    private final class Shape extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final float[] radii = new float[8];

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            float inner = INNER_CORNER + (OUTER_CORNER - INNER_CORNER) * pulled;
            float top = (joinsAbove ? inner : OUTER_CORNER) * dp;
            float bottom = (joinsBelow ? inner : OUTER_CORNER) * dp;
            for (int i = 0; i < 8; i++) radii[i] = i < 4 ? top : bottom;
            path.rewind();
            // The app pushes the first row of some lists down with padding.
            path.addRoundRect(bounds.left + getPaddingLeft(), bounds.top + (inSheet && !isSwitch ? 0 : row.getPaddingTop()) + HALF_GAP * dp,
                    bounds.right - getPaddingRight(), bounds.bottom - HALF_GAP * dp, radii, Path.Direction.CW);
            paint.setColor(color);
            canvas.drawPath(path, paint);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
