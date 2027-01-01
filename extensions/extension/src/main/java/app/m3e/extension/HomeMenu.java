package app.m3e.extension;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

/**
 * Marks the place of the menu beside the profile picture on Home. The app's own round button is moved there. While the
 * header scrolls away, the button glides to its corner, around the picture, and gets its circle on the way.
 */
@SuppressWarnings("unused")
public final class HomeMenu extends View implements ViewTreeObserver.OnPreDrawListener {
    /** From the edge of the screen to the middle of the round button, in dp. */
    private static final float BUTTON_CENTER = 40;
    /** How far the header scrolls until the button is in its corner, in dp. */
    private static final float DISTANCE = 72;
    /** The distance from the middle of the picture at which the circle does not touch it, in dp. */
    private static final float CLEARANCE = 42;

    private final int[] place = new int[2], barPlace = new int[2], picturePlace = new int[2];
    private View bar, list, picture;
    private int restingTop = Integer.MIN_VALUE;
    private boolean inHeader;

    public HomeMenu(Context context, AttributeSet attrs) {
        super(context, attrs);
        // The round button has the same meaning, and can be clicked.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        bar = find("floating_app_bar_container");
        list = find("listen_now_recycler");
        picture = find("user_profile_badge");
        restingTop = Integer.MIN_VALUE;
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        release();
        bar = list = picture = null;
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onPreDraw() {
        if (bar == null || list == null || picture == null || getWidth() == 0 || bar.getWidth() == 0) return true;
        if (picture.getVisibility() == GONE || !isShown()) {
            release();
            return true;
        }
        getLocationInWindow(place);
        if (restingTop == Integer.MIN_VALUE || !list.canScrollVertically(-1)) restingTop = place[1];
        float density = getResources().getDisplayMetrics().density;
        float scrolled = Math.max(0, restingTop - place[1]) / density, part = Math.min(1, scrolled / DISTANCE);
        ((View) bar.getParent()).getLocationInWindow(barPlace);
        float edge = BUTTON_CENTER * density;
        float button = barPlace[0] + bar.getLeft() + (getLayoutDirection() == LAYOUT_DIRECTION_RTL ? edge : bar.getWidth() - edge);
        if (!inHeader) bar.animate().cancel();
        inHeader = true;
        float way = place[0] + getWidth() / 2f - button;
        // Starts and ends slowly, but never faster than the picture gets out of the way.
        float left = 1 - part * part * (3 - 2 * part);
        // The picture is a little further in than the corner, if there is one.
        picture.getLocationInWindow(picturePlace);
        float inward = Math.abs(picturePlace[0] + picture.getWidth() / 2f - button);
        float beside = picture.getAlpha() == 0 ? 0 : (float) Math.sqrt(Math.max(0, CLEARANCE * CLEARANCE - scrolled * scrolled)) * density;
        float needed = beside == 0 ? 0 : (inward + beside) / Math.max(1, Math.abs(way));
        left = Math.min(1, Math.max(left, needed));
        bar.setTranslationX(way * left);
        PlainButtons.setHeader(1 - left);
        return true;
    }

    /** Lets the round button go to where the app has it. */
    private void release() {
        if (!inHeader) return;
        inHeader = false;
        bar.animate().translationX(0).setDuration(Spring.EFFECTS.duration).setInterpolator(Spring.EFFECTS).start();
        PlainButtons.leaveHeader();
    }

    private View find(String name) {
        int id = getResources().getIdentifier(name, "id", getContext().getPackageName());
        if (id == 0) return null;
        for (ViewParent parent = getParent(); parent instanceof View; parent = parent.getParent()) {
            View found = ((View) parent).findViewById(id);
            if (found != null) return found;
        }
        return null;
    }
}
