package app.m3e.extension;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Space;
import android.widget.TextView;

/**
 * Sits invisibly in the page of a playlist, and puts each row below the songs, such as the related artists, into a card together with its
 * heading. The app has them on a darker band instead. Both are items of the list of the page, so each one draws its part of the card.
 */
public class SectionCards extends View implements ViewTreeObserver.OnPreDrawListener, ViewGroup.OnHierarchyChangeListener {
    /** The card is as wide as the songs, and its content begins where their covers do: this much further in than on other pages. In dp. */
    private static final float SIDE = 20, INSET = 10, CORNER = 20;
    /** From the card to the heading, and below the row. */
    private static final float ABOVE = 16, BELOW = 12;
    /** How much closer the first card is to the songs than the band. */
    private static final float CLOSER = 38;

    private final float density = getResources().getDisplayMetrics().density;
    private final int headingId = id("header_section_linked"), titleId = id("header_title_textview"), refreshId = id("suggested_refresh"), addId = id("select_track_checkbox");
    private final Rect visible = new Rect();
    private ViewGroup list;
    /** The color of the texts in the songs that the app suggests for a playlist. They are one card of several items. */
    private int color;

    public SectionCards(Context context, AttributeSet attrs) {
        super(context, attrs);
        setVisibility(GONE);
    }

    private int id(String name) {
        return getResources().getIdentifier(name, "id", getContext().getPackageName());
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        list = ((View) getParent()).findViewById(id("recycler_view"));
        if (list == null) return;
        list.setOnHierarchyChangeListener(this);
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        if (list != null) list.setOnHierarchyChangeListener(null);
        list = null;
        super.onDetachedFromWindow();
    }

    private static boolean isRow(View view) {
        return view.getClass().getSimpleName().equals("AbsolutePeekCarousel");
    }

    /** This is before the row is measured, which decides how wide its items are. */
    @Override
    public void onChildViewAdded(View parent, View child) {
        // The app leaves this space above the first heading only.
        if (child instanceof Space) ((ViewGroup.MarginLayoutParams) child.getLayoutParams()).topMargin = -Math.round(CLOSER * density);
        if (!isRow(child)) return;
        ViewGroup.MarginLayoutParams place = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
        place.leftMargin = place.rightMargin = Math.round(INSET * density);
    }

    @Override
    public void onChildViewRemoved(View parent, View child) {
    }

    @Override
    public boolean onPreDraw() {
        // The heading can be scrolled away.
        boolean suggested = list.getChildCount() > 0 && isSuggestion(list.getChildAt(0));
        for (int i = 0; i < list.getChildCount(); i++) {
            View item = list.getChildAt(i);
            if (item.findViewById(refreshId) != null) {
                color = ((TextView) item.findViewById(titleId)).getCurrentTextColor();
                part(item, true, false).update(0, 0, color);
                suggested = true;
            } else if (suggested && isSuggestion(item)) {
                color = textColor(item);
                part(item, false, false).update(0, 0, color);
            } else if (suggested && item.getClass() == View.class) {
                part(item, false, true).update(0, 0, color);
                suggested = false;
            } else if (item.getId() == headingId) {
                TextView title = item.findViewById(titleId);
                if (title == null) continue;
                float shift = INSET * density;
                title.setTranslationX(item.getLayoutDirection() == LAYOUT_DIRECTION_RTL ? -shift : shift);
                part(item, true, false).update(SIDE * density, title.getTop() - ABOVE * density, title.getCurrentTextColor());
            } else if (isRow(item)) {
                int side = Math.round((SIDE - INSET) * density);
                visible.set(side, 0, item.getWidth() - side, item.getHeight());
                if (!visible.equals(item.getClipBounds())) item.setClipBounds(visible);
                part(item, false, true).update(side, BELOW * density, textColor(item));
            }
        }
        return true;
    }

    private boolean isSuggestion(View item) {
        return item.getId() == NO_ID && item.findViewById(addId) != null;
    }

    private Part part(View item, boolean first, boolean last) {
        Drawable background = item.getBackground();
        if (background instanceof Part) return (Part) background;
        Part part = new Part(first, last);
        item.setBackground(part);
        return part;
    }

    /** The names in a row have the color of the heading, which may have been scrolled away. */
    private static int textColor(View view) {
        if (view instanceof TextView) return view.getVisibility() == VISIBLE ? ((TextView) view).getCurrentTextColor() : 0;
        if (!(view instanceof ViewGroup) || view.getVisibility() != VISIBLE) return 0;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            int color = textColor(((ViewGroup) view).getChildAt(i));
            if (color != 0) return color;
        }
        return 0;
    }

    /** The upper or the lower part of a card. */
    private final class Part extends Drawable {
        private final boolean first;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final float[] corners = new float[8];
        private float side, space;
        private int color;

        Part(boolean first, boolean last) {
            this.first = first;
            for (int i = 0; i < 8; i++) corners[i] = (i < 4 ? first : last) ? CORNER * density : 0;
        }

        void update(float side, float space, int textColor) {
            if (textColor == 0) return;
            int color = RowColors.veil(textColor, false);
            if (side == this.side && space == this.space && color == this.color) return;
            this.side = side;
            this.space = space;
            this.color = color;
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            path.rewind();
            path.addRoundRect(bounds.left + side, bounds.top + (first ? space : 0), bounds.right - side, bounds.bottom - (first ? 0 : space),
                    corners, Path.Direction.CW);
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
