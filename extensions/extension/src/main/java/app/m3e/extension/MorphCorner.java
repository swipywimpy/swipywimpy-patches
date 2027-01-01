package app.m3e.extension;

/** A corner of a Compose button, between fully round and pressed. The patch gives it the interface for corner sizes. */
public final class MorphCorner {
    /** 0 is round, 1 is pressed. */
    private final float progress;
    /** Whether it is between two buttons of a connected group. */
    private final boolean inner;
    private static MorphCorner last = new MorphCorner(0);

    public MorphCorner(float progress) {
        this(progress, false);
        last = this;
    }

    private MorphCorner(float progress, boolean inner) {
        this.progress = progress;
        this.inner = inner;
    }

    /** The one that was made last, for the button that is being drawn. */
    static MorphCorner last() {
        return last;
    }

    float progress() {
        return progress;
    }

    static MorphCorner round() {
        return new MorphCorner(0, false);
    }

    MorphCorner inner() {
        return new MorphCorner(progress, true);
    }

    /** Takes a size, which is two floats in one, and returns pixels. */
    public float corner(long size) {
        float height = Math.min(Float.intBitsToFloat((int) (size >> 32)), Float.intBitsToFloat((int) size));
        float density = M3E.density();
        if (inner) return ButtonShape.inner(height / density, progress) * density;
        float pressed = Corners.pressed(height / density) * density;
        return height / 2 + (pressed - height / 2) * progress;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof MorphCorner && ((MorphCorner) other).progress == progress && ((MorphCorner) other).inner == inner;
    }

    @Override
    public int hashCode() {
        return Float.hashCode(progress) + (inner ? 1 : 0);
    }
}
