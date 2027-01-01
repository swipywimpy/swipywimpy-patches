package app.m3e.extension;

/** The corner sizes of Material 3 Expressive buttons, which depend on the height of the button. All are in dp. */
final class Corners {
    /** Heights halfway between the five button sizes: 32, 40, 56, 96 and 136. */
    private static final int SMALL = 48, MEDIUM = 76;

    private Corners() {
    }

    static float pressed(float height) {
        return Math.min(height / 2, height <= SMALL ? 8 : height <= MEDIUM ? 12 : 16);
    }

    /** For toggle buttons that are on. */
    static float selected(float height) {
        return Math.min(height / 2, height <= SMALL ? 12 : height <= MEDIUM ? 16 : 28);
    }
}
