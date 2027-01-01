package app.m3e.extension;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Resources;
import android.util.Log;

/** Exchanges single colors in the fixed color table of the app's Jetpack Compose screens. */
@SuppressWarnings("unused")
public final class ComposeColors {
    private ComposeColors() {
    }

    /** Takes and returns a Compose color, which keeps ordinary ARGB colors in the upper half of a long. */
    public static long replace(long color) {
        if ((color & 0x3F) != 0) return color;
        int argb = (int) (color >>> 32), alpha = argb >>> 24;
        // Only the see-through version of these two is the background of the round buttons on top of pages.
        boolean button = alpha > 0x60 && alpha < 0xFE;
        switch (argb & 0xFFFFFF) {
            case 0xF5F5F7:
                return button ? system(android.R.color.system_accent2_100, color) : color;
            case 0x262628:
                return button ? system(android.R.color.system_accent2_700, color) : color;
            case 0x0088FF:
                return system(android.R.color.system_accent1_600, color);
            case 0x0091FF:
                return system(android.R.color.system_accent1_200, color);
            default:
                return color;
        }
    }

    /** The color behind everything on a page. The app has one for light and one for dark mode. */
    public static long page(long color) {
        return isGray(color) ? system(isDark(color) ? android.R.color.system_neutral1_900 : android.R.color.system_neutral1_10, color) : color;
    }

    /** The color of what lies on top of a page, such as a bottom sheet. */
    public static long layer(long color) {
        return isGray(color) ? system(isDark(color) ? android.R.color.system_neutral1_800 : android.R.color.system_neutral1_50, color) : color;
    }

    public static long none(long color) {
        return 0;
    }

    /** Text that can be tapped. */
    public static long accent() {
        return M3E.composeColor("m3e_primary");
    }

    /** Whether it is an ordinary, opaque color without a hue, so one that Apple chose. */
    private static boolean isGray(long color) {
        int argb = (int) (color >>> 32), red = argb >> 16 & 0xFF, blue = argb & 0xFF;
        return (color & 0x3F) == 0 && argb >>> 24 == 0xFF && Math.abs(red - blue) < 12;
    }

    private static boolean isDark(long color) {
        return (color >>> 40 & 0xFF) < 0x80;
    }

    private static long system(int id, long fallback) {
        try {
            return (long) resources().getColor(id, null) << 32;
        } catch (Resources.NotFoundException e) {
            Log.w("AM M3E", "No wallpaper colors", e);
            return fallback;
        }
    }

    /** The table can be made before any screen is. */
    @SuppressLint({"PrivateApi", "DiscouragedPrivateApi"})
    private static Resources resources() {
        Context context = M3E.context;
        if (context == null) {
            try {
                context = (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            } catch (ReflectiveOperationException e) {
                Log.w("AM M3E", "No app context", e);
            }
        }
        return context == null ? Resources.getSystem() : context.getResources();
    }
}
