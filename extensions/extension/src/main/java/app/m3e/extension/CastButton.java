package app.m3e.extension;

import android.os.SystemClock;
import android.view.View;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Keeps the cast button of the player in its place. The app stops looking for devices when it goes to the background,
 * and hides the button until it has found them again, which would change the size of the buttons beside it each time.
 */
public final class CastButton {
    /** How long the player has to be open without any device before the button goes away. */
    private static final long PATIENCE = 8000;
    /** Buttons that the app wants to hide, and since when they are waiting on the screen, or 0. */
    private static final Map<View, Long> waiting = new WeakHashMap<>();
    /** Before the first device is found, the app decides alone. */
    private static boolean found;

    private CastButton() {
    }

    /** Called with the visibility that the app gives the button, and returns the one it gets. */
    @SuppressWarnings("unused")
    public static int visibility(View button, int wanted) {
        if (wanted == View.VISIBLE) {
            found = true;
            waiting.remove(button);
            return wanted;
        }
        if (!found || button.getVisibility() != View.VISIBLE || isReplaced(button)) {
            waiting.remove(button);
            return wanted;
        }
        if (!waiting.containsKey(button)) waiting.put(button, 0L);
        return View.VISIBLE;
    }

    /** Called before each frame of the player. */
    static void onFrame(View button) {
        Long since = waiting.get(button);
        if (since == null) return;
        if (isReplaced(button)) {
            hide(button);
        } else if (since == 0 && button.hasWindowFocus()) {
            long now = SystemClock.uptimeMillis();
            waiting.put(button, now);
            button.postDelayed(() -> giveUp(button, now), PATIENCE);
        }
    }

    private static void giveUp(View button, long since) {
        Long current = waiting.get(button);
        if (current == null || current != since) return;
        if (button.hasWindowFocus()) {
            found = false;
            hide(button);
        } else {
            // Starts again when the player is back.
            waiting.put(button, 0L);
        }
    }

    private static void hide(View button) {
        waiting.remove(button);
        boolean before = found;
        found = false;
        button.setVisibility(View.INVISIBLE);
        found = before;
    }

    /** While listening together, the app shows how many people there are in the same place. */
    private static boolean isReplaced(View button) {
        int id = button.getResources().getIdentifier("shareplay_badge", "id", button.getContext().getPackageName());
        View badge = id == 0 || !(button.getParent() instanceof View) ? null : ((View) button.getParent()).findViewById(id);
        return badge != null && badge.getVisibility() == View.VISIBLE;
    }
}
