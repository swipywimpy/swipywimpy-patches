package app.m3e.extension;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Sits invisibly in the app's shared button layouts. Play and Shuffle look the same there, so this makes Play the main
 * button of the two. It also gives round icon buttons the shape that reacts to a press. The app sets the backgrounds by
 * code, so they are checked before drawing.
 */
public class ButtonStyler extends View implements ViewTreeObserver.OnPreDrawListener {
    private final int onPrimary, onTonal;
    private final int playId, shuffleId, pairId;
    /** The button of a connected group that has got its color, and the color of the icon which that is for. */
    private ButtonShape shown;
    private int shownFor;

    public ButtonStyler(Context context, AttributeSet attrs) {
        super(context, attrs);
        setVisibility(GONE);
        String app = context.getPackageName();
        playId = getResources().getIdentifier("button_play", "id", app);
        shuffleId = getResources().getIdentifier("button_shuffle", "id", app);
        pairId = getResources().getIdentifier("button_group_play_shuffle", "id", app);
        onPrimary = context.getColor(getResources().getIdentifier("m3e_on_primary", "color", app));
        onTonal = context.getColor(getResources().getIdentifier("m3e_on_secondary_container", "color", app));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onPreDraw() {
        ViewGroup button = (ViewGroup) getParent();
        if (button == null) return true;
        Drawable background = button.getBackground();
        ColorStateList round = background instanceof GradientDrawable ? ((GradientDrawable) background).getColor() : null;
        if (round != null) {
            background = ButtonShape.of(round.getDefaultColor(), getResources().getDisplayMetrics().density);
            button.setBackground(background);
        }
        if (background instanceof ButtonShape && button instanceof FrameLayout && button.getParent() instanceof ButtonGroup) {
            connect(button, (ButtonShape) background);
        }
        if (background instanceof ButtonShape && button.getParent() instanceof ButtonGroup) pair(button, (ButtonShape) background);
        // Pages that take their colors from a cover have other backgrounds, and keep them.
        if (!(background instanceof ButtonShape) || !((ButtonShape) background).canEmphasize()) return true;
        boolean main = button.getId() == playId;
        if (main) ((ButtonShape) background).emphasize();
        int content = main ? onPrimary : onTonal;
        for (int i = 0; i < button.getChildCount(); i++) {
            View child = button.getChildAt(i);
            if (child instanceof TextView && ((TextView) child).getCurrentTextColor() != content) {
                ((TextView) child).setTextColor(content);
            } else if (child instanceof ImageView) {
                ColorStateList tint = ((ImageView) child).getImageTintList();
                if (tint == null || tint.getDefaultColor() != content) {
                    ((ImageView) child).setImageTintList(ColorStateList.valueOf(content));
                }
            }
        }
        return true;
    }

    /** Play and Shuffle are connected if both are there. */
    private void pair(ViewGroup button, ButtonShape shape) {
        ViewGroup group = (ViewGroup) button.getParent();
        if (group.getId() != pairId) return;
        View other = null;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child != button && child.getVisibility() == VISIBLE) other = child;
        }
        boolean mirrored = group.getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        shape.join(other == null ? null : button.getLeft() < other.getLeft() != mirrored ? "start" : "end");
    }

    /** The round buttons of a playlist are beside the main one, and look like those of albums. */
    private void connect(ViewGroup button, ButtonShape shape) {
        shape.join(button.getId() == shuffleId ? "start" : "end");
        ColorStateList tint = tint(button);
        // Not every icon has one, but both buttons have the same color.
        ViewGroup group = (ViewGroup) button.getParent();
        for (int i = 0; tint == null && i < group.getChildCount(); i++) {
            if (group.getChildAt(i) instanceof FrameLayout) tint = tint((ViewGroup) group.getChildAt(i));
        }
        if (tint == null || shape == shown && tint.getDefaultColor() == shownFor) return;
        shown = shape;
        shownFor = tint.getDefaultColor();
        shape.setTintList(ColorStateList.valueOf((int) (AlbumPage.button((long) shownFor << 32) >>> 32)));
    }

    private static ColorStateList tint(ViewGroup button) {
        for (int i = 0; i < button.getChildCount(); i++) {
            if (button.getChildAt(i) instanceof ImageView) return ((ImageView) button.getChildAt(i)).getImageTintList();
        }
        return null;
    }
}
