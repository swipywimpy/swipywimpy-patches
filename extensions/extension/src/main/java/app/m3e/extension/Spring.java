package app.m3e.extension;

import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;

/** The springs of Material 3 Expressive, from the values that Google's Material library uses. */
final class Spring implements TimeInterpolator {
    /** For the shape of a button that is pressed. Google picked one that does not overshoot. */
    static final Spring EFFECTS = new Spring(1, 1600, 200);
    /** For something large that appears or fades, like the blur of the page. */
    static final Spring SLOW_EFFECTS = new Spring(1, 800, 300);
    /** For everything that moves or is switched: button groups and toggle buttons. */
    static final Spring FAST_SPATIAL = new Spring(0.6f, 800, 400);

    /** For what crosses the whole screen. The time is the one that sheets take to slide all the way. */
    static final Spring SLOW_SPATIAL = new Spring(0.8f, 200, 512);

    /** For the player that opens. The same, but it goes too far by only 0.9 percent of the way. */
    static final Spring OPENING = new Spring(0.83f, 200, 512);

    /** For the player that closes. It goes too far by only 0.4 percent of the way, which the mini player does for it. */
    static final Spring CLOSING = new Spring(0.87f, 300, 600);

    /** How long a button stays pressed at least, in milliseconds: until the spring above has arrived. Taps are shorter. */
    static final int HOLD = 110;

    /** Whether a button is still being pressed in. By the animation, because the app can be busy with what the tap does. */
    static boolean isHeld(ValueAnimator animator) {
        return animator != null && animator.isRunning() && animator.getCurrentPlayTime() < HOLD;
    }

    /** In milliseconds, when the spring has come to rest. */
    final int duration;
    private final double damping, frequency;

    private Spring(float damping, float stiffness, int duration) {
        this.damping = damping;
        this.frequency = Math.sqrt(stiffness);
        this.duration = duration;
    }

    /** Of a spring that is not damped completely: when it gets to its place for the first time, in seconds. */
    float arrival() {
        return (float) ((Math.PI - Math.acos(damping)) / (frequency * Math.sqrt(1 - damping * damping)));
    }

    /** How fast it is, in parts of the way per second. */
    float speed(float time) {
        double damped = frequency * Math.sqrt(1 - damping * damping);
        return (float) (frequency * frequency / damped * Math.exp(-damping * frequency * time) * Math.sin(damped * time));
    }

    /** How far it is from its place some time after it went through that with a speed of 1. */
    float swing(float time) {
        double damped = frequency * Math.sqrt(1 - damping * damping);
        return (float) (Math.exp(-damping * frequency * time) * Math.sin(damped * time) / damped);
    }

    @Override
    public float getInterpolation(float fraction) {
        if (fraction >= 1) return 1;
        double time = fraction * duration / 1000d, decay = Math.exp(-damping * frequency * time);
        if (damping >= 1) return (float) (1 - decay * (1 + frequency * time));
        double damped = frequency * Math.sqrt(1 - damping * damping);
        return (float) (1 - decay * (Math.cos(damped * time) + damping * frequency / damped * Math.sin(damped * time)));
    }
}
