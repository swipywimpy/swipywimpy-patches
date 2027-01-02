package app.m3e.extension;

import android.graphics.Color;

/** Gives Compose buttons the color roles of Material buttons. Colors are ARGB in the upper half of a long. */
@SuppressWarnings("unused")
public final class ButtonColors {
    private ButtonColors() {
    }

    private static boolean isFilled(long container) {
        return container != 0 && container == M3E.composeColor("m3e_primary");
    }

    /** The app's quiet buttons are see-through gray. White and black ones are for pages with artwork, and stay. */
    private static boolean isGray(long container) {
        if ((container & 0x3F) != 0) return false;
        int color = (int) (container >>> 32), alpha = Color.alpha(color), rgb = color & 0xFFFFFF;
        int max = Math.max(Color.red(color), Math.max(Color.green(color), Color.blue(color)));
        int min = Math.min(Color.red(color), Math.min(Color.green(color), Color.blue(color)));
        return alpha > 0x08 && alpha < 0x70 && rgb != 0 && rgb != 0xFFFFFF && max - min < 0x18;
    }

    /** The label of a button to follow someone. It is filled at first, and outlined afterwards. */
    public static int follow(Enum<?> status) {
        String name = status == null ? "" : status.name();
        return M3E.color(name.equals("PROFILE_FOLLOWING") ? "m3e_primary"
                : name.equals("PROFILE_FOLLOW_REQUESTED") ? "m3e_on_surface_variant" : "m3e_on_primary");
    }

    public static long container(long container) {
        return isGray(container) ? M3E.composeColor("m3e_secondary_container") : container;
    }

    public static long content(long container, long content) {
        return container != 0 && container == M3E.composeColor("m3e_error") ? M3E.composeColor("m3e_on_error")
                : isFilled(container) ? M3E.composeColor("m3e_on_primary")
                : isGray(container) ? M3E.composeColor("m3e_on_secondary_container") : content;
    }

    public static long disabledContainer(long container, long disabled) {
        return isFilled(container) || isGray(container) ? fade(M3E.color("m3e_on_surface"), 0.1f) : disabled;
    }

    public static long disabledContent(long container, long disabled) {
        return isFilled(container) || isGray(container) ? fade(M3E.color("m3e_on_surface_variant"), 0.38f) : disabled;
    }

    /** Some labels are always white, which cannot be read on the light colors that buttons have in dark mode. */
    public static long text(long color, long inherited) {
        if (color == inherited || (color & 0x3F) != 0 || inherited == 0) return color;
        boolean onButton = inherited == M3E.composeColor("m3e_on_primary") && (int) (inherited >>> 32) != Color.WHITE
                || inherited == M3E.composeColor("m3e_on_secondary_container");
        return onButton ? inherited : color;
    }

    /** Colors of a filter chip, in the order of Google's class: off, disabled, on. */
    public static long chip(int index) {
        switch (index) {
            case 0: case 4:
                return 0;
            case 1: case 2: case 3:
                return M3E.composeColor("m3e_on_surface_variant");
            case 5: case 6: case 7:
                return fade(M3E.color("m3e_on_surface"), 0.38f);
            case 8:
                return M3E.composeColor("m3e_secondary_container");
            case 9:
                return fade(M3E.color("m3e_on_surface"), 0.12f);
            default:
                return M3E.composeColor("m3e_on_secondary_container");
        }
    }

    /** The same for chips that stand together as a group of buttons, like the months on the Replay page. */
    public static long groupChip(int index) {
        switch (index) {
            case 0:
                return M3E.composeColor("m3e_secondary_container");
            case 1: case 2: case 3:
                return M3E.composeColor("m3e_on_secondary_container");
            case 8:
                return M3E.composeColor("m3e_primary");
            case 10: case 11: case 12:
                return M3E.composeColor("m3e_on_primary");
            case 4:
                return fade(M3E.color("m3e_on_surface"), 0.12f);
            default:
                return chip(index);
        }
    }

    /** For a filled button. */
    public static long primary() {
        return M3E.composeColor("m3e_primary");
    }

    /** For what is on a filled button, where the app always uses white. */
    public static long onPrimary() {
        return M3E.composeColor("m3e_on_primary");
    }

    private static long fade(int color, float opacity) {
        return (long) (color & 0xFFFFFF | Math.round(255 * opacity) << 24) << 32;
    }
}
