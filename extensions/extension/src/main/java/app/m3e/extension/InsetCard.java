package app.m3e.extension;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

/** Sits invisibly in a card as wide as the page and makes it narrower, to begin where the headings do. */
public class InsetCard extends View implements ViewTreeObserver.OnPreDrawListener {
    private int margin = -1;

    public InsetCard(Context context, AttributeSet attrs) {
        super(context, attrs);
        setVisibility(GONE);
    }

    /** The app gives the card new margins whenever it shows it. */
    private boolean apply() {
        View card = (View) getParent();
        if (card == null || !(card.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return false;
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) card.getLayoutParams();
        if (params.getMarginStart() == margin) return false;
        int inset = Math.round(ShiftedItem.INSET * getResources().getDisplayMetrics().density);
        margin = params.getMarginStart() + inset;
        params.setMarginStart(margin);
        params.setMarginEnd(params.getMarginEnd() + inset);
        card.setLayoutParams(params);
        return true;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        apply();
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        super.onDetachedFromWindow();
    }

    /** Skips a frame that would show the old size. */
    @Override
    public boolean onPreDraw() {
        return !apply();
    }
}
