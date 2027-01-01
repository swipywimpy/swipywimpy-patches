package app.m3e.extension;

import android.animation.ValueAnimator;
import android.view.animation.AnimationUtils;

/** The end of the spring that opens or closes the player: what it lands on goes on with the same speed, a little too far, and back. */
final class Bounce {
    private static final int DURATION = 600;

    interface Target {
        /** Gets how far it is from its place, in pixels. */
        void onBounce(float distance);
    }

    private final Spring spring;
    private final Target target;
    private ValueAnimator animator;

    Bounce(Target target) {
        this(Spring.CLOSING, target);
    }

    Bounce(Spring spring, Target target) {
        this.spring = spring;
        this.target = target;
    }

    /** Called while a frame is prepared, with the speed in pixels per second, and how long ago the place was reached. */
    void start(float speed, float since) {
        stop();
        if (!(speed > 0) || !M3E.animationsEnabled()) return;
        long landed = AnimationUtils.currentAnimationTimeMillis() - Math.round(since * 1000);
        target.onBounce(speed * spring.swing(since));
        animator = ValueAnimator.ofFloat(0, 1);
        animator.setDuration(DURATION);
        // The first step of an animator is always at its start, so the time is taken from the clock of the frames.
        animator.addUpdateListener(a -> target.onBounce((float) a.getAnimatedValue() >= 1 ? 0
                : speed * spring.swing((AnimationUtils.currentAnimationTimeMillis() - landed) / 1000f)));
        animator.start();
    }

    void stop() {
        if (animator == null) return;
        animator.cancel();
        animator = null;
        target.onBounce(0);
    }
}
