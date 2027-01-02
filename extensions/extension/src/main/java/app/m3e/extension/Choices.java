package app.m3e.extension;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.Log;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.List;

/**
 * The card behind a row of a sheet with choices, such as the one to sort a list. The one that is chosen has a color of its
 * own and is round on all sides. The patch makes this a Kotlin function, which Jetpack Compose calls to draw.
 */
@SuppressWarnings("unused")
public final class Choices {
    private static final int OUTER_CORNER = 20, INNER_CORNER = 5;
    /** The row that is being made. The app only finds out whether it is the chosen one while it makes what is inside. */
    private static Choices current;

    private final boolean first, last;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private boolean chosen;
    /** The color of the text, which says whether the sheet is a dark one: those on top of videos always are. */
    private int text;

    private Choices(boolean first, boolean last) {
        this.first = first;
        this.last = last;
    }

    /** Called first. The function that makes a row has the list with all of them in one of its fields. */
    public static void begin(Object rows, Object scope, Object index) {
        int size = 0, at = index instanceof Number ? ((Number) index).intValue() : 0;
        for (Field field : rows.getClass().getDeclaredFields()) {
            try {
                field.setAccessible(true);
                Object value = field.get(rows);
                if (value instanceof List) size = ((List<?>) value).size();
                else if (value != null && value.getClass().isArray()) size = Array.getLength(value);
            } catch (ReflectiveOperationException | RuntimeException e) {
                Log.w("AM M3E", "Could not count the choices", e);
            }
            if (size > 0) break;
        }
        current = new Choices(at == 0, at >= size - 1);
    }

    /** The card of the row that is being made. */
    public static Object card() {
        return current == null ? new Choices(true, true) : current;
    }

    /** The app makes the check mark of the other rows transparent. */
    public static void mark(long tint) {
        if (current != null) current.chosen = (tint & 0x3F) == 0 && tint >>> 56 != 0;
    }

    public static void text(long color) {
        if (current != null && current.text == 0) current.text = (int) (color >>> 32);
    }

    public Object invoke(Object scope) {
        Canvas canvas = null;
        int saved = 0;
        try {
            canvas = ComposeDraw.canvas(scope);
            saved = canvas.save();
            long size = ComposeDraw.size(scope);
            draw(canvas, Float.intBitsToFloat((int) (size >> 32)), Float.intBitsToFloat((int) size));
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not draw the card behind a choice", e);
        }
        ComposeDraw.content(scope);
        if (canvas != null) canvas.restoreToCount(saved);
        return null;
    }

    private void draw(Canvas canvas, float width, float height) {
        float dp = M3E.density();
        float above = (first || chosen ? OUTER_CORNER : INNER_CORNER) * dp, below = (last || chosen ? OUTER_CORNER : INNER_CORNER) * dp;
        path.rewind();
        path.addRoundRect(0, dp, width, height - dp, new float[] {above, above, above, above, below, below, below, below}, Path.Direction.CW);
        paint.setColor(color());
        canvas.drawPath(path, paint);
        canvas.clipPath(path);
    }

    private int color() {
        int page = M3E.color("background_color");
        boolean lightText = isLight(text), lightPage = isLight(page);
        // A sheet on top of a video is dark in light mode as well.
        if (text != 0 && lightText == lightPage) return text & 0x00FFFFFF | (chosen ? 0x3D : 0x1A) << 24;
        return M3E.color(chosen ? "m3e_secondary_container" : "m3e_sheet_row");
    }

    private static boolean isLight(int color) {
        return (color >> 16 & 0xFF) + (color >> 8 & 0xFF) + (color & 0xFF) > 3 * 0x80;
    }
}
