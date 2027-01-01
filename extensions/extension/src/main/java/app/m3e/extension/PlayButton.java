package app.m3e.extension;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** A large toggle button: round when paused, squarer while playing or pressed. Its neighbors make room when pressed. */
public class PlayButton extends ImageView implements ViewTreeObserver.OnPreDrawListener {
    /** While playing. A little squarer than the 28dp of Material 3, but still rounder than when it is pressed. */
    private static final float PLAYING_CORNER = 20;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density = getResources().getDisplayMetrics().density;
    private final String pauseLabel;
    private ValueAnimator animator;
    private View cast;
    /** The corner in pixels, or -1 until the size is known. */
    private float corner = -1;
    private boolean wasPressed, wasOn;
    private final Runnable letGo = this::updateShape;
    /** Lyrics, queue and cover are pages with the same buttons, which fade into each other. So these move together. */
    private static final class Shared {
        Squeeze squeeze;
        /** The page whose button was pressed last. */
        PlayButton owner;
    }

    private static final Shared TRANSPORT = new Shared(), PAGES = new Shared();
    private static final Set<PlayButton> attached = new HashSet<>();
    /** This button and its neighbors, and the lyrics, cast and queue buttons below. */
    private final Row row = new Row(TRANSPORT, "previous_rewind", "play_pause", "next_fast_forward");
    private final Row lower = new Row(PAGES, "player_lyrics", "media_route_button", "player_queue");
    private boolean showsPause;

    public PlayButton(Context context, AttributeSet attrs) {
        super(context, attrs);
        int id = getResources().getIdentifier("pause_button", "string", context.getPackageName());
        pauseLabel = id == 0 ? "" : getResources().getString(id);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius());
            }
        });
        M3E.register(this);
        applyPalette();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached.add(this);
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        attached.remove(this);
        for (Shared shared : new Shared[] {TRANSPORT, PAGES}) {
            if (shared.owner != this) continue;
            shared.owner = null;
            shared.squeeze.reset();
            moveAll();
        }
        super.onDetachedFromWindow();
    }

    /**
     * The cast button hides itself while no device is around, but keeps its place. Its width is taken away then, so
     * that its neighbors fill the row. Its visibility is left alone, because it manages that itself.
     */
    @Override
    public boolean onPreDraw() {
        row.check();
        lower.check();
        row.apply();
        lower.apply();
        if (cast == null) {
            int id = getResources().getIdentifier("media_route_button", "id", getContext().getPackageName());
            cast = ((View) getParent()).findViewById(id);
            if (cast == null) return true;
        }
        CastButton.onFrame(cast);
        // In this layout, 0 means an equal share of the row.
        int width = cast.getVisibility() == VISIBLE ? 0 : 1;
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) cast.getLayoutParams();
        if (params.width != width) {
            params.width = width;
            // The other two are as far from each other then as all three are otherwise.
            params.setMarginEnd(width == 0 ? params.getMarginStart() : 0);
            cast.setLayoutParams(params);
        }
        return true;
    }

    void applyPalette() {
        paint.setColor(M3E.palette.primary);
        super.setImageTintList(ColorStateList.valueOf(M3E.palette.onPrimary));
        invalidate();
    }

    /** The app tints the icon for its own background, which would be unreadable on this one. */
    @Override
    public void setImageTintList(ColorStateList tint) {
        super.setImageTintList(ColorStateList.valueOf(M3E.palette.onPrimary));
    }

    /** The app labels the button with what it does next, so "Pause" means that music is playing. */
    @Override
    public void setContentDescription(CharSequence description) {
        super.setContentDescription(description);
        // The super constructor gets here before the fields are set.
        if (pauseLabel == null) return;
        showsPause = pauseLabel.contentEquals(description == null ? "" : description);
        M3E.setPlaying(showsPause);
        updateShape();
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        if (paint != null) updateShape();
    }

    private void updateShape() {
        boolean pressed = isPressed(), on = showsPause;
        if (pressed == wasPressed && on == wasOn) return;
        if (!pressed && wasPressed && isAttachedToWindow() && Spring.isHeld(animator)) {
            // A short tap still shows the whole motion.
            removeCallbacks(letGo);
            postDelayed(letGo, 8);
            return;
        }
        wasPressed = pressed;
        wasOn = on;
        if (animator != null) animator.cancel();
        float from = corner, to = targetCorner();
        if (from < 0 || !isAttachedToWindow() || !M3E.animationsEnabled()) {
            setCorner(-1);
            return;
        }
        animator = ValueAnimator.ofFloat(from, to);
        animator.setDuration(Spring.FAST_SPATIAL.duration);
        animator.setInterpolator(Spring.FAST_SPATIAL);
        animator.addUpdateListener(a -> setCorner((float) a.getAnimatedValue()));
        animator.start();
    }

    private float targetCorner() {
        float height = Math.min(getWidth(), getHeight()) / density;
        return density * (wasPressed ? Corners.pressed(height) : wasOn ? Math.min(PLAYING_CORNER, height / 2) : height / 2);
    }

    private void setCorner(float value) {
        corner = value;
        invalidateOutline();
        invalidate();
    }

    private float radius() {
        if (corner < 0 && getWidth() > 0) corner = targetCorner();
        return Math.max(0, Math.min(corner, Math.min(getWidth(), getHeight()) / 2f));
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (animator == null || !animator.isRunning()) corner = -1;
    }

    /** Lets the app lay out the rows as usual, and then changes the widths. */
    private static void moveAll() {
        for (PlayButton button : attached) {
            ((View) button.getParent()).requestLayout();
            button.row.applied = button.lower.applied = false;
            button.invalidate();
        }
    }

    /** Buttons beside each other, of which the pressed one takes some width from the others. */
    private final class Row {
        private final String[] names;
        private final Shared shared;
        private final Squeeze squeeze;
        private View[] all, shown = new View[0];
        private boolean applied, moved;
        /** The edges that the app gives the buttons, and those they have been given here. */
        private int[] restLeft, restRight, putLeft, putRight;

        Row(Shared shared, String... names) {
            this.shared = shared;
            if (shared.squeeze == null) shared.squeeze = new Squeeze(density, PlayButton::moveAll);
            squeeze = shared.squeeze;
            this.names = names;
        }

        void check() {
            if (all == null) {
                all = new View[names.length];
                for (int i = 0; i < names.length; i++) {
                    int id = getResources().getIdentifier(names[i], "id", getContext().getPackageName());
                    all[i] = ((View) getParent()).findViewById(id);
                }
            }
            // The cast button can be hidden.
            int count = 0;
            for (View button : all) if (button != null && button.getVisibility() == VISIBLE) count++;
            if (count != shown.length) shown = new View[count];
            int next = 0;
            for (View button : all) if (button != null && button.getVisibility() == VISIBLE) shown[next++] = button;
            if (count < 2) return;
            if (shown[0].getLeft() > shown[count - 1].getLeft()) {
                for (int i = 0; i < count / 2; i++) {
                    View first = shown[i];
                    shown[i] = shown[count - 1 - i];
                    shown[count - 1 - i] = first;
                }
            }
            boolean pressed = false;
            for (View button : shown) pressed |= button.isPressed();
            if (pressed) shared.owner = PlayButton.this;
            if (shared.owner == PlayButton.this) squeeze.check(shown);
        }

        void apply() {
            int count = shown.length;
            if (applied || count < 2) return;
            boolean active = squeeze.isActive() && squeeze.count() == count;
            if (!active && !moved) return;
            applied = true;
            int[] left = new int[count], right = new int[count];
            for (int i = 0; i < count; i++) {
                left[i] = shown[i].getLeft();
                right[i] = shown[i].getRight();
            }
            // A page that fades out is not laid out anymore, so the buttons can still be where they were put before.
            if (!moved || !Arrays.equals(left, putLeft) || !Arrays.equals(right, putRight)) {
                restLeft = left.clone();
                restRight = right.clone();
            }
            putLeft = restLeft.clone();
            putRight = restRight.clone();
            moved = active;
            if (moved) squeeze.apply(putLeft, putRight);
            for (int i = 0; i < count; i++) shown[i].layout(putLeft[i], shown[i].getTop(), putRight[i], shown[i].getBottom());
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float radius = radius();
        canvas.drawRoundRect(0, 0, getWidth(), getHeight(), radius, radius, paint);
        super.onDraw(canvas);
    }
}
