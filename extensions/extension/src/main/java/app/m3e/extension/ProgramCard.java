package app.m3e.extension;

import android.content.res.Resources;

/** The text of a program on the Radio page, which is in a pill inside of its picture. All sizes are in dp. */
@SuppressWarnings("unused")
public final class ProgramCard {
    /** Between the pill and the edges of the picture, and between the pill and its text. */
    private static final float MARGIN = 12, SPACE = 10;
    /** The height of each line of text, at the normal font size. */
    private static final float TIME = 13.5f, NAME = 17.5f, ABOUT = 19;

    private ProgramCard() {
    }

    public static float height(String name, String about) {
        float scale = Resources.getSystem().getConfiguration().fontScale;
        return 2 * SPACE + (TIME + (name == null ? 0 : NAME) + (about == null ? 0 : ABOUT)) * scale;
    }

    /** The pill is laid out as if it had no height, so its middle is at the lower edge of the picture. */
    public static float up(float height) {
        return -height / 2 - MARGIN;
    }
}
