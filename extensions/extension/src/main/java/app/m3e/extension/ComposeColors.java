package app.m3e.extension;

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
            // Apple's green, which only stands for something that is accepted or followed.
            case 0x34C759:
                return system(android.R.color.system_accent1_600, color);
            case 0x30D158:
                return system(android.R.color.system_accent1_200, color);
            // Apple's red becomes the one that Material has for errors and for what cannot be undone.
            case 0xFF3B30:
                return 0xFFBA1A1AL << 32;
            case 0xFF453A:
                return 0xFFFFB4ABL << 32;
            default:
                return color;
        }
    }

    /**
     * The colors of Google's ready-made parts, which are purple if an app sets none. Each of them is a tone of one of five
     * palettes, and the system has the same tones made from the wallpaper.
     */
    public static long scheme(long color) {
        if ((color & 0x3F) != 0 || color >>> 56 != 0xFF) return color;
        switch ((int) (color >>> 32) & 0xFFFFFF) {
            case 0x21005D: return system(android.R.color.system_accent1_900, color);
            case 0x381E72: return system(android.R.color.system_accent1_800, color);
            case 0x4F378B: case 0x4F378A: return system(android.R.color.system_accent1_700, color);
            case 0x6750A4: return system(android.R.color.system_accent1_600, color);
            case 0xD0BCFF: return system(android.R.color.system_accent1_200, color);
            case 0xEADDFF: return system(android.R.color.system_accent1_100, color);
            case 0x1D192B: return system(android.R.color.system_accent2_900, color);
            case 0x332D41: return system(android.R.color.system_accent2_800, color);
            case 0x4A4458: return system(android.R.color.system_accent2_700, color);
            case 0x625B71: return system(android.R.color.system_accent2_600, color);
            case 0xCCC2DC: return system(android.R.color.system_accent2_200, color);
            case 0xE8DEF8: return system(android.R.color.system_accent2_100, color);
            case 0x31111D: return system(android.R.color.system_accent3_900, color);
            case 0x492532: return system(android.R.color.system_accent3_800, color);
            case 0x633B48: return system(android.R.color.system_accent3_700, color);
            case 0x7D5260: return system(android.R.color.system_accent3_600, color);
            case 0xEFB8C8: return system(android.R.color.system_accent3_200, color);
            case 0xFFD8E4: return system(android.R.color.system_accent3_100, color);
            // Surfaces. The system has fewer of these tones, so each one becomes the nearest.
            case 0x0F0D13: case 0x141218: return system(android.R.color.system_neutral1_900, color);
            case 0x1D1B20: return system(android.R.color.system_neutral2_900, color);
            case 0x211F26: case 0x2B2930: case 0x322F35: case 0x3B383E: return system(android.R.color.system_neutral2_800, color);
            case 0x36343B: return system(android.R.color.system_neutral2_700, color);
            case 0xE6E0E9: case 0xDED8E1: return system(android.R.color.system_neutral2_100, color);
            case 0xECE6F0: case 0xF3EDF7: case 0xF5EFF7: case 0xF7F2FA: return system(android.R.color.system_neutral2_50, color);
            case 0xFEF7FF: case 0xFFFBFE: case 0xFFFBFF: return system(android.R.color.system_neutral1_10, color);
            case 0x49454F: return system(android.R.color.system_neutral2_700, color);
            case 0x79747E: return system(android.R.color.system_neutral2_500, color);
            case 0x938F99: return system(android.R.color.system_neutral2_400, color);
            case 0xCAC4D0: return system(android.R.color.system_neutral2_200, color);
            case 0xE7E0EC: return system(android.R.color.system_neutral2_100, color);
            default: return color;
        }
    }

    /** Another number for another wallpaper. */
    static int wallpaper() {
        int all = 0;
        for (int id : new int[] {android.R.color.system_accent1_500, android.R.color.system_accent2_500, android.R.color.system_accent3_500, android.R.color.system_neutral1_500}) {
            all = all * 31 + (int) (system(id, 0) >>> 32);
        }
        return all;
    }

    /** The color behind everything on a page. The app has one for light and one for dark mode. */
    public static long page(long color) {
        return isGray(color) ? system(isDark(color) ? android.R.color.system_neutral1_900 : android.R.color.system_neutral1_10, color) : color;
    }

    /** The color of what lies on top of a page, such as a bottom sheet. */
    public static long layer(long color) {
        return isGray(color) ? system(isDark(color) ? android.R.color.system_neutral1_800 : android.R.color.system_neutral1_50, color) : color;
    }

    /** The color of cards and rows on a page, the same as {@code m3e_row}. */
    public static long row(long color) {
        if (!isGray(color)) return color;
        return isDark(color) ? system(android.R.color.system_neutral2_800, color) & 0x00FFFFFFFFFFFFFFL | 0x99L << 56 : system(android.R.color.system_neutral2_50, color);
    }

    public static long none(long color) {
        return 0;
    }

    /** The see-through grays of Apple: the same strength, but with the hue of the wallpaper. */
    public static long tint(long color) {
        if ((color & 0x3F) != 0) return color;
        return color & 0xFF00000000000000L | system(android.R.color.system_neutral2_500, color) & 0x00FFFFFF00000000L;
    }

    /** Thin lines. Apple's are dark gray in both modes, and darker in the light one; only the opaque one of light mode is bright. */
    public static long line(long color) {
        int argb = (int) (color >>> 32), red = argb >> 16 & 0xFF;
        boolean dark = argb >>> 24 == 0xFF ? red < 0x80 : red > 0x48;
        return (color & 0x3F) != 0 ? color : system(dark ? android.R.color.system_neutral2_700 : android.R.color.system_neutral2_200, color);
    }

    /** Text and icons, with the strengths that Material has for them. On a page with a color of its own they have to let it through. */
    public static long text(long color) {
        return onPage(color, 1);
    }

    /** Text on a card with a color of its own. */
    public static long plain(long color) {
        return (color & 0x3F) != 0 ? color : color & 0xFF00000000000000L | (isDark(color) ? 0 : 0x00FFFFFF00000000L);
    }

    /**
     * In scripts whose letters overlap, such as Arabic and Devanagari, what is see-through would show where they do. Apple has one
     * solid gray for them, in light and in dark mode, so only the color of other text tells which of both it is.
     */
    public static long secondText(long label, long color) {
        if ((color & 0x3F) != 0 || color >>> 56 != 0xFF) return onPage(color, 0.82f);
        return system(isDark(label) ? android.R.color.system_neutral2_700 : android.R.color.system_neutral2_200, color);
    }

    public static long hint(long color) {
        return onPage(color, 0.38f);
    }

    /** Apple has text in light mode that is dark, and the other way round. */
    private static long onPage(long color, float alpha) {
        if ((color & 0x3F) != 0) return color;
        return system(isDark(color) ? android.R.color.system_neutral2_900 : android.R.color.system_neutral2_100, color) & 0x00FFFFFFFFFFFFFFL | (long) Math.round(alpha * 0xFF) << 56;
    }

    /** One of Apple's plain grays becomes the nearest tone of the system. */
    public static long gray(long color) {
        if (!isGray(color)) return color;
        int value = (int) (color >>> 40 & 0xFF);
        return system(value >= 0xEC ? android.R.color.system_neutral2_50 : value >= 0xDB ? android.R.color.system_neutral2_100 : value >= 0xC0 ? android.R.color.system_neutral2_200
                : value >= 0xA0 ? android.R.color.system_neutral2_300 : value >= 0x78 ? android.R.color.system_neutral2_400 : value >= 0x58 ? android.R.color.system_neutral2_600 : value >= 0x36 ? android.R.color.system_neutral2_700
                : value >= 0x20 ? android.R.color.system_neutral2_800 : android.R.color.system_neutral2_900, color);
    }

    /** What opens above a page: menus and tips. */
    public static long menu() {
        return M3E.composeColor("m3e_dialog");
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
    private static Resources resources() {
        Context context = M3E.application();
        return context == null ? Resources.getSystem() : context.getResources();
    }
}
