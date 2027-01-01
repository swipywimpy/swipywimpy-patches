package app.m3e.extension;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;

import java.lang.ref.WeakReference;

/**
 * Draws the tab bar on top of the app's own one. That one stays in place, nearly invisible, and keeps handling
 * selection, navigation and screen readers. When compact, the current cover sits next to the bar.
 */
public class FloatingBar extends View implements ViewTreeObserver.OnPreDrawListener {
    private static final String[] ICONS = {"home", "new", "radio", "library", "search"};
    private static final int COVER_LOBES = 7;
    /** The space between the round cover and the edge of its surface, in dp. */
    static final int COVER_GAP = 6;
    private static final int LABEL_GAP = 6;
    private static final int TAB_INSET = 7;
    private static final int MIN_SIDE_INSET = 4;
    /** How wide the mini player is on a phone. */
    private static final int USUAL_WIDTH = 348;
    private static WeakReference<FloatingBar> current = new WeakReference<>(null);

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint cover = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path shape = new Path();
    private final Path segment = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final Matrix matrix = new Matrix();
    private final float dp = getResources().getDisplayMetrics().density;
    private final Drawable[][] icons = new Drawable[ICONS.length][2];
    private final float[] lefts = new float[ICONS.length];
    private final float[] widths = new float[ICONS.length];
    /** How selected each tab looks, from 0 to 1, with some overshoot. */
    private final float[] active = new float[ICONS.length];
    private final float[] from = new float[ICONS.length];

    /** Labels are centered by their capitals, because the full line height leaves them too low or high. */
    private final float capHeight;
    private ViewGroup menu;
    private ValueAnimator tabAnimator;
    private ValueAnimator compactAnimator;
    private int selected = -1;
    private int pressed = -1;
    private boolean compact;
    private float fraction;
    private Bitmap shaderSource;
    /** Where a finger was put on the round cover, until it is lifted. */
    private MotionEvent coverTouch;
    /** The sheet of the player, while the finger drags it by the round cover, and how far its handle is from the finger. */
    private View dragged;
    private float dragX, dragY;
    /** How far the round cover is pressed, from 0 to 1. */
    private float press;
    private ValueAnimator pressAnimator;
    /** The same for each tab, whose pill gets smaller and less round. It goes a little too far on its way back. */
    private final float[] squeezed = new float[ICONS.length];
    private final ValueAnimator[] squeezers = new ValueAnimator[ICONS.length];
    /** How fast the bar leaves when the player opens. The app has 12, with which it would rush in and stop at once. */
    private static final float SLIDE = 7;
    /** How far the bar is above its place, after it has come back. */
    private float risen;
    private final Bounce rise = new Bounce(value -> {
        risen = value;
        invalidate();
    });
    /** How far the round cover is below its place, after the player has landed on it. */
    private float sunk;
    private final Bounce bounce = new Bounce(value -> {
        sunk = value;
        invalidate();
    });

    public FloatingBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        for (int i = 0; i < ICONS.length; i++) {
            icons[i][0] = drawable("m3e_tab_" + ICONS[i] + "_outline");
            icons[i][1] = drawable("m3e_tab_" + ICONS[i] + "_filled");
        }
        text.setTextSize(14 * dp);
        int font = id("bold", "font");
        text.setTypeface(font == 0 ? Typeface.DEFAULT_BOLD : getResources().getFont(font));
        Rect bounds = new Rect();
        text.getTextBounds("H", 0, 1, bounds);
        capHeight = bounds.height();
        current = new WeakReference<>(this);
        M3E.register(this);
    }

    private int id(String name, String type) {
        return getResources().getIdentifier(name, type, getContext().getPackageName());
    }

    private Drawable drawable(String name) {
        return getContext().getDrawable(id(name, "drawable")).mutate();
    }

    private int color(String name) {
        return getContext().getColor(id(name, "color"));
    }

    static void setCompact(boolean value) {
        FloatingBar bar = current.get();
        if (bar == null || bar.compact == value || (value && !bar.hasSong())) return;
        bar.compact = value;
        if (bar.compactAnimator != null) bar.compactAnimator.cancel();
        if (!M3E.animationsEnabled()) {
            bar.setFraction(value ? 1 : 0);
            return;
        }
        bar.compactAnimator = ValueAnimator.ofFloat(bar.fraction, value ? 1 : 0);
        bar.compactAnimator.setDuration(420);
        bar.compactAnimator.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        bar.compactAnimator.addUpdateListener(a -> bar.setFraction((float) a.getAnimatedValue()));
        bar.compactAnimator.start();
    }

    /** Where the round cover is in the window while the tab bar is at rest, or nothing if it is not shown. */
    static RectF coverPlace() {
        FloatingBar bar = current.get();
        if (bar == null || !bar.compact || bar.fraction < 0.5f) return null;
        int[] place = new int[2];
        bar.getLocationInWindow(place);
        float size = bar.getHeight(), right = place[0] + bar.getWidth();
        float top = place[1] - ((View) bar.getParent()).getTranslationY();
        return new RectF(right - size, top, right, top + size);
    }

    /** Where the middle of the mini player is in the window. Once it is the round cover, that is the middle of the tab bar. */
    static float playerMiddle() {
        FloatingBar bar = current.get();
        if (bar == null || bar.getHeight() == 0 || !(bar.getParent() instanceof View)) return Float.NaN;
        View tabs = (View) bar.getParent(), player = bar.sibling("mini_player_blur");
        int[] place = new int[2];
        ((View) tabs.getParent()).getLocationInWindow(place);
        float middle = place[1] + tabs.getTop() + tabs.getHeight() / 2f;
        if (player == null || player.getVisibility() != VISIBLE || player.getHeight() == 0) return middle;
        return middle + (place[1] + player.getTop() + player.getHeight() / 2f - middle) * (1 - bar.fraction);
    }

    /** From 0 to 1: how much of the mini player is there as a bar above the tabs. */
    static float playerShown() {
        FloatingBar bar = current.get();
        View player = bar == null ? null : bar.sibling("mini_player_blur");
        return player == null || player.getVisibility() != VISIBLE || player.getHeight() == 0 ? 0 : Math.max(0, Math.min(1, 1 - bar.fraction));
    }

    static int containerColor() {
        FloatingBar bar = current.get();
        return bar == null ? 0 : bar.color("m3e_nav_container");
    }

    /** The player has taken the round cover along. */
    static void onPlayerOpens() {
        FloatingBar bar = current.get();
        if (bar == null) return;
        bar.bounce.stop();
        bar.rise.stop();
        bar.invalidate();
    }

    /** The way of the bar from below the screen to its place. */
    private float way() {
        View bar = (View) getParent();
        return ((View) bar.getParent()).getHeight() - bar.getTop();
    }

    /** Moves the bar out of the way of the player, after the app has done that in its own way. */
    static void slide(float progress) {
        FloatingBar bar = current.get();
        if (bar != null) ((View) bar.getParent()).setTranslationY(bar.way() * (1 - (float) Math.exp(-SLIDE * progress)));
    }

    /** How far the bar moves per part of the way of the player, at the end of it. */
    static float wayUp() {
        FloatingBar bar = current.get();
        return bar == null ? 0 : bar.way() * SLIDE;
    }

    /** The bar goes on with its speed when the player has closed, and comes back. */
    static void settle(float speed, float since) {
        FloatingBar bar = current.get();
        if (bar != null) bar.rise.start(speed, since);
    }

    static void bounce(float speed, float since) {
        FloatingBar bar = current.get();
        if (bar != null) bar.bounce.start(speed, since);
    }

    /** The mini player hides again if the player went back to the round cover. */
    static void onPlayerClosed() {
        FloatingBar bar = current.get();
        if (bar != null) bar.setFraction(bar.fraction);
    }

    /** How large the round cover is while a finger presses it. */
    static float coverScale() {
        FloatingBar bar = current.get();
        return bar == null ? 1 : 1 - 0.06f * bar.press;
    }

    private void squeeze(int tab, boolean in) {
        ValueAnimator last = squeezers[tab];
        // A tap is shorter than the way in, which is finished first.
        long wait = !in && Spring.isHeld(last) ? Spring.HOLD - last.getCurrentPlayTime() : 0;
        if (wait > 0) {
            postDelayed(() -> {
                if (pressed != tab && squeezers[tab] == last) squeeze(tab, false);
            }, wait);
            return;
        }
        if (last != null) last.cancel();
        float goal = in ? 1 : 0;
        if (!M3E.animationsEnabled()) {
            squeezed[tab] = goal;
            invalidate();
            return;
        }
        Spring spring = in ? Spring.EFFECTS : Spring.FAST_SPATIAL;
        ValueAnimator animator = ValueAnimator.ofFloat(squeezed[tab], goal);
        animator.setDuration(spring.duration);
        animator.setInterpolator(spring);
        animator.addUpdateListener(a -> {
            squeezed[tab] = (float) a.getAnimatedValue();
            invalidate();
        });
        squeezers[tab] = animator;
        animator.start();
    }

    private void setPressed(int target) {
        if (target != pressed) {
            if (pressed >= 0 && pressed < ICONS.length) squeeze(pressed, false);
            if (target >= 0 && target < ICONS.length) squeeze(target, true);
        }
        pressed = target;
        invalidate();
        float goal = target == ICONS.length ? 1 : 0;
        if (pressAnimator != null) pressAnimator.cancel();
        if (press == goal) return;
        if (!M3E.animationsEnabled()) {
            press = goal;
            return;
        }
        pressAnimator = ValueAnimator.ofFloat(press, goal);
        pressAnimator.setDuration(150);
        pressAnimator.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        pressAnimator.addUpdateListener(a -> {
            press = (float) a.getAnimatedValue();
            invalidate();
        });
        pressAnimator.start();
    }

    private View sibling(String name) {
        return getRootView().findViewById(id(name, "id"));
    }

    private boolean hasSong() {
        View blur = sibling("mini_player_blur");
        return blur != null && blur.getVisibility() == VISIBLE;
    }

    private void setFraction(float value) {
        fraction = value;
        View player = sibling("player_coordinator");
        View content = sibling("mini_player_content");
        View blur = sibling("mini_player_blur");
        float tuck = clamp(value / 0.6f);
        if (content != null) {
            // Shrinks toward the spot where the cover appears.
            content.setPivotX(content.getWidth() - getHeight() / 2f);
            content.setPivotY(content.getHeight() + 8 * dp);
            content.setScaleX(1 - 0.7f * tuck);
            content.setScaleY(1 - 0.7f * tuck);
            content.setAlpha(1 - tuck);
        }
        if (blur != null) blur.setAlpha(0);
        // Once it is gone, the whole sheet moves away, so that it does not catch touches meant for the page. It leaves the
        // screen, because the moving covers of some albums are not in the mini player and stay visible.
        if (player != null && content != null && !PlayerMorph.isOpen()) {
            moveAway(player, tuck == 1);
        }
        invalidate();
    }

    /** A finger that still has the player would seem to jump if that moved. Until it is lifted, the player is only invisible. */
    private void moveAway(View player, boolean away) {
        boolean waits = away && PlayerMorph.isHeld();
        player.setTransitionAlpha(waits ? 0 : 1);
        player.setTranslationY(away && !waits ? getRootView().getHeight() : 0);
    }

    /** The finger that had the player is gone. */
    static void onPlayerReleased() {
        FloatingBar bar = current.get();
        if (bar != null) bar.invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        current = new WeakReference<>(this);
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onPreDraw() {
        if (menu == null) {
            ViewGroup parent = (ViewGroup) getParent();
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (child != this && child instanceof ViewGroup && ((ViewGroup) child).getChildCount() == ICONS.length) {
                    menu = (ViewGroup) child;
                }
            }
            if (menu == null) return true;
            // Fully transparent views are skipped by screen readers.
            menu.setAlpha(0.01f);
            // The cover leaves the bar a little when it bounces.
            parent.setClipChildren(false);
            parent.setClipToPadding(false);
            if (parent.getParent() instanceof ViewGroup) ((ViewGroup) parent.getParent()).setClipChildren(false);
            bringToFront();
        }
        int now = -1;
        for (int i = 0; i < Math.min(ICONS.length, menu.getChildCount()); i++) {
            if (menu.getChildAt(i).isSelected()) now = i;
        }
        if (now != -1 && now != selected) select(now);
        if (compact && !hasSong()) setCompact(false);
        View blur = sibling("mini_player_blur");
        if (blur != null && blur.getAlpha() != 0) blur.setAlpha(0);
        // The sheet comes back when another song starts.
        if (fraction >= 0.6f && !PlayerMorph.isOpen()) {
            View player = sibling("player_coordinator");
            if (player != null && player.getTranslationY() == 0) moveAway(player, true);
        }
        return true;
    }

    private void select(int index) {
        boolean first = selected == -1;
        selected = index;
        if (tabAnimator != null) tabAnimator.cancel();
        if (first || !M3E.animationsEnabled()) {
            for (int i = 0; i < active.length; i++) active[i] = i == index ? 1 : 0;
            invalidate();
            return;
        }
        System.arraycopy(active, 0, from, 0, active.length);
        tabAnimator = ValueAnimator.ofFloat(0, 1);
        tabAnimator.setDuration(420);
        tabAnimator.setInterpolator(new OvershootInterpolator(1.2f));
        tabAnimator.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            for (int i = 0; i < active.length; i++) active[i] = from[i] + ((i == selected ? 1 : 0) - from[i]) * t;
            invalidate();
        });
        tabAnimator.start();
    }

    private String label(int index) {
        CharSequence label = menu == null || index >= menu.getChildCount() ? null
                : menu.getChildAt(index).getContentDescription();
        return label == null ? "" : label.toString();
    }

    private static float clamp(float value) {
        return Math.max(0, Math.min(1, value));
    }

    private void layoutTabs(float left, float right) {
        float inset = TAB_INSET * dp;
        float cell = getHeight() - 2 * inset;
        float room = right - left - 2 * inset;
        float total = 0;
        for (int i = 0; i < ICONS.length; i++) {
            // Every tab keeps a round cell, and the active one grows by its label.
            // The cell already has equal space on both sides of the icon. Icons are drawn with a small margin of
            // their own, which the label does not have, so its side gets a little more.
            widths[i] = cell + labelRoom(i) * active[i] * (1 - fraction);
            total += widths[i];
        }
        float gap = (room - total) / (ICONS.length - 1);
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float x = left + inset;
        for (int n = 0; n < ICONS.length; n++) {
            int i = rtl ? ICONS.length - 1 - n : n;
            lefts[i] = x;
            x += widths[i] + gap;
        }
    }

    /** How much a tab grows by its label. */
    private float labelRoom(int index) {
        return Math.min(text.measureText(label(index)), getWidth() * 0.3f) + (LABEL_GAP + 3) * dp;
    }

    /**
     * At rest the bar is as wide as its tabs need, so that the space between them is the same for a short and a long
     * label. It always stays a little narrower than the mini player above it.
     */
    private float sideInset() {
        float cell = getHeight() - 2 * TAB_INSET * dp;
        // Wide screens have more space between the tabs.
        float needed = 2 * TAB_INSET * dp + ICONS.length * cell + Math.max(0, getWidth() - USUAL_WIDTH * dp);
        for (int i = 0; i < ICONS.length; i++) needed += labelRoom(i) * active[i];
        return Math.max(MIN_SIDE_INSET * dp, (getWidth() - needed) / 2);
    }

    private float barLeft() {
        return sideInset() * (1 - fraction);
    }

    /** Compact, it needs the full width beside the round cover. */
    private float barRight() {
        return getWidth() - sideInset() * (1 - fraction) - fraction * (getHeight() + 8 * dp);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float height = getHeight();
        float right = barRight();
        float start = barLeft();
        layoutTabs(start, right);
        int activeColor = color("m3e_tab_active");
        canvas.save();
        canvas.translate(0, -risen);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color("m3e_nav_container"));
        canvas.drawRoundRect(start, 0, right, height, height / 2, height / 2, paint);
        // A hairline keeps the bar apart from pages of a similar color.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp);
        paint.setColor(activeColor);
        paint.setAlpha(26);
        float half = dp / 2;
        canvas.drawRoundRect(start + half, half, right - half, height - half, height / 2, height / 2, paint);
        paint.setStyle(Paint.Style.FILL);

        int idleColor = color("m3e_tab_idle");
        float inset = TAB_INSET * dp;
        for (int i = 0; i < ICONS.length; i++) {
            float on = clamp(active[i]);
            float left = lefts[i];
            if (on > 0) {
                paint.setColor(color("m3e_indicator"));
                paint.setAlpha(Math.round(255 * on));
                float shrink = (1 - on) * 10 * dp + squeezed[i] * 2 * dp;
                float corner = (height / 2 - inset) * (1 - 0.4f * clamp(squeezed[i]));
                canvas.drawRoundRect(left + shrink, inset + shrink, left + widths[i] - shrink, height - inset - shrink,
                        corner, corner, paint);
            }
            int size = Math.round(24 * dp);
            int x = Math.round(left + (height - 2 * inset - size) / 2);
            int y = Math.round((height - size) / 2);
            for (int state = 0; state < 2; state++) {
                Drawable icon = icons[i][state];
                icon.setBounds(x, y, x + size, y + size);
                icon.setTint(state == 1 ? activeColor : idleColor);
                icon.setAlpha(Math.round(255 * (state == 1 ? on : 1 - on)));
                icon.draw(canvas);
            }
            float labelAlpha = clamp((on - 0.4f) / 0.6f) * clamp(1 - fraction * 2);
            if (labelAlpha > 0) {
                text.setColor(activeColor);
                text.setAlpha(Math.round(255 * labelAlpha));
                float textX = x + size + LABEL_GAP * dp;
                canvas.save();
                canvas.clipRect(textX, 0, left + widths[i], height);
                canvas.drawText(label(i), textX, (height + capHeight) / 2, text);
                canvas.restore();
            }
        }
        canvas.restore();
        // The player grows out of the cover, and takes it along.
        if (fraction > 0.02f && !PlayerMorph.isOpen()) drawCover(canvas, height);
    }

    private void drawCover(Canvas canvas, float height) {
        // Appears late in the motion with a small bounce, as the mini player arrives.
        float arrive = clamp((fraction - 0.35f) / 0.65f);
        if (arrive == 0) return;
        float radius = height / 2 * (arrive + 0.35f * arrive * (1 - arrive)) * coverScale();
        float cx = getWidth() - height / 2;
        float cy = height / 2 + sunk;

        flower(cx, cy, radius);
        paint.setColor(color("m3e_nav_container"));
        canvas.drawPath(shape, paint);

        Bitmap bitmap = M3E.cover;
        if (bitmap == null) return;
        if (bitmap != shaderSource) {
            cover.setShader(new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            shaderSource = bitmap;
        }
        float inner = Math.max(1, radius - COVER_GAP * dp);
        matrix.setScale(2 * inner / bitmap.getWidth(), 2 * inner / bitmap.getHeight());
        matrix.postTranslate(cx - inner, cy - inner);
        cover.getShader().setLocalMatrix(matrix);
        flower(cx, cy, inner);
        canvas.drawPath(shape, cover);

        // Progress runs around the edge of the cover.
        flower(cx, cy, Math.max(1, radius - 2 * dp));
        measure.setPath(shape, true);
        segment.rewind();
        measure.getSegment(0, measure.getLength() * Playback.progress(), segment, true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3.5f * dp);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(M3E.isNight(this) ? M3E.palette.primary : M3E.palette.strong);
        canvas.drawPath(segment, paint);
        paint.setStyle(Paint.Style.FILL);
        if (M3E.playing) postInvalidateDelayed(250);
    }

    /** How far the edge of the round cover is from its center, in a direction. */
    static double flower(double angle) {
        return 0.94 + 0.06 * Math.cos(COVER_LOBES * angle);
    }

    private void flower(float cx, float cy, float radius) {
        shape.rewind();
        for (int i = 0; i < 180; i++) {
            double angle = i / 90.0 * Math.PI;
            double r = radius * flower(angle);
            float x = cx + (float) (r * Math.sin(angle)), y = cy - (float) (r * Math.cos(angle));
            if (i == 0) shape.moveTo(x, y);
            else shape.lineTo(x, y);
        }
        shape.close();
    }

    /** Returns the tab at a position, or the number of tabs for the cover. */
    private int hit(float x) {
        if (fraction > 0.5f && x > barRight() + 4 * dp) return ICONS.length;
        int best = 0;
        float distance = Float.MAX_VALUE;
        for (int i = 0; i < ICONS.length; i++) {
            float d = Math.max(0, Math.max(lefts[i] - x, x - lefts[i] - widths[i]));
            if (d < distance) {
                distance = d;
                best = i;
            }
        }
        return best;
    }

    private void forgetCoverTouch() {
        if (coverTouch != null) coverTouch.recycle();
        coverTouch = null;
    }

    /**
     * The sheet only knows how to be dragged by the mini player, which is out of the way now. So it gets the touches as if
     * they were there. It then follows the finger, and decides where to go when that lets go.
     */
    private boolean drag(MotionEvent event) {
        int action = event.getActionMasked();
        if (dragged == null) {
            if (coverTouch == null || action != MotionEvent.ACTION_MOVE) return false;
            float up = coverTouch.getY() - event.getY();
            if (up <= ViewConfiguration.get(getContext()).getScaledTouchSlop() || up < Math.abs(event.getX() - coverTouch.getX())) return false;
            View coordinator = sibling("player_coordinator"), sheet = sibling("player_sheet_container"), content = sibling("mini_player_content");
            if (coordinator == null || sheet == null || content == null) return false;
            dragged = coordinator;
            dragX = sheet.getLeft() + sheet.getWidth() / 2f - coverTouch.getX();
            dragY = sheet.getTop() + content.getTop() + content.getHeight() / 2f - coverTouch.getY();
            getParent().requestDisallowInterceptTouchEvent(true);
            setPressed(-1);
            passOn(coverTouch);
            forgetCoverTouch();
        }
        passOn(event);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) dragged = null;
        return true;
    }

    private void passOn(MotionEvent event) {
        MotionEvent moved = MotionEvent.obtain(event);
        moved.offsetLocation(dragX, dragY);
        dragged.dispatchTouchEvent(moved);
        moved.recycle();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (drag(event)) return true;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                setPressed(hit(event.getX()));
                if (pressed == ICONS.length) coverTouch = MotionEvent.obtain(event);
                return true;
            case MotionEvent.ACTION_UP:
                forgetCoverTouch();
                int target = pressed;
                boolean inside = event.getY() >= 0 && event.getY() <= getHeight() && hit(event.getX()) == target;
                setPressed(-1);
                if (inside) open(target);
                return true;
            case MotionEvent.ACTION_CANCEL:
                forgetCoverTouch();
                setPressed(-1);
                return true;
            default:
                return true;
        }
    }

    private void open(int target) {
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        if (target < ICONS.length) {
            setCompact(false);
            if (menu != null && target < menu.getChildCount()) menu.getChildAt(target).performClick();
            return;
        }
        View content = sibling("mini_player_content");
        if (content != null) content.performClick();
    }
}
