package app.m3e.extension;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

import java.lang.ref.WeakReference;

/**
 * The Library screen gets its links first and its pinned covers a moment later. The app lets the links slide away then, right
 * through the covers that fade in. This shows the screen once both are there, and keeps everything still until then.
 */
@SuppressWarnings("unused")
public final class LibraryOpening {
    /** The longest wait for the covers, in milliseconds. */
    private static final long WAIT = 250;
    /** How long after the covers changes are animated again. */
    private static final long SETTLED = 600;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WeakReference<View> opening = new WeakReference<>(null);
    private static WeakReference<View> hidden = new WeakReference<>(null);
    private static long since;
    /** Without any pinned covers there is nothing to wait for the next time. */
    private static boolean hasPins = true;
    /** A Compose state, so that the items get their animation back when it changes. */
    private static Object still;
    private static final Runnable SETTLE = () -> set(false);
    /** There is nothing at all yet, so at least the title can be seen. */
    private static final Runnable EMPTY = LibraryOpening::show;
    private static final Runnable GIVE_UP = () -> {
        hasPins = false;
        show();
        MAIN.postDelayed(SETTLE, SETTLED);
    };

    private LibraryOpening() {
    }

    /** The screen was just created. Right after the app was started, it can take seconds until there is something on it. */
    public static void opened(View page) {
        if (page == null) return;
        MAIN.removeCallbacks(SETTLE);
        MAIN.removeCallbacks(GIVE_UP);
        MAIN.removeCallbacks(EMPTY);
        hidden.clear();
        opening = new WeakReference<>(page);
        set(true);
        if (!hasPins) return;
        cover(page);
        MAIN.postDelayed(EMPTY, WAIT);
    }

    private static void cover(View page) {
        since = SystemClock.uptimeMillis();
        hidden = new WeakReference<>(page);
        // The app fades its pages in by changing how transparent they are, so this is a cover in the color of the page.
        page.setForeground(new ColorDrawable(M3E.color("background_color")));
    }

    /** A link is on the screen. */
    static void onRow() {
        View page = opening.get();
        if (page == null) return;
        opening.clear();
        if (!hasPins) {
            MAIN.postDelayed(SETTLE, WAIT + SETTLED);
            return;
        }
        MAIN.removeCallbacks(EMPTY);
        if (hidden.get() != page) cover(page);
        MAIN.postDelayed(GIVE_UP, WAIT);
    }

    /** A pinned cover is on the screen. */
    static void onPin() {
        hasPins = true;
        if (opening.get() == null && hidden.get() == null) return;
        opening.clear();
        MAIN.removeCallbacks(GIVE_UP);
        MAIN.removeCallbacks(EMPTY);
        MAIN.postDelayed(SETTLE, SETTLED);
        show();
    }

    private static void show() {
        View page = hidden.get();
        if (page == null) return;
        hidden.clear();
        Drawable cover = page.getForeground();
        // Coming back to it, everything is there right away.
        if (cover == null || SystemClock.uptimeMillis() - since < 50) {
            page.setForeground(null);
            return;
        }
        ValueAnimator animator = ValueAnimator.ofInt(255, 0);
        animator.setDuration(Spring.EFFECTS.duration);
        animator.setInterpolator(Spring.EFFECTS);
        animator.addUpdateListener(a -> cover.setAlpha(Math.max(0, Math.min(255, (int) a.getAnimatedValue()))));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (page.getForeground() == cover) page.setForeground(null);
            }
        });
        animator.start();
    }

    private static void set(boolean value) {
        if (still == null) still = ComposeState.create(value);
        else ComposeState.set(still, value);
    }

    /** How an item of a list moves, appears or disappears. Nothing if it does not. */
    public static Object animation(Object spec) {
        return still != null && Boolean.TRUE.equals(ComposeState.get(still)) ? null : spec;
    }
}
