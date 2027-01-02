package app.m3e.extension;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.Log;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The card behind a row on the Search screen: results, recent searches and suggestions. It also cuts off what the row
 * draws outside of it, such as the effect of a touch. The patch makes this a Kotlin function, which Jetpack Compose
 * calls to draw. All sizes are in dp.
 */
@SuppressWarnings("unused")
public final class SearchRows {
    /** The app keeps this much space before the contents, but none after them. */
    private static final float START = 20, OUTER_CORNER = 20, INNER_CORNER = 5, HALF_GAP = 1, GROUP_GAP = 8;
    private static final int FIRST = 1, LAST = 2;
    /** The place of each suggestion, by its text. The rows of suggestions do not know it. */
    private static final Map<String, Integer> SUGGESTIONS = Collections.synchronizedMap(new LinkedHashMap<String, Integer>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
            return size() > 100;
        }
    });

    private static int next;

    private final int place;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    private SearchRows(int place) {
        this.place = place;
    }

    private static int place(int index, List<?> rows) {
        return (index == 0 ? FIRST : 0) | (index == rows.size() - 1 ? LAST : 0);
    }

    public static Object row(int index, List<?> rows) {
        return new SearchRows(place(index, rows));
    }

    /** Pages can also list concerts, which have cards of their own. */
    public static boolean isCard(int index, List<?> rows) {
        Object type = GridRows.call(rows.get(index), "getType");
        return type instanceof String && !((String) type).contains("concert") && !((String) type).contains("event");
    }

    public static boolean hasLine(int index, List<?> rows, Object kind, boolean line) {
        return line && !isCard(index, rows);
    }

    /** Space above a group. */
    public static float above(int index) {
        return index == 0 ? GROUP_GAP : 0;
    }

    /** Space below the last recent search, which is the end of the page. */
    public static float below(int index, List<?> rows) {
        return index == rows.size() - 1 ? 16 : 0;
    }

    /** Called right before the suggestion at a place is read, and [nameSuggestion] right after. */
    public static void nextSuggestion(int index, List<?> rows) {
        next = place(index, rows);
    }

    public static void nameSuggestion(String text) {
        if (text != null) SUGGESTIONS.put(text, next);
    }

    public static float aboveSuggestion(String text) {
        Integer place = SUGGESTIONS.get(text);
        return place != null && (place & FIRST) != 0 ? GROUP_GAP : 0;
    }

    public static Object suggestion(String text) {
        Integer place = SUGGESTIONS.get(text);
        return new SearchRows(place == null ? FIRST | LAST : place);
    }

    public Object invoke(Object scope) {
        Canvas canvas = null;
        int saved = 0;
        try {
            canvas = ComposeDraw.canvas(scope);
            saved = canvas.save();
            draw(canvas, ComposeDraw.size(scope));
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not draw the card behind a row", e);
        }
        ComposeDraw.content(scope);
        if (canvas != null) canvas.restoreToCount(saved);
        return null;
    }

    private void draw(Canvas canvas, long size) {
        Context context = M3E.context;
        if (context == null) return;
        float dp = context.getResources().getDisplayMetrics().density;
        float width = Float.intBitsToFloat((int) (size >> 32)), height = Float.intBitsToFloat((int) size);
        float above = ((place & FIRST) != 0 ? OUTER_CORNER : INNER_CORNER) * dp;
        float below = ((place & LAST) != 0 ? OUTER_CORNER : INNER_CORNER) * dp;
        // Most rows end where the card does, but those of radio episodes end at the edge of the screen.
        float before = START * dp, after = width >= context.getResources().getDisplayMetrics().widthPixels ? START * dp : 0;
        boolean mirrored = M3E.isMirrored();
        path.rewind();
        path.addRoundRect(mirrored ? after : before, HALF_GAP * dp, width - (mirrored ? before : after), height - HALF_GAP * dp,
                new float[] {above, above, above, above, below, below, below, below}, Path.Direction.CW);
        paint.setColor(M3E.color("m3e_row"));
        canvas.drawPath(path, paint);
        canvas.clipPath(path);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SearchRows && ((SearchRows) other).place == place;
    }

    @Override
    public int hashCode() {
        return place;
    }
}
