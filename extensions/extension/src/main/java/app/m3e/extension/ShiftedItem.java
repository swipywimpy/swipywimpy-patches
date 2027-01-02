package app.m3e.extension;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import java.util.HashMap;
import java.util.Map;

/** Sits invisibly in an item of a row on Home and marks it, so that the row begins where its heading does. */
public class ShiftedItem extends View {
    /** The same as that of the titles, in dp. */
    static final float INSET = 2;
    /** The space at both ends of a row, in dp. */
    private static final float END = 22;
    private static final Map<String, Integer> IDS = new HashMap<>();

    public ShiftedItem(Context context, AttributeSet attrs) {
        super(context, attrs);
        setVisibility(GONE);
    }

    /**
     * Called when a list has measured the space around an item. Moves the item within that space, so that the list still
     * knows where it is. With a translation instead, the list would slide it back whenever it animates a change.
     */
    @SuppressWarnings("unused")
    public static void addSpace(View item, Rect space, int position, int count) {
        int shift = shift(item);
        space.left += shift;
        space.right -= shift;
        if (position == count - 1 && isInRow(item)) endRow(item, (View) item.getParent(), space);
    }

    /** The last item of a row ends as far from the edge as the first one begins. */
    private static void endRow(View item, View row, Rect space) {
        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) item.getLayoutParams();
        int edge = Math.round((isSong(item) ? END - 6 : END) * item.getResources().getDisplayMetrics().density);
        if (item.getLayoutDirection() == LAYOUT_DIRECTION_RTL) space.left = edge - row.getPaddingLeft() - margins.leftMargin;
        else space.right = edge - row.getPaddingRight() - margins.rightMargin;
    }

    static boolean isInRow(View item) {
        return item.getParent() instanceof View && item.getParent().getClass().getSimpleName().equals("AbsolutePeekCarousel");
    }

    /** Where the list believes the item is, which decides where a row stops after a swipe. */
    @SuppressWarnings("unused")
    public static int left(View item) {
        return item.getLeft() - shift(item);
    }

    @SuppressWarnings("unused")
    public static int right(View item) {
        return item.getRight() - shift(item);
    }

    private static int shift(View item) {
        float inset = isShifted(item) ? INSET : onOldPage(item);
        if (inset == 0) return 0;
        int shift = Math.round(inset * item.getResources().getDisplayMetrics().density);
        return item.getLayoutDirection() == LAYOUT_DIRECTION_RTL ? -shift : shift;
    }

    /**
     * The rows of pages that are not made with Compose: the ones behind Search, such as Charts, and playlists. They have no marks, because their items
     * are also used elsewhere. Columns of songs begin 8dp further out than covers.
     */
    private static float onOldPage(View item) {
        if (!isInRow(item)) return 0;
        View row = (View) item.getParent();
        for (ViewParent parent = row.getParent(); parent instanceof View; parent = parent.getParent()) {
            int id = ((View) parent).getId();
            if (id == NO_ID) continue;
            if (id == id(item, "grouping_recycler") || id == id(item, "list_view") || id == id(item, "playlist_fragment_container")) {
                return item.getClass().getSimpleName().equals("SwipingListView") ? 8 : isSong(item) ? 12 : INSET;
            }
        }
        return 0;
    }

    /** The songs that can be added to a playlist. A row of these has 4dp beside its card, and 16dp for a star. */
    private static boolean isSong(View item) {
        return item.getId() == id(item, "collection_list_item");
    }

    private static int id(View view, String name) {
        // Looking a name up is slow.
        Integer known = IDS.get(name);
        if (known == null) IDS.put(name, known = view.getResources().getIdentifier(name, "id", view.getContext().getPackageName()));
        return known;
    }

    /** The marks are always the first view, at most two levels down. */
    private static boolean isShifted(View item) {
        // The page is a list as well, and its items are the rows.
        if (CarouselCard.isList(item)) return false;
        View view = item;
        for (int level = 0; level < 3; level++) {
            if (view instanceof ShiftedItem || view instanceof CarouselCard) return true;
            if (view instanceof CoverCard) return ((CoverCard) view).isOnHome();
            if (!(view instanceof ViewGroup) || ((ViewGroup) view).getChildCount() == 0) return false;
            view = ((ViewGroup) view).getChildAt(0);
        }
        return false;
    }
}
