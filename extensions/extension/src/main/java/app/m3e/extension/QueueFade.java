package app.m3e.extension;

import android.content.Context;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

/** Holds the list of the queue, and fades out the songs that scroll away under its heading. The app does the same at the bottom. */
public class QueueFade extends FrameLayout implements ViewTreeObserver.OnPreDrawListener {
    /** In dp. */
    private static final float LENGTH = 24;
    private final Paint paint = new Paint();
    private int length, shaded;

    public QueueFade(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setBlendMode(BlendMode.DST_IN);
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

    @Override
    public boolean onPreDraw() {
        int now = isShown() ? measure() : 0;
        if (now != length) {
            length = now;
            invalidate();
        }
        return true;
    }

    /** As much as is hidden. A heading is never faded, because it meets the one above the list there. */
    private int measure() {
        if (getChildCount() == 0 || !(getChildAt(0) instanceof ViewGroup)) return 0;
        ViewGroup list = (ViewGroup) getChildAt(0);
        View top = null;
        int heading = list.getHeight();
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child.getBottom() <= 0 || child.getElevation() > 0) continue;
            if (!RowBackground.isRow(child)) heading = Math.min(heading, Math.max(0, child.getTop()));
            else if (top == null || child.getTop() < top.getTop()) top = child;
        }
        int full = Math.round(LENGTH * getResources().getDisplayMetrics().density);
        if (top == null || top.getTop() > 0) return 0;
        int hidden = QueueHeading.isFirst(top) ? -top.getTop() : full;
        return Math.min(full, Math.min(hidden, heading));
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (length <= 0) {
            super.dispatchDraw(canvas);
            return;
        }
        if (shaded != length) {
            shaded = length;
            paint.setShader(new LinearGradient(0, 0, 0, length, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP));
        }
        // Only the strip that fades needs a layer of its own.
        int all = canvas.save();
        canvas.clipRect(0, length, getWidth(), getHeight());
        super.dispatchDraw(canvas);
        canvas.restoreToCount(all);
        int strip = canvas.saveLayer(0, 0, getWidth(), length, null);
        super.dispatchDraw(canvas);
        canvas.drawRect(0, 0, getWidth(), length, paint);
        canvas.restoreToCount(strip);
    }
}
