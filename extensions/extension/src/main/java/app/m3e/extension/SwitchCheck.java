package app.m3e.extension;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.Log;

/**
 * The check mark in the thumb of a Material switch that is on. It is drawn on the thumb itself, so it moves with it. The
 * patch makes this a Kotlin function, which Jetpack Compose calls to draw.
 */
@SuppressWarnings("unused")
public final class SwitchCheck {
    private static final float THUMB_OFF = 16, THUMB_ON = 24;

    private final boolean checked;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    public SwitchCheck(boolean checked) {
        this.checked = checked;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    public Object invoke(Object scope) {
        Context context = M3E.context;
        if (!checked || context == null) return null;
        try {
            float dp = context.getResources().getDisplayMetrics().density;
            long size = ComposeDraw.size(scope);
            float width = Float.intBitsToFloat((int) (size >> 32)), height = Float.intBitsToFloat((int) size);
            // The thumb grows when it is turned on, and the check mark appears along with that.
            float shown = Math.max(0, Math.min(1, (width / dp - THUMB_OFF) / (THUMB_ON - THUMB_OFF)));
            if (shown == 0) return null;
            float x = width / 2, y = height / 2;
            path.rewind();
            path.moveTo(x - 4.6f * dp, y + 0.3f * dp);
            path.lineTo(x - 1.5f * dp, y + 3.4f * dp);
            path.lineTo(x + 4.6f * dp, y - 3.1f * dp);
            paint.setStrokeWidth(1.8f * dp);
            paint.setColor((int) (SettingsLook.primary() >>> 32));
            paint.setAlpha(Math.round(shown * 255));
            ComposeDraw.canvas(scope).drawPath(path, paint);
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not draw a check mark", e);
        }
        return null;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SwitchCheck && ((SwitchCheck) other).checked == checked;
    }

    @Override
    public int hashCode() {
        return checked ? 1 : 0;
    }
}
