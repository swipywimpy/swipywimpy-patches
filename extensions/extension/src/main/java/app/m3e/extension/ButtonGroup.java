package app.m3e.extension;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** A row of buttons, where the pressed one grows and its neighbors make room for it. */
public class ButtonGroup extends LinearLayout implements ViewTreeObserver.OnPreDrawListener {
    private final Squeeze squeeze = new Squeeze(getResources().getDisplayMetrics().density, this::requestLayout);

    private final Map<View, ToggleStyler> shapes = new WeakHashMap<>();
    private final Path path = new Path();
    private final float[] radii = new float[8];

    public ButtonGroup(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public void childDrawableStateChanged(View child) {
        super.childDrawableStateChanged(child);
        // The super constructor can get here before the field is set.
        if (squeeze != null) squeeze.check(buttons());
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        super.onDetachedFromWindow();
    }

    /** After a short tap, the button is let go later than its state changes. */
    @Override
    public boolean onPreDraw() {
        squeeze.check(buttons());
        return true;
    }

    /** Buttons that are connected, whose shapes are drawn here. */
    void join(View button, ToggleStyler shape) {
        shapes.put(button, shape);
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long time) {
        ToggleStyler shape = shapes.get(child);
        if (shape == null) return super.drawChild(canvas, child, time);
        View[] buttons = buttons();
        float outer = child.getHeight() / 2f, inner = Math.min(outer, shape.inner());
        float left = child == buttons[0] ? outer : inner, right = child == buttons[buttons.length - 1] ? outer : inner;
        radii[0] = radii[1] = radii[6] = radii[7] = left;
        radii[2] = radii[3] = radii[4] = radii[5] = right;
        path.rewind();
        path.addRoundRect(child.getLeft(), child.getTop(), child.getRight(), child.getBottom(), radii, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(path);
        boolean more = super.drawChild(canvas, child, time);
        canvas.restoreToCount(save);
        return more;
    }

    private View[] buttons() {
        List<View> buttons = new ArrayList<>();
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == VISIBLE && (child.isClickable() || shapes.containsKey(child))) buttons.add(child);
        }
        buttons.sort((a, b) -> a.getLeft() - b.getLeft());
        return buttons.toArray(new View[0]);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (!squeeze.isActive()) return;
        View[] buttons = buttons();
        int[] left = new int[buttons.length], right = new int[buttons.length];
        for (int i = 0; i < buttons.length; i++) {
            left[i] = buttons[i].getLeft();
            right[i] = buttons[i].getRight();
        }
        squeeze.apply(left, right);
        for (int i = 0; i < buttons.length; i++) {
            View button = buttons[i];
            if (left[i] == button.getLeft() && right[i] == button.getRight()) continue;
            button.measure(MeasureSpec.makeMeasureSpec(right[i] - left[i], MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(button.getHeight(), MeasureSpec.EXACTLY));
            button.layout(left[i], button.getTop(), right[i], button.getBottom());
        }
    }
}
