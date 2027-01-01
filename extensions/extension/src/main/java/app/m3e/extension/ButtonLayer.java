package app.m3e.extension;

/** Cuts a button to its current shape. The patch adds the method that Compose calls, because the names are obfuscated. */
public final class ButtonLayer {
    public final Object shape;

    public ButtonLayer(Object shape) {
        this.shape = shape;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ButtonLayer && ((ButtonLayer) other).shape.equals(shape);
    }

    @Override
    public int hashCode() {
        return shape.hashCode();
    }
}
