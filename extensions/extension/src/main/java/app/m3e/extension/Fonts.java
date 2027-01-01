package app.m3e.extension;

import android.content.Context;
import android.graphics.fonts.FontVariationAxis;

import java.util.Arrays;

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
}
