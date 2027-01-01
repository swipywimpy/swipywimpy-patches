package app.m3e.extension;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Sits invisibly in a row and shows the star of favorites behind the title instead of before the cover. The app still
 * decides when there is a star, and which color it has: its own view keeps its place, but is not visible anymore.
 */
public class TitleStar extends View implements ViewTreeObserver.OnPreDrawListener {
    private static final int SIZE = 12;
    private static final int GAP = 5;
    private static final ThreadLocal<Boolean> FAVORITE = new ThreadLocal<>();

    private final float dp = getResources().getDisplayMetrics().density;
    private final Star star = new Star();
    private final Rect place = new Rect();
    private ViewGroup row;
    private ImageView icon;
    private TextView title;
    /** The space that the title has kept free for the star. */
    private int room;

    public TitleStar(Context context, AttributeSet attrs) {
        super(context, attrs);
        setVisibility(GONE);
    }

    /** For titles that are made with Jetpack Compose. Called right before the function below. */
    @SuppressWarnings("unused")
    public static void setFavorite(boolean value) {
        FAVORITE.set(value);
    }

    @SuppressWarnings("unused")
    public static String spaced(String name) {
        return name != null && Boolean.TRUE.equals(FAVORITE.get()) ? name + ' ' : name;
    }

    private <T extends View> T find(Class<T> type, String... names) {
        for (String name : names) {
            int id = getResources().getIdentifier(name, "id", getContext().getPackageName());
            View view = id == 0 ? null : row.findViewById(id);
            if (type.isInstance(view)) return type.cast(view);
        }
        return null;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        row = (ViewGroup) getParent();
        icon = find(ImageView.class, "list_favorite_icon_status", "in_favorites_indicator");
        title = find(TextView.class, "title", "title_grid_e");
        if (icon == null || title == null) return;
        row.getOverlay().add(star);
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        if (row != null) row.getOverlay().remove(star);
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onPreDraw() {
        if (icon.getAlpha() != 0) icon.setAlpha(0f);
        boolean favorite = icon.getVisibility() == VISIBLE && title.getVisibility() == VISIBLE && title.length() > 0;
        int needed = favorite ? Math.round((SIZE + GAP) * dp) : 0;
        if (needed != room) {
            title.setPaddingRelative(title.getPaddingStart(), title.getPaddingTop(),
                    title.getPaddingEnd() + needed - room, title.getPaddingBottom());
            room = needed;
            // The title may have to be shortened first.
            return false;
        }
        Layout text = title.getLayout();
        if (!favorite || text == null || text.getLineCount() == 0) {
            star.setBounds(0, 0, 0, 0);
            return true;
        }
        int last = Math.min(text.getLineCount(), Math.max(1, title.getMaxLines())) - 1;
        int size = Math.round(SIZE * dp);
        int gap = Math.round(GAP * dp);
        int left = title.getTotalPaddingLeft(), right = title.getWidth() - title.getTotalPaddingRight();
        int x;
        if (title.getLayoutDirection() == LAYOUT_DIRECTION_RTL) {
            int end = Math.max(left, left + (int) Math.floor(text.getLineLeft(last)) - title.getScrollX());
            if (title.getCompoundDrawablesRelative()[2] != null) end = title.getPaddingLeft() + room;
            x = end - gap - size;
        } else {
            int end = Math.min(right, left + (int) Math.ceil(text.getLineRight(last)) - title.getScrollX());
            // The badge of explicit songs can be at the end of the view.
            if (title.getCompoundDrawablesRelative()[2] != null) end = title.getWidth() - title.getPaddingRight();
            x = end + gap;
        }
        // In the middle of the capital letters.
        float middle = title.getTotalPaddingTop() + text.getLineBaseline(last) - title.getTextSize() * 0.36f;
        int y = Math.round(middle - size / 2f);
        place.set(x, y, x + size, y + size);
        row.offsetDescendantRectToMyCoords(title, place);
        star.setBounds(place);
        return true;
    }

    /** Draws the picture of the app's own star. */
    private final class Star extends Drawable {
        private Star() {
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            Drawable picture = icon.getDrawable();
            Rect to = getBounds();
            if (picture == null || to.isEmpty()) return;
            Rect from = picture.getBounds();
            if (from.isEmpty()) return;
            int save = canvas.save();
            canvas.translate(to.left, to.top);
            canvas.scale((float) to.width() / from.width(), (float) to.height() / from.height());
            canvas.translate(-from.left, -from.top);
            picture.draw(canvas);
            canvas.restoreToCount(save);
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
