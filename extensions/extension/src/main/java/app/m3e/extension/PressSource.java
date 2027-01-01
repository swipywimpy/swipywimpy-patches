package app.m3e.extension;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/**
 * Stands in for the object that a Compose button reports its touches to, and notes if it is pressed. The patch gives it
 * the interface of that object, because the names are obfuscated.
 */
public final class PressSource {
    private static final WeakHashMap<Object, WeakReference<PressSource>> ALL = new WeakHashMap<>();

    private Object source;
    /** Another one that stands in for this one. See RoundButtons. */
    Object partner;
    /** Where it is in a connected group. See ArtistPage. */
    int side;
    /** A Compose state, so that the button is drawn again when it changes. */
    private final Object pressed = ComposeState.create(false);
    private int count;
    /** The shape of something that is not a button that is pressed, but one that is chosen. See SearchTabs. */
    private float shape;

    private PressSource(Object source) {
        this.source = source;
    }

    /** Buttons are only made on the main thread. */
    public static Object of(Object source) {
        if (source == null || source instanceof PressSource) return source;
        // The button keeps this as long as it needs it.
        WeakReference<PressSource> reference = ALL.get(source);
        PressSource known = reference == null ? null : reference.get();
        if (known == null) {
            known = new PressSource(source);
            ALL.put(source, new WeakReference<>(known));
        }
        return known;
    }

    static PressSource still(float shape) {
        PressSource source = new PressSource(null);
        source.shape = shape;
        return source;
    }

    public static float target(Object source) {
        if (source instanceof PressSource && ((PressSource) source).shape != 0) return ((PressSource) source).shape;
        return source instanceof PressSource && Boolean.TRUE.equals(ComposeState.get(((PressSource) source).pressed)) ? 1 : 0;
    }

    void also(Object original) {
        source = original;
    }

    public Object source() {
        return source;
    }

    /** Called with each touch event before the real one gets it. */
    public void note(Object event) {
        int change = ComposeState.press(event);
        if (change == 0) return;
        count = Math.max(0, count + change);
        ComposeState.set(pressed, count > 0);
    }
}
