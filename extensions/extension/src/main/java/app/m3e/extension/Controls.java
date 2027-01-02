package app.m3e.extension;

import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;
import android.widget.SeekBar;

/** Controls of the app that draw themselves by code. */
@SuppressWarnings("unused")
public final class Controls {
    private Controls() {
    }

    /** Called when one of the app's own sliders is made, which has a round thumb on a thin line. */
    public static void slider(SeekBar bar) {
        try {
            Resources resources = bar.getResources();
            String app = bar.getContext().getPackageName();
            Drawable track = bar.getContext().getDrawable(resources.getIdentifier("m3e_slider", "drawable", app));
            Drawable thumb = bar.getContext().getDrawable(resources.getIdentifier("m3e_slider_thumb", "drawable", app));
            bar.setSplitTrack(false);
            bar.setProgressTintList(null);
            bar.setThumbTintList(null);
            bar.setProgressDrawable(track);
            bar.setThumb(thumb);
            bar.setThumbOffset(thumb.getIntrinsicWidth() / 2);
            bar.setMaxHeight(thumb.getIntrinsicHeight());
            bar.setMinHeight(thumb.getIntrinsicHeight());
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not change a slider", e);
        }
    }

    /** The space at the sides of a page, for one that had a bit less than the others. */
    public static float sideF(Resources resources, int id) {
        return Math.max(resources.getDimension(id), 20 * resources.getDisplayMetrics().density);
    }

    public static int sideI(Resources resources, int id) {
        return Math.round(sideF(resources, id));
    }

    /** The number of one of our icons, for code that gives the app a number. */
    public static int icon(String name) {
        return M3E.resources().getIdentifier(name, "drawable", M3E.app());
    }

    /** The space between both parts of a round progress indicator, in dp. */
    private static final float GAP = 4;
    private static final Paint REST = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Called in place of the function that draws the arc of a download: with round ends and the rest of the circle. */
    public static void arc(Canvas canvas, RectF circle, float from, float sweep, boolean center, Paint paint) {
        float density = M3E.density(), thick = paint.getStrokeWidth(), across = Math.min(circle.width(), circle.height());
        float gap = across <= 0 ? 0 : (float) Math.toDegrees((GAP * density + thick) / (across / 2));
        // Small circles have no room for so much space.
        gap = Math.min(gap, 30);
        paint.setStrokeCap(Paint.Cap.ROUND);
        REST.setStyle(Paint.Style.STROKE);
        REST.setStrokeCap(Paint.Cap.ROUND);
        REST.setStrokeWidth(thick);
        REST.setColor(paint.getColor() & 0x00FFFFFF | 0x33000000);
        float rest = sweep <= 0 ? 360 : 360 - sweep - 2 * gap;
        if (rest > 0) canvas.drawArc(circle, sweep <= 0 ? from : from + sweep + gap, rest, center, REST);
        if (sweep > 0) canvas.drawArc(circle, from, sweep, center, paint);
    }
}
