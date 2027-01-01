package app.m3e.extension;

import java.util.HashMap;
import java.util.Map;

/**
 * The app draws many round buttons by hand. Each function that does so has a number, under which it finds the shape and
 * touch source of the button that it is drawing. Compose only does this on the main thread, one button after another.
 */
@SuppressWarnings("unused")
public final class RoundButtons {
    private static final Map<Integer, Object[]> CURRENT = new HashMap<>();
    /** The touch source of a button whose touches are handled by another function that it calls. */
    private static Object handedOver;

    private static int playIcon, ownPlayIcon;

    private RoundButtons() {
    }

    /** The play icon of artists includes a circle. In a button with a shape of its own, one without it is used. */
    public static int icon(int id) {
        if (id == playIcon) return ownPlayIcon;
        android.content.res.Resources resources = M3E.resources();
        if (playIcon != 0 || resources == null) return id;
        playIcon = resources.getIdentifier("artist_headerbutton_play", "drawable", M3E.app());
        ownPlayIcon = resources.getIdentifier("m3e_artist_play", "drawable", M3E.app());
        if (ownPlayIcon == 0) ownPlayIcon = playIcon;
        return id == playIcon ? ownPlayIcon : id;
    }

    /** Returns the touch source to use, for the one that Compose keeps for this button. */
    public static Object start(Object own, boolean handsOver, boolean takesOver) {
        if (takesOver && handedOver != null) {
            // Kept, because later this function can be drawn again without the one that called it.
            ((PressSource) own).partner = handedOver;
            handedOver = null;
        }
        Object partner = ((PressSource) own).partner;
        Object source = partner == null ? own : partner;
        if (handsOver) handedOver = source;
        return source;
    }

    public static void set(int number, Object shape, Object source) {
        CURRENT.put(number, new Object[] {shape, source});
    }

    static PressSource source(int number) {
        return (PressSource) CURRENT.get(number)[1];
    }

    /** For a button whose corners are not all the same. */
    public static void setShape(int number, Object shape) {
        CURRENT.get(number)[0] = shape;
    }

    public static Object shape(int number) {
        return CURRENT.get(number)[0];
    }

    /** The app can have a touch source of its own, which then still gets all touches. */
    public static Object source(int number, Object original) {
        PressSource source = (PressSource) CURRENT.get(number)[1];
        if (original != null && original != source) source.also(original);
        return source;
    }
}
