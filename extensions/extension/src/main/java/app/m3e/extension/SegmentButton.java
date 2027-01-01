package app.m3e.extension;

import android.content.Context;
import android.content.res.ColorStateList;
import android.util.AttributeSet;
import android.widget.ImageView;

/** A toggle button of the connected group below the player. While on, it has the colors of the play button. */
public class SegmentButton extends ImageView {
    /** The color that the app gives the icon, which is for a button that is off. */
    private ColorStateList iconTint;
    private Palette shown;
    private boolean ready;

    public SegmentButton(Context context, AttributeSet attrs) {
        super(context, attrs);
        iconTint = getImageTintList();
        ready = true;
        M3E.register(this);
        update();
    }

    @Override
    public void setImageTintList(ColorStateList tint) {
        iconTint = tint;
        update();
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        update();
    }

    void update() {
        // The super constructor gets here too.
        if (!ready) return;
        Palette next = isSelected() ? M3E.palette : null;
        super.setImageTintList(next == null ? iconTint : ColorStateList.valueOf(next.onPrimary));
        if (next == shown) return;
        shown = next;
        setBackgroundTintList(next == null ? null : ColorStateList.valueOf(next.primary));
    }
}
