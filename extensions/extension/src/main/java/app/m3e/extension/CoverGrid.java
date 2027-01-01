package app.m3e.extension;

/**
 * The spaces of the cards with covers in Library and Radio, in dp: as much between two covers as around them, whatever
 * the app leaves between its columns.
 */
final class CoverGrid {
    /** Between the edges of the card and the covers, and between two covers. */
    static final float SPACE = 12;
    /** What the app leaves between two columns. */
    static final float COLUMN_GAP = 12;

    private CoverGrid() {
    }

    /** How much narrower a cover is than its column. */
    static float narrower(int columns) {
        return (2 * SPACE - (columns - 1) * closer(columns)) / columns;
    }

    /** How far a cover is from the beginning of its column. */
    static float shift(int column, int columns) {
        return SPACE - column * (closer(columns) + narrower(columns));
    }

    /** Covers never get wider than their columns, which would need more room than there is with many columns. */
    private static float closer(int columns) {
        return columns < 2 ? 0 : Math.min(COLUMN_GAP - SPACE, 2 * SPACE / (columns - 1));
    }
}
