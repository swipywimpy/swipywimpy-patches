package app.m3e.extension;

/**
 * The set of colors that Google's parts for Jetpack Compose get from the theme of the app. Apple made two sets out of its own
 * grays and left the rest as it was, which is purple. These are complete, and made from the wallpaper.
 */
@SuppressWarnings("unused")
public final class ComposeScheme {
    private static Object light, dark;
    private static int made;

    private ComposeScheme() {
    }

    /** The patch fills these two in. They make Google's own sets, whose colors then go through {@link ComposeColors#scheme}. */
    static Object light() {
        return null;
    }

    static Object dark() {
        return null;
    }

    /** What is behind the large button of a form. */
    public static long button(boolean enabled) {
        return M3E.composeColor(enabled ? "m3e_primary" : "m3e_disabled_container");
    }

    public static Object get(boolean night) {
        int wallpaper = ComposeColors.wallpaper();
        if (light == null || made != wallpaper) {
            light = light();
            dark = dark();
            made = wallpaper;
        }
        return night ? dark : light;
    }
}
