package app.m3e.extension;

import android.graphics.Paint;
import android.util.Log;

/**
 * The circle behind the picture of a round button that has none. The patch makes this a Kotlin function, which Jetpack Compose calls
 * to draw. The place of such a button is larger than what can be seen of it, so the circle is in the middle.
 */
@SuppressWarnings("unused")
public final class ButtonCircle {
    private static final int RADIUS = 20;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public static Object create() {
        return new ButtonCircle();
    }

    public Object invoke(Object scope) {
        try {
            long size = ComposeDraw.size(scope);
            paint.setColor(M3E.color("m3e_secondary_container"));
            ComposeDraw.canvas(scope).drawCircle(
                    Float.intBitsToFloat((int) (size >> 32)) / 2, Float.intBitsToFloat((int) size) / 2, RADIUS * M3E.density(), paint);
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not draw the circle of a button", e);
        }
        return null;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ButtonCircle;
    }

    @Override
    public int hashCode() {
        return 1;
    }
}
