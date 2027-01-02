package app.m3e.extension;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

/**
 * What comes down when a list is pulled at its top: the loading indicator of Material 3 Expressive in a circle. It turns
 * with the finger, and changes its shape once the list is loading. The drawable of Android stays in charge, but unseen.
 */
@SuppressWarnings("unused")
public final class RefreshShape extends Drawable implements Drawable.Callback {
    /** The circle is 40dp wide, and the shape as large as in Google's library compared to it. */
    private static final float SHAPE = 0.95f;

    private final Drawable old;
    private final View circle;
    private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG), front = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private long start;

    private RefreshShape(Drawable old, View circle) {
        this.old = old;
        this.circle = circle;
        back.setColor(color(circle, "m3e_primary_container"));
        front.setColor(color(circle, "m3e_on_primary_container"));
    }

    private static int color(View view, String name) {
        int id = view.getResources().getIdentifier(name, "color", view.getContext().getPackageName());
        return id == 0 ? 0xFF888888 : view.getContext().getColor(id);
    }

    /** Called when a list that can be pulled is made. */
    public static void replace(ViewGroup layout) {
        try {
            for (int i = 0; i < layout.getChildCount(); i++) {
                View child = layout.getChildAt(i);
                if (!(child instanceof ImageView) || ((ImageView) child).getDrawable() == null) continue;
                Drawable old = ((ImageView) child).getDrawable();
                if (!(old instanceof Animatable) || old instanceof RefreshShape) continue;
                RefreshShape shape = new RefreshShape(old, child);
                ((ImageView) child).setImageDrawable(shape);
                old.setCallback(shape);
            }
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not change the refresh circle", e);
        }
    }

    @Override
    public void draw(Canvas canvas) {
        boolean running = ((Animatable) old).isRunning();
        if (running && start == 0) start = SystemClock.uptimeMillis();
        if (!running) start = 0;
        Rect bounds = getBounds();
        float x = circle.getWidth() / 2f - circle.getPaddingLeft(), y = circle.getHeight() / 2f - circle.getPaddingTop();
        canvas.drawCircle(x, y, Math.min(circle.getWidth(), circle.getHeight()) / 2f, back);
        float size = Math.min(circle.getWidth(), circle.getHeight()) * SHAPE;
        if (running) {
            LoadingShape.draw(canvas, x, y, size, SystemClock.uptimeMillis() - start, path, front);
            invalidateSelf();
        } else {
            // It starts right above the list, and loads once it is 64dp below its top.
            float way = 64 * circle.getResources().getDisplayMetrics().density + circle.getHeight();
            LoadingShape.pulled(canvas, x, y, size, (circle.getTop() + circle.getHeight()) / way, path, front);
        }
    }

    @Override
    public int getIntrinsicWidth() {
        return old.getIntrinsicWidth();
    }

    @Override
    public int getIntrinsicHeight() {
        return old.getIntrinsicHeight();
    }

    @Override
    public void invalidateDrawable(Drawable who) {
        invalidateSelf();
    }

    @Override
    public void scheduleDrawable(Drawable who, Runnable what, long when) {
        scheduleSelf(what, when);
    }

    @Override
    public void unscheduleDrawable(Drawable who, Runnable what) {
        unscheduleSelf(what);
    }

    @Override
    public void setAlpha(int alpha) {
        back.setAlpha(alpha);
        front.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
