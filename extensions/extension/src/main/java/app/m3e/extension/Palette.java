package app.m3e.extension;

import android.graphics.Color;

/** Tonal colors derived from one artwork color, computed in OKLCH so every hue keeps the same contrast. */
final class Palette {
    final int primary;
    final int onPrimary;
    final int miniDark;
    final int miniLight;
    /** Readable on light backgrounds, and behind white icons. */
    final int strong;
    final int soft;

    Palette(int source) {
        double r = linear(Color.red(source)), g = linear(Color.green(source)), b = linear(Color.blue(source));
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        double a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s;
        double bb = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s;
        double hue = Math.atan2(bb, a);
        // Gray covers stay gray instead of picking up a random tint.
        double chroma = Math.min(1, Math.hypot(a, bb) / 0.06);
        primary = tone(0.87, 0.10 * chroma, hue);
        onPrimary = tone(0.27, 0.06 * chroma, hue);
        miniDark = tone(0.35, 0.065 * chroma, hue);
        miniLight = tone(0.90, 0.055 * chroma, hue);
        strong = tone(0.52, 0.12 * chroma, hue);
        soft = tone(0.79, 0.10 * chroma, hue);
    }

    private static int tone(double lightness, double chroma, double hue) {
        double a = chroma * Math.cos(hue), b = chroma * Math.sin(hue);
        double l = cube(lightness + 0.3963377774 * a + 0.2158037573 * b);
        double m = cube(lightness - 0.1055613458 * a - 0.0638541728 * b);
        double s = cube(lightness - 0.0894841775 * a - 1.2914855480 * b);
        return Color.rgb(
                channel(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s),
                channel(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s),
                channel(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s));
    }

    private static double cube(double v) {
        return v * v * v;
    }

    private static double linear(int c) {
        double v = c / 255.0;
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static int channel(double v) {
        v = Math.max(0, Math.min(1, v));
        v = v <= 0.0031308 ? v * 12.92 : 1.055 * Math.pow(v, 1 / 2.4) - 0.055;
        return (int) Math.round(v * 255);
    }
}
