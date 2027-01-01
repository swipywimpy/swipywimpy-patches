package app.m3e.extension;

import android.graphics.Canvas;

/** Access to the drawing scope of Jetpack Compose. The patch fills these in, because the names are obfuscated. */
final class ComposeDraw {
    private ComposeDraw() {
    }

    static Canvas canvas(Object scope) {
        return null;
    }

    /** Two floats in one: the width in the upper half, the height in the lower one. */
    static long size(Object scope) {
        return 0;
    }

    /** What is inside. Only for functions that draw instead of it. */
    static void content(Object scope) {
    }
}
