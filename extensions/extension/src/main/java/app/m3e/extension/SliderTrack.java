package app.m3e.extension;

import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

import org.xmlpull.v1.XmlPullParser;

/**
 * The track of a Material 3 Expressive slider, with the space around the handle and the dot at its end. Used as the
 * progress of Android's own slider, whose thumb is a thin handle. The sizes are Google's for a slider of extra small size.
 */
@SuppressWarnings("unused")
public class SliderTrack extends Drawable {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    /** In dp: the thickness, the space beside the handle with half of the handle, both corners, and the dot. */
    private static final float THICK = 16, SPACE = 8, OUTER = 8, INNER = 2, DOT = 4;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private float dp = 1;
    private int active = 0xFF888888, rest = 0x40888888;
    private boolean enabled = true;

    @Override
    public void inflate(Resources resources, XmlPullParser parser, AttributeSet attrs, Resources.Theme theme) {
        dp = resources.getDisplayMetrics().density;
        active = color(resources, attrs, "color", theme, active);
        rest = color(resources, attrs, "colorBackground", theme, rest);
    }

    private static int color(Resources resources, AttributeSet attrs, String name, Resources.Theme theme, int fallback) {
        int id = attrs.getAttributeResourceValue(ANDROID, name, 0);
        return id == 0 ? fallback : resources.getColor(id, theme);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        float middle = bounds.exactCenterY(), half = Math.min(THICK * dp, bounds.height()) / 2;
        float handle = bounds.left + bounds.width() * getLevel() / 10000f;
        bar(canvas, bounds.left, handle - SPACE * dp, middle, half, OUTER, INNER, active);
        bar(canvas, handle + SPACE * dp, bounds.right, middle, half, INNER, OUTER, rest);
        float dot = bounds.right - OUTER * dp;
        if (handle + SPACE * dp < dot - DOT * dp) {
            paint.setColor(shade(active));
            canvas.drawCircle(dot, middle, DOT / 2 * dp, paint);
        }
    }

    private void bar(Canvas canvas, float start, float end, float middle, float half, float left, float right, int color) {
        if (end - start < dp) return;
        float a = Math.min(left * dp, (end - start) / 2), b = Math.min(right * dp, (end - start) / 2);
        path.rewind();
        path.addRoundRect(start, middle - half, end, middle + half, new float[] {a, a, b, b, b, b, a, a}, Path.Direction.CW);
        paint.setColor(shade(color));
        canvas.drawPath(path, paint);
    }

    private int shade(int color) {
        return enabled ? color : color & 0x00FFFFFF | (color >>> 24) * 38 / 100 << 24;
    }

    @Override
    protected boolean onLevelChange(int level) {
        invalidateSelf();
        return true;
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean now = false;
        for (int value : state) now |= value == android.R.attr.state_enabled;
        boolean changed = now != enabled;
        enabled = now;
        if (changed) invalidateSelf();
        return changed;
    }

    @Override
    public int getIntrinsicHeight() {
        return Math.round(THICK * dp);
    }

    @Override
    public void setTintList(ColorStateList tint) {
        // The app gives some of them Apple's color.
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
