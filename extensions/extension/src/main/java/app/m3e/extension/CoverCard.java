package app.m3e.extension;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

/**
 * Sits invisibly in an item with a cover and gives it a rounded touch area. On Home, the covers
 * also begin where the headings do. Only in the library and on Home: the app uses the same items on other pages.
 */
public class CoverCard extends View {
    private static final int CORNER = 16;

    public CoverCard(Context context, AttributeSet attrs) {
        super(context, attrs);
        setVisibility(GONE);
    }

    private int id(String name, String type) {
        return getResources().getIdentifier(name, type, getContext().getPackageName());
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        int list = cardList();
        if (list == NO_ID) return;
        float dp = getResources().getDisplayMetrics().density;
        ViewGroup item = (ViewGroup) getParent();
        int ripple = getContext().getColor(id("m3e_tab_active", "color")) & 0x00FFFFFF | 0x24000000;
        item.setForeground(new RippleDrawable(ColorStateList.valueOf(ripple), null, shape(dp)));
        if (list != id("listen_now_recycler", "id")) {
            // In line with the search field and the letters.
            int side = Math.round(4 * dp);
            item.setPadding(side, 0, side, 0);
        }
        // Items next to each other can have texts of different heights, which would move the covers.
        for (int i = 0; i < item.getChildCount(); i++) {
            View child = item.getChildAt(i);
            if (child == this || !(child.getLayoutParams() instanceof FrameLayout.LayoutParams)) continue;
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) child.getLayoutParams();
            params.gravity = Gravity.TOP | Gravity.START;
            child.setLayoutParams(params);
        }
    }

    boolean isOnHome() {
        return cardList() == id("listen_now_recycler", "id");
    }

    /** The list this is in, if it is one of those. */
    private int cardList() {
        int library = id("library_details_list", "id"), home = id("listen_now_recycler", "id");
        for (ViewParent parent = getParent(); parent instanceof View; parent = parent.getParent()) {
            int list = ((View) parent).getId();
            if (list != NO_ID && (list == library || list == home)) return list;
        }
        return NO_ID;
    }

    private static GradientDrawable shape(float dp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(Color.WHITE);
        shape.setCornerRadius(CORNER * dp);
        return shape;
    }
}
