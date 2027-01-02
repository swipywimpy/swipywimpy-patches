package app.m3e.extension;

import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import org.xmlpull.v1.XmlPullParser;

/**
 * The container of a Material 3 Expressive button: fully round at rest, squarer while it is pressed or switched on, with
 * a ripple. Used from drawable files, where android:color is the fill, android:strokeColor an optional outline, and
 * android:colorForeground the color of what is on the button. With android:name it is part of a connected group.
 */
public class ButtonShape extends Drawable {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    private static final float PRESSED_OPACITY = 0.1f;
    /** Corners between the buttons of a connected group, in dp. */
    static final float INNER = 8, INNER_PRESSED = 4;
    private static final float INNER_LARGE = 12, INNER_LARGE_PRESSED = 8;
    /** The height from which a button is a large one, in dp. */
    private static final int LARGE = 76;

    /** The size of a corner between two buttons, which is 0 at rest and 1 while it is pressed, in dp. */
    static float inner(float height, float pressed) {
        float rest = height > LARGE ? INNER_LARGE : INNER, held = height > LARGE ? INNER_LARGE_PRESSED : INNER_PRESSED;
        return rest + (held - rest) * pressed;
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float[] radii = new float[8];
    private ColorStateList fill = ColorStateList.valueOf(Color.TRANSPARENT);
    private ColorStateList tint;
    private ColorStateList stroke;
    /** Zero if black or white, depending on the fill. */
    private int content;
    /** Set for the quieter kind of button, which can be the main one of its group. See ButtonStyler. */
    private int emphasizedColor, emphasizedContent;
    private boolean emphasized;
    private String part;
    private float dp = 1;
    private int alpha = 255;

    private boolean pressed, on;
    /** Set for the buttons of the player, which spring back when they are let go. */
    private boolean bouncy;
    /** Whether the shape is that of a pressed button, which lasts longer than a short tap, or on its way back from it. */
    private boolean held, popped;
    private boolean wasOn;
    private long since;
    private final Runnable letGo = this::letGo;
    /** The size of a small button compared to the one at rest. */
    private float size = 1;
    /** The corners on the outside and inside of a group, in pixels. They are the same for a button of its own. */
    private float outer = -1, inner = -1;
    private float hotX = Float.NaN, hotY = Float.NaN;
    /** How far the ripple has spread and how visible it is, from 0 to 1. */
    private float spread, glow;
    private ValueAnimator shapeAnimator, rippleAnimator;

    @Override
    public void inflate(Resources resources, XmlPullParser parser, AttributeSet attrs, Resources.Theme theme) {
        dp = resources.getDisplayMetrics().density;
        ColorStateList color = colors(resources, attrs, "color", theme);
        if (color != null) fill = color;
        stroke = colors(resources, attrs, "strokeColor", theme);
        content = color(resources, attrs, "colorForeground", theme);
        emphasizedColor = color(resources, attrs, "colorPrimary", theme);
        emphasizedContent = color(resources, attrs, "colorForegroundInverse", theme);
        part = attrs.getAttributeValue(ANDROID, "name");
        bouncy = part != null;
    }

    /** For backgrounds that the app makes by code. */
    static ButtonShape of(int color, float dp) {
        ButtonShape shape = new ButtonShape();
        shape.fill = ColorStateList.valueOf(color);
        shape.dp = dp;
        return shape;
    }

    void setBouncy() {
        bouncy = true;
    }

    /** Makes it a part of a connected group: "start", "middle" or "end", or null for a button of its own. */
    void join(String value) {
        if (java.util.Objects.equals(part, value)) return;
        part = value;
        outer = inner = -1;
    }

    float size() {
        return size;
    }

    private static ColorStateList colors(Resources resources, AttributeSet attrs, String name, Resources.Theme theme) {
        int id = attrs.getAttributeResourceValue(ANDROID, name, 0);
        return id == 0 ? null : resources.getColorStateList(id, theme);
    }

    private static int color(Resources resources, AttributeSet attrs, String name, Resources.Theme theme) {
        ColorStateList colors = colors(resources, attrs, name, theme);
        return colors == null ? 0 : colors.getDefaultColor();
    }

    boolean canEmphasize() {
        return emphasizedColor != 0;
    }

    void emphasize() {
        if (emphasized) return;
        emphasized = true;
        invalidateSelf();
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean isPressed = false, isOn = false;
        for (int s : state) {
            isPressed |= s == android.R.attr.state_pressed;
            isOn |= s == android.R.attr.state_checked || s == android.R.attr.state_selected;
        }
        boolean toggled = isOn != on;
        on = isOn;
        if (isPressed != pressed) {
            pressed = isPressed;
            ripple();
            if (bouncy) hold();
            else {
                held = pressed;
                morph(toggled ? Spring.FAST_SPATIAL : Spring.EFFECTS);
            }
        } else if (toggled && !(bouncy && held)) {
            popped = false;
            morph(Spring.FAST_SPATIAL);
        }
        invalidateSelf();
        return true;
    }

    private void hold() {
        unscheduleSelf(letGo);
        if (pressed) {
            since = SystemClock.uptimeMillis();
            wasOn = on;
            held = true;
            popped = false;
            morph(Spring.FAST_SPATIAL);
        } else if (animates()) {
            scheduleSelf(letGo, Math.max(SystemClock.uptimeMillis(), since + Spring.HOLD));
        } else {
            letGo();
        }
    }

    /** A button that was switched goes to its new shape. Others get rounder and larger for a moment, and come back. */
    private void letGo() {
        if (Spring.isHeld(shapeAnimator)) {
            scheduleSelf(letGo, SystemClock.uptimeMillis() + 8);
            return;
        }
        popped = !popped && held && on == wasOn && !on && animates();
        held = false;
        morph(Spring.FAST_SPATIAL);
        if (popped) scheduleSelf(letGo, SystemClock.uptimeMillis() + Spring.HOLD);
    }

    private boolean animates() {
        return isVisible() && getCallback() != null && M3E.animationsEnabled() && !getBounds().isEmpty();
    }

    private float height() {
        return Math.min(getBounds().width(), getBounds().height()) / dp;
    }

    private boolean alwaysRound;

    /** Stays a circle while it is on. */
    void setAlwaysRound() {
        alwaysRound = true;
    }

    private float targetOuter() {
        float height = height();
        if (part != null) return height / 2 * dp;
        return (held ? Corners.pressed(height) : on && !alwaysRound ? Corners.selected(height) : height / 2) * dp;
    }

    private float targetInner() {
        if (part == null) return targetOuter();
        boolean large = getBounds().height() > LARGE * dp;
        if (popped) return height() * 0.4f * dp;
        if (held) return (large ? INNER_LARGE_PRESSED : INNER_PRESSED) * dp;
        return (on ? height() / 2 : large ? INNER_LARGE : INNER) * dp;
    }

    private void morph(Spring spring) {
        if (shapeAnimator != null) shapeAnimator.cancel();
        if (!animates() || outer < 0) {
            outer = inner = -1;
            size = 1;
            return;
        }
        float fromSize = size, toSize = held ? 0.86f : popped ? 1.1f : 1;
        float fromOuter = outer, fromInner = inner, toOuter = targetOuter(), toInner = targetInner();
        shapeAnimator = animate(spring, spring.duration, value -> {
            outer = fromOuter + (toOuter - fromOuter) * value;
            inner = fromInner + (toInner - fromInner) * value;
            size = fromSize + (toSize - fromSize) * value;
        });
    }

    private void ripple() {
        if (rippleAnimator != null) rippleAnimator.cancel();
        if (!animates()) {
            spread = 1;
            glow = pressed ? 1 : 0;
            return;
        }
        if (pressed) {
            spread = glow = 0;
            rippleAnimator = animate(null, 225, value -> {
                spread = value;
                glow = Math.min(1, value * 3);
            });
        } else {
            // A short tap still shows the whole ripple before it fades.
            float from = spread;
            rippleAnimator = animate(null, 300, value -> {
                spread = from + (1 - from) * Math.min(1, value * 2);
                glow = 1 - Math.max(0, value * 2 - 1);
            });
        }
    }

    private interface Step {
        void to(float value);
    }

    private ValueAnimator animate(TimeInterpolator interpolator, int duration, Step step) {
        ValueAnimator animator = ValueAnimator.ofFloat(0, 1);
        animator.setDuration(duration);
        if (interpolator != null) animator.setInterpolator(interpolator);
        animator.addUpdateListener(a -> {
            step.to((float) a.getAnimatedValue());
            invalidateSelf();
        });
        animator.start();
        return animator;
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        if (shapeAnimator == null || !shapeAnimator.isRunning()) outer = inner = -1;
    }

    @Override
    public void setHotspot(float x, float y) {
        hotX = x;
        hotY = y;
    }

    /** Whether the text is read from right to left. Not every view has told its background. */
    private boolean isMirrored() {
        Callback owner = getCallback();
        return (owner instanceof View ? ((View) owner).getLayoutDirection() : getLayoutDirection()) == View.LAYOUT_DIRECTION_RTL;
    }

    private void updateShape(float inset) {
        if (outer < 0) {
            outer = targetOuter();
            inner = targetInner();
        }
        Rect bounds = getBounds();
        float limit = Math.min(bounds.width(), bounds.height()) / 2f;
        float out = Math.max(0, Math.min(limit, outer) - inset), in = Math.max(0, Math.min(limit, inner) - inset);
        boolean rtl = isMirrored();
        float left = part == null || part.equals(rtl ? "end" : "start") ? out : in;
        float right = part == null || part.equals(rtl ? "start" : "end") ? out : in;
        radii[0] = radii[1] = radii[6] = radii[7] = left;
        radii[2] = radii[3] = radii[4] = radii[5] = right;
        path.rewind();
        path.addRoundRect(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset, radii,
                Path.Direction.CW);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        ColorStateList colors = tint != null ? tint : fill;
        int color = emphasized ? emphasizedColor : colors.getColorForState(getState(), colors.getDefaultColor());
        updateShape(0);
        paint.setStyle(Paint.Style.FILL);
        setColor(color, 1);
        if (Color.alpha(color) > 0) canvas.drawPath(path, paint);
        if (glow > 0) {
            int on = emphasized ? emphasizedContent : content;
            if (on == 0) on = Color.luminance(color) > 0.4f ? Color.BLACK : Color.WHITE;
            setColor(on, PRESSED_OPACITY * glow);
            float x = Float.isNaN(hotX) ? bounds.exactCenterX() : Math.max(bounds.left, Math.min(bounds.right, hotX));
            float y = Float.isNaN(hotY) ? bounds.exactCenterY() : Math.max(bounds.top, Math.min(bounds.bottom, hotY));
            int save = canvas.save();
            canvas.clipPath(path);
            canvas.drawCircle(x, y, (float) Math.hypot(bounds.width(), bounds.height()) * (0.2f + 0.8f * spread), paint);
            canvas.restoreToCount(save);
        }
        if (stroke != null) {
            updateShape(dp / 2);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp);
            setColor(stroke.getColorForState(getState(), stroke.getDefaultColor()), 1);
            canvas.drawPath(path, paint);
        }
    }

    private void setColor(int color, float strength) {
        paint.setColor(color);
        paint.setAlpha(Math.round(Color.alpha(color) * strength * alpha / 255));
    }

    @Override
    public void getOutline(Outline outline) {
        if (part == null && outer >= 0) outline.setRoundRect(getBounds(), Math.min(outer, Math.min(getBounds().width(), getBounds().height()) / 2f));
        else outline.setRect(getBounds());
        outline.setAlpha(0);
    }

    @Override
    public void setTintList(ColorStateList value) {
        tint = value;
        invalidateSelf();
    }

    @Override
    public void setAlpha(int value) {
        alpha = value;
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return alpha;
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        paint.setColorFilter(filter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
