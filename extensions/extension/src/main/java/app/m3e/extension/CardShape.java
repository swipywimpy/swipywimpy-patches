package app.m3e.extension;

/**
 * The card around each section at the end of an album page. It begins further in than the section, whose rows are cut off
 * at its edges. The patch makes this a shape of Jetpack Compose.
 */
@SuppressWarnings("unused")
public final class CardShape {
    /** In dp, and how far the content of a section is moved in already. */
    private static final float SIDE = 20, INSET = 10, CORNER = 20;
    private static final CardShape SHAPE = new CardShape();

    private CardShape() {
    }

    public static CardShape get() {
        return SHAPE;
    }

    public float side() {
        return (SIDE - INSET) * M3E.density();
    }

    /** Takes a size, which is two floats in one. */
    public float right(long size) {
        return Float.intBitsToFloat((int) (size >> 32)) - side();
    }

    public float bottom(long size) {
        return Float.intBitsToFloat((int) size);
    }

    /** The two radii of a corner, in one value too. */
    public long corner() {
        long bits = Float.floatToRawIntBits(CORNER * M3E.density());
        return bits << 32 | bits;
    }
}
