package app.m3e.extension;

import android.animation.ValueAnimator;
import android.content.Context;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.util.Log;
import android.view.View;
import android.view.ViewTreeObserver;

/**
 * Sits invisibly in the shuffle, repeat and autoplay buttons, and gives them the shape of a connected group: one pill
 * with small corners between the buttons, where the one that is on is round. The app shows another view on top while one
 * is on.
 */
public class ToggleStyler extends View implements ViewTreeObserver.OnPreDrawListener {
    private float corner = -1, target = -1;
    private ValueAnimator animator;
    private View card, on;
    private boolean held;
    private long since;
    /** Draws the corners, because those of a card are all the same. */
    private ButtonGroup group;
    private Palette shown;
    private boolean shownOn;
    private int offColor;

    public ToggleStyler(Context context, AttributeSet attrs) {
        super(context, attrs);
        setVisibility(GONE);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        View parent = (View) getParent();
        on = parent.findViewById(getResources().getIdentifier("button_on", "id", getContext().getPackageName()));
        card = (View) parent.getParent();
        group = card.getParent() instanceof ButtonGroup ? (ButtonGroup) card.getParent() : null;
        if (group != null) group.join(card, this);
        target = -1;
        // Only there with the patch of the player.
        int id = getResources().getIdentifier("m3e_player_segment", "color", getContext().getPackageName());
        offColor = id == 0 ? 0 : getContext().getColor(id);
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onPreDraw() {
        if (card == null || on == null || card.getHeight() == 0) return true;
        float density = getResources().getDisplayMetrics().density, height = card.getHeight() / density;
        long now = SystemClock.uptimeMillis();
        if (card.isPressed()) {
            if (!held) since = now;
            held = true;
        } else if (held && now < since + Spring.HOLD) {
            // A short tap still shows the whole motion.
            card.postInvalidateDelayed(since + Spring.HOLD - now);
        } else {
            held = false;
        }
        boolean isOn = on.getVisibility() == VISIBLE;
        if (offColor != 0 && (shown != M3E.palette || shownOn != isOn)) {
            shown = M3E.palette;
            shownOn = isOn;
            on.setBackgroundColor(shown.primary);
            // The icon is a hole in the view on top, so this is its color.
            ((View) getParent()).setBackgroundColor(isOn ? shown.onPrimary : offColor);
        }
        float next = density * (group != null ? held ? ButtonShape.INNER_PRESSED : isOn ? height / 2 : ButtonShape.INNER
                : held ? Corners.pressed(height) : isOn ? Corners.selected(height) : height / 2);
        if (next == target) return true;
        boolean first = target < 0;
        target = next;
        if (animator != null) animator.cancel();
        if (first || !M3E.animationsEnabled()) {
            setCorner(next);
            return true;
        }
        animator = ValueAnimator.ofFloat(corner, next);
        animator.setDuration(Spring.FAST_SPATIAL.duration);
        animator.setInterpolator(Spring.FAST_SPATIAL);
        animator.addUpdateListener(a -> setCorner((float) a.getAnimatedValue()));
        animator.start();
        return true;
    }

    /** The corner beside another button of the group, in pixels. */
    float inner() {
        return Math.max(0, corner);
    }

    private void setCorner(float value) {
        corner = value;
        if (group != null) {
            group.invalidate();
            value = 0;
        }
        try {
            card.getClass().getMethod("setRadius", float.class).invoke(card, Math.max(0, value));
        } catch (ReflectiveOperationException e) {
            Log.w("AM M3E", "Could not shape a toggle button", e);
        }
    }
}
