package app.m3e.extension;

import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import org.xmlpull.v1.XmlPullParser;

/**
 * The background of a column of rows that is not a list of its own. Each row gets a card, and the corners between two cards are
 * smaller than the outer ones, as in RowBackground.
 */
@SuppressWarnings("unused")
public final class Segments extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float[] radii = new float[8];

    @Override
    public void inflate(Resources resources, XmlPullParser parser, AttributeSet attrs, Resources.Theme theme) {
        TypedArray values = theme == null ? resources.obtainAttributes(attrs, new int[] {android.R.attr.color})
                : theme.obtainStyledAttributes(attrs, new int[] {android.R.attr.color}, 0, 0);
        paint.setColor(values.getColor(0, 0));
        values.recycle();
    }

    @Override
    public void draw(Canvas canvas) {
        if (!(getCallback() instanceof ViewGroup)) return;
        ViewGroup rows = (ViewGroup) getCallback();
        Rect bounds = getBounds();
        float dp = rows.getResources().getDisplayMetrics().density, gap = RowBackground.HALF_GAP * dp;
        int first = -1, last = -1;
        for (int i = 0; i < rows.getChildCount(); i++) {
            if (!isShown(rows.getChildAt(i))) continue;
            if (first == -1) first = i;
            last = i;
        }
        for (int i = first; i >= 0 && i <= last; i++) {
            View row = rows.getChildAt(i);
            if (!isShown(row)) continue;
            for (int corner = 0; corner < 8; corner++) radii[corner] = (corner < 4 ? i == first : i == last) ? RowBackground.OUTER_CORNER * dp : RowBackground.INNER_CORNER * dp;
            path.rewind();
            path.addRoundRect(bounds.left, row.getTop() + (i == first ? 0 : gap), bounds.right, row.getBottom() - (i == last ? 0 : gap), radii, Path.Direction.CW);
            canvas.drawPath(path, paint);
        }
    }

    private static boolean isShown(View row) {
        return row.getVisibility() == View.VISIBLE && row.getHeight() > 0;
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
