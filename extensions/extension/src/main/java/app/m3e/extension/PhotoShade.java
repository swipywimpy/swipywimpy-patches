package app.m3e.extension;

import android.graphics.Paint;
import android.util.Log;

/**
 * A shade over one's own picture, so that the text on top of it can be read on a bright one too. The patch makes this a Kotlin
 * function, which Jetpack Compose calls to draw.
 */
@SuppressWarnings("unused")
public final class PhotoShade {
    private static final int SHADE = 0x80000000;
    private static final long WHITE = 0xFFFFFFFFL << 32;

    private final Paint paint = new Paint();

    public static Object create() {
        return new PhotoShade();
    }

    /** The color of what is on top: of a picture, or of the plain circle that is there without one. */
    public static long text(Object photo) {
        return photo == null ? M3E.composeColor("m3e_on_secondary_container") : WHITE;
    }

    public Object invoke(Object scope) {
        ComposeDraw.content(scope);
        try {
            long size = ComposeDraw.size(scope);
            paint.setColor(SHADE);
            ComposeDraw.canvas(scope).drawRect(0, 0, Float.intBitsToFloat((int) (size >> 32)), Float.intBitsToFloat((int) size), paint);
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not draw the shade over a picture", e);
        }
        return null;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PhotoShade;
    }

    @Override
    public int hashCode() {
        return 1;
    }
}
