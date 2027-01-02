package app.m3e.extension;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.graphics.fonts.FontVariationAxis;
import android.util.Log;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Google Sans Flex has round and normal letters in one file, where the app expects two. */
@SuppressWarnings("unused")
public final class Fonts {
    private Fonts() {
    }

    public static FontVariationAxis[] axes(Context context, int font, FontVariationAxis[] axes) {
        if (axes == null || !context.getResources().getResourceEntryName(font).equals("sf_pro_rounded_android_ui")) return axes;
        FontVariationAxis[] rounded = Arrays.copyOf(axes, axes.length + 1);
        rounded[axes.length] = new FontVariationAxis("ROND", 100);
        return rounded;
    }

    private static final Map<String, Typeface> SYSTEM = new ConcurrentHashMap<>();

    /** The font of the app in place of the one of the phone, or null to keep that. */
    public static Typeface system(String name, int weight, int style) {
        if (name != null && !name.isEmpty() && !name.equals("sans-serif")) return null;
        String file = weight < 450 ? "regular" : weight < 550 ? "medium" : weight < 650 ? "semibold" : "bold";
        Typeface known = SYSTEM.get(file + style);
        if (known != null) return known;
        try {
            Resources resources = M3E.resources();
            Typeface font = resources.getFont(resources.getIdentifier(file, "font", M3E.app()));
            // The fonts of the app do not have slanted letters, which Android then makes out of the others.
            if (style == 1) font = Typeface.create(font, Typeface.ITALIC);
            SYSTEM.put(file + style, font);
            return font;
        } catch (RuntimeException e) {
            Log.w("AM M3E", "Could not load a font", e);
            return null;
        }
    }
}
