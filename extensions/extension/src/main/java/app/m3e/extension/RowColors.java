package app.m3e.extension;

/** Row colors for pages that take their colors from a cover: a light veil of the text color fits all of them. */
@SuppressWarnings("unused")
public final class RowColors {
    private RowColors() {
    }

    static int veil(int textColor, boolean playing) {
        return textColor & 0x00FFFFFF | (playing ? 0x2A : 0x12) << 24;
    }

    /**
     * The same for Jetpack Compose, mixed into the color that the app gives the row, which can be a selection. Compose
     * keeps ordinary colors in the upper half of a long, and marks others in the lowest bits.
     */
    public static long mix(long row, long text, boolean playing) {
        if ((row & 0x3F) != 0 || (text & 0x3F) != 0) return row;
        int below = (int) (row >>> 32), above = (int) (text >>> 32);
        // Solid lines as light as this are on a white page, where a veil of their color could not be seen.
        boolean white = above >>> 24 == 0xFF && android.graphics.Color.luminance(above) > 0.6f;
        if (white) above = 0xFF000000;
        // Stronger than the veil, because the text color here is the muted one of the divider lines.
        float top = white ? (playing ? 0.14f : 0.06f) : playing ? 0.45f : 0.18f, bottom = (below >>> 24) / 255f * (1 - top), alpha = top + bottom;
        int result = Math.round(alpha * 255) << 24;
        for (int shift = 0; shift <= 16; shift += 8) {
            float channel = ((above >> shift & 0xFF) * top + (below >> shift & 0xFF) * bottom) / alpha;
            result |= Math.round(channel) << shift;
        }
        return (long) result << 32;
    }
}
