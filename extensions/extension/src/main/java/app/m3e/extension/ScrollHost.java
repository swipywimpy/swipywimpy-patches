package app.m3e.extension;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

/**
 * Holds the pages, and only watches them: touches shrink the floating bar, and scrolling blurs the page under the top
 * buttons. Its end is blurred under the bars. Pages that open over the tabs, like the settings, get one each, without bars.
 */
public class ScrollHost extends FrameLayout implements ViewTreeObserver.OnPreDrawListener {
    /** How often to look whether the page is scrolled, in milliseconds. */
    private static final int INTERVAL = 80;
    /** The view that draws a Compose screen. The app has shortened its name. */
    private static final String COMPOSE = "androidx.compose.ui.platform.a";
    private final Runnable check = this::check;
    private boolean waiting;
    private final int distance = ViewConfiguration.get(getContext()).getScaledTouchSlop() * 3;
    /** Whether this holds the tabs, and not a single page over them. */
    private final boolean tabs;
    private final PageBlur blur;
    /** For a single page: how much of the blur at its top can be seen, from 0 to 1. */
    private float scrolled;
    private boolean top = true;
    private ValueAnimator animator;
    private final int[] place = new int[2];
    private float startX;
    private float startY;

    public ScrollHost(Context context, AttributeSet attrs) {
        super(context, attrs);
        tabs = true;
        blur = new PageBlur(this, true);
    }

    private ScrollHost(Context context) {
        super(context);
        tabs = false;
        blur = new PageBlur(this, false);
    }

    /** What the next page is created for. */
    private static boolean overTabs;

    /** A page is about to be created. The ones on the tabs are already inside of this view, and sheets have no container. */
    @SuppressWarnings("unused")
    public static void container(ViewGroup container) {
        overTabs = container != null;
        for (ViewParent parent = container; parent != null; parent = parent.getParent()) {
            if (parent instanceof ScrollHost) overTabs = false;
        }
    }

    @SuppressWarnings("unused")
    public static View wrap(View page) {
        if (!overTabs || page == null) return page;
        overTabs = false;
        ScrollHost host = new ScrollHost(page.getContext());
        host.addView(page, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        return host;
    }

    /** How strongly the page is blurred at its top. */
    float amount() {
        return tabs ? PlainButtons.blur() : scrolled;
    }

    private void setAtTop(boolean value) {
        if (tabs) {
            PlainButtons.setAtTop(value);
            return;
        }
        if (value == top) return;
        top = value;
        if (animator != null) animator.cancel();
        animator = PlainButtons.animate(scrolled, value ? 0 : 1, now -> {
            scrolled = now;
            blur.refresh();
        });
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        removeCallbacks(check);
        waiting = false;
        if (animator != null) animator.end();
        super.onDetachedFromWindow();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        blur.draw(canvas, super::dispatchDraw);
    }

    /** Something on the page has changed. The buttons may have moved with it, and the blur has to leave out their new places. */
    @Override
    public void onDescendantInvalidated(View child, View target) {
        super.onDescendantInvalidated(child, target);
        if (amount() > 0) invalidate();
    }

    @Override
    public boolean onPreDraw() {
        blur.refresh();
        if (!waiting) {
            waiting = true;
            postDelayed(check, INTERVAL);
        }
        return true;
    }

    private void check() {
        waiting = false;
        try {
            setAtTop(!isScrolled(this));
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not see if the page is scrolled", e);
        }
    }

    private boolean isScrolled(View view) {
        // Pages fill most of the screen, unlike the carousels and buttons on them.
        if (view.getVisibility() != VISIBLE || view.getHeight() < getHeight() / 2 || view.getWidth() < getWidth() / 2) return false;
        if (view.getClass().getName().equals(COMPOSE)) {
            long x = Float.floatToRawIntBits(view.getWidth() / 2f), y = Float.floatToRawIntBits(view.getHeight() / 2f);
            boolean above = ComposeState.canScroll(view, x << 32 | y & 0xFFFFFFFFL, -1);
            ComposeFade.update(view, above);
            if (above) return true;
        } else {
            boolean above = view.canScrollVertically(-1);
            if (above || view.canScrollVertically(1)) {
                boolean under = isUnderButtons(view);
                ListEdge.setFading(view, !under);
                if (above && under) return true;
            }
        }
        if (!(view instanceof ViewGroup)) return false;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (isScrolled(group.getChildAt(i))) return true;
        }
        return false;
    }

    /** Lists that begin below the buttons, or below a title and a search field that stay, never get there. */
    private boolean isUnderButtons(View list) {
        getLocationInWindow(place);
        int top = place[1];
        list.getLocationInWindow(place);
        return place[1] - top < getHeight() / 8;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (!tabs) return super.dispatchTouchEvent(event);
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            startX = event.getX();
            startY = event.getY();
        } else if (action == MotionEvent.ACTION_MOVE) {
            float dy = event.getY() - startY;
            // Sideways swipes move carousels, not the page.
            if (Math.abs(dy) > distance && Math.abs(dy) > Math.abs(event.getX() - startX)) {
                FloatingBar.setCompact(dy < 0);
                startX = event.getX();
                startY = event.getY();
            }
        }
        return super.dispatchTouchEvent(event);
    }
}
