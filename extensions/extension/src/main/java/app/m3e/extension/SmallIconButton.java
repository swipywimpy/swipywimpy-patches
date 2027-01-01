package app.m3e.extension;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

/**
 * A small icon button on the artwork colors of the player: 32 or 40 dp wide, depending on its icon. Favorite and more are
 * a connected group: the pressed one grows, and the other one makes room for it.
 */
public class SmallIconButton extends ImageView {
    private static final int OFF = 0x2EFFFFFF;
    /** The size of a button in the group, the space between them, and how much a pressed one grows, in dp. */
    private static final float WIDTH = 40, HEIGHT = 36, GAP = 3, GROWTH = 4;

    private final float density = getResources().getDisplayMetrics().density;
    private ButtonShape container;
    private ColorStateList iconTint;
    /** Whether it is the first or the last one of the group, and the other one. */
    private boolean first, last;
    private SmallIconButton other;

    public SmallIconButton(Context context, AttributeSet attrs) {
        super(context, attrs);
        iconTint = getImageTintList();
        container = ButtonShape.of(OFF, density);
        container.setBouncy();
        container.setCallback(this);
        // Like the button to sing, which is across from it.
        if (getId() == id("translations_button")) container.setAlwaysRound();
        first = getId() == id("list_favorite_icon");
        last = getId() == id("list_left_icon");
        M3E.register(this);
        update();
    }

    private int id(String name) {
        return getResources().getIdentifier(name, "id", getContext().getPackageName());
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!(first || last) || !(getParent() instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) getParent();
        // A pressed button grows into the area of the other one.
        parent.setClipChildren(false);
        View view = parent.findViewById(id(first ? "list_left_icon" : "list_favorite_icon"));
        other = view instanceof SmallIconButton ? (SmallIconButton) view : null;
    }

    @Override
    public void invalidateDrawable(Drawable drawable) {
        super.invalidateDrawable(drawable);
        if (drawable != container) return;
        invalidate();
        if (other != null) other.invalidate();
    }

    /** From 0 to 1 while it is pressed, and slightly below 0 when it springs back. */
    private float growth() {
        return (1 - container.size()) / 0.14f;
    }

    private float middle() {
        return (getPaddingLeft() + getWidth() - getPaddingRight()) / 2f;
    }

    private void drawJoined(Canvas canvas) {
        boolean joined = other != null && other.getVisibility() == VISIBLE;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        container.setLayoutDirection(getLayoutDirection());
        container.join(!joined ? null : first ? "start" : "end");
        float middle = middle(), x = middle;
        // The app changes the padding of the last one, so the first one goes by its place.
        if (joined && first) x = other.getLeft() + other.middle() - getLeft() + (rtl ? 1 : -1) * (WIDTH + GAP) * density;
        float y = (getPaddingTop() + getHeight() - getPaddingBottom()) / 2f;
        float left = x - WIDTH / 2 * density, right = x + WIDTH / 2 * density;
        // Only the edge between the two moves.
        float change = joined ? (growth() - other.growth()) * GROWTH * density : 0;
        boolean otherIsRight = first != rtl;
        if (otherIsRight) right += change;
        else left -= change;
        container.setBounds(Math.round(left), Math.round(y - HEIGHT / 2 * density), Math.round(right),
                Math.round(y + HEIGHT / 2 * density));
        container.draw(canvas);
        int save = canvas.save();
        canvas.translate(x - middle + (otherIsRight ? change / 2 : -change / 2), 0);
        super.onDraw(canvas);
        canvas.restoreToCount(save);
    }

    private boolean isOn() {
        // Some change their icon when they are on, and some have it as a state.
        return getDrawable() instanceof OnIcon || isSelected();
    }

    void update() {
        // The super constructor gets here too.
        if (container == null) return;
        Palette palette = M3E.palette;
        container.setTintList(isOn() ? ColorStateList.valueOf(palette.primary) : null);
        super.setImageTintList(isOn() ? ColorStateList.valueOf(palette.onPrimary) : iconTint);
        updateState();
    }

    @Override
    public void setImageTintList(ColorStateList tint) {
        iconTint = tint;
        update();
    }

    @Override
    public void setImageDrawable(Drawable drawable) {
        super.setImageDrawable(drawable);
        update();
    }

    @Override
    public void setImageResource(int id) {
        super.setImageResource(id);
        update();
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        update();
    }

    private void updateState() {
        int[] state = getDrawableState();
        if (isOn()) {
            state = java.util.Arrays.copyOf(state, state.length + 1);
            state[state.length - 1] = android.R.attr.state_checked;
        }
        container.setState(state);
    }

    @Override
    protected boolean verifyDrawable(Drawable drawable) {
        return drawable == container || super.verifyDrawable(drawable);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (first || last) {
            drawJoined(canvas);
            return;
        }
        // Around the icon, which is not in the middle of the area that takes touches.
        Drawable icon = getDrawable();
        int size = Math.round((icon != null && icon.getIntrinsicWidth() > 30 * density ? 40 : 32) * density);
        int x = (getPaddingLeft() + getWidth() - getPaddingRight() - size) / 2;
        int y = (getPaddingTop() + getHeight() - getPaddingBottom() - size) / 2;
        container.setBounds(x, y, x + size, y + size);
        int save = canvas.save();
        canvas.scale(container.size(), container.size(), x + size / 2f, y + size / 2f);
        container.draw(canvas);
        super.onDraw(canvas);
        canvas.restoreToCount(save);
    }
}
