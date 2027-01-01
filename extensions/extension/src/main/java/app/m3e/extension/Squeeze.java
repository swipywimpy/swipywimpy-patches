package app.m3e.extension;

import android.animation.ValueAnimator;
import android.view.View;

/**
 * A button group of Material 3 Expressive: the pressed button grows by 15% of its width, and its neighbors make room for
 * it. At most by the space beside their labels, so that no text is cut off.
 */
final class Squeeze {
    private static final float RATIO = 0.15f;
    /** The space beside the label of a medium button, in dp. */
    private static final float LIMIT = 24;

    private final float limit;
    private final Runnable update;
    private float[] growth = new float[0];
    private ValueAnimator[] animators = new ValueAnimator[0];
    private boolean[] pressed = new boolean[0];

    Squeeze(float density, Runnable update) {
        limit = LIMIT * density;
        this.update = update;
    }

    /** Starts the animation if a button was pressed or let go. */
    void check(View... buttons) {
        if (buttons.length != growth.length) {
            for (ValueAnimator animator : animators) if (animator != null) animator.cancel();
            growth = new float[buttons.length];
            animators = new ValueAnimator[buttons.length];
            pressed = new boolean[buttons.length];
        }
        for (int i = 0; i < buttons.length; i++) {
            if (buttons[i].isPressed() == pressed[i]) continue;
            if (pressed[i] && Spring.isHeld(animators[i])) {
                // A short tap still shows the whole motion.
                buttons[i].postInvalidateOnAnimation();
                continue;
            }
            pressed[i] = !pressed[i];
            if (animators[i] != null) animators[i].cancel();
            if (!M3E.animationsEnabled()) continue;
            int index = i;
            float[] values = growth;
            ValueAnimator animator = ValueAnimator.ofFloat(growth[i], pressed[i] ? 1 : 0);
            animator.setDuration(Spring.FAST_SPATIAL.duration);
            animator.setInterpolator(Spring.FAST_SPATIAL);
            animator.addUpdateListener(a -> {
                values[index] = (float) a.getAnimatedValue();
                update.run();
            });
            animators[i] = animator;
            animator.start();
        }
    }

    int count() {
        return growth.length;
    }

    /** Puts everything back at once. */
    void reset() {
        check();
    }

    boolean isActive() {
        for (float value : growth) if (value != 0) return true;
        return false;
    }

    /** Changes the edges of the buttons, which are given in the order from left to right. */
    void apply(int[] left, int[] right) {
        if (left.length != growth.length || left.length < 2) return;
        int[] width = new int[left.length];
        for (int i = 0; i < left.length; i++) width[i] = right[i] - left[i];
        for (int i = 0; i < left.length; i++) {
            if (growth[i] == 0) continue;
            boolean first = i == 0, last = i == left.length - 1;
            int change = Math.round(growth[i] * Math.min(RATIO * width[i] * (first || last ? 1 : 0.5f), limit));
            if (!first) {
                left[i] -= change;
                right[i - 1] -= change;
            }
            if (!last) {
                right[i] += change;
                left[i + 1] += change;
            }
        }
    }
}
