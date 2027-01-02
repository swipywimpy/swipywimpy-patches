package app.m3e.extension;

import android.content.res.Resources;
import android.graphics.Paint;
import android.text.BoringLayout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristic;
import android.text.TextPaint;
import android.text.style.LineHeightSpan;
import android.widget.TextView;

/**
 * Keeps lines of text equally high. Letters that Google Sans Flex does not have come from fonts of the phone, and Android makes a line
 * with such a letter higher, so covers and texts next to each other were not in line anymore.
 */
@SuppressWarnings("unused")
public final class TextLines {
    private static final ThreadLocal<Boolean> HIGHER = new ThreadLocal<>();
    /** The marks behind a title, compared to the size of its letters: the one for explicit songs, and the star. */
    private static final float BADGE = 1.25f, STAR = 1.3f;
    private static Paint paint;

    private TextLines() {
    }

    /** Whether a text has letters that need a higher line, as those of Arabic, Thai or Hindi do. */
    public static boolean isHigher(CharSequence text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); i++) {
            char letter = text.charAt(i);
            // Hebrew up to the last script of South and Southeast Asia, without the letters of Korean, and the forms of Arabic.
            if (letter >= 0x0590 && letter < 0x1E00 && !(letter >= 0x1100 && letter < 0x1200) || letter >= 0xFB1D && letter < 0xFE00
                    || letter >= 0xFE70 && letter < 0xFEFF) return true;
        }
        return false;
    }

    /** How much higher a line with this text is than others, which depends on the fonts of the phone. */
    static float growth(String text) {
        return isHigher(text) ? (float) height(text, true) / height(text, false) : 1;
    }

    private static int height(String text, boolean higher) {
        TextPaint paint = new TextPaint(paint());
        return StaticLayout.Builder.obtain(text, 0, text.length(), paint, (int) paint.measureText(text) + 1)
                .setIncludePad(false).setMaxLines(1).setUseLineSpacingFromFallbacks(higher).build().getLineBottom(0);
    }

    public static void prepare(TextView view, CharSequence text) {
        view.setFallbackLineSpacing(isHigher(text));
    }

    /** For Jetpack Compose, which asks for it later in the same function. */
    public static void prepare(CharSequence text) {
        HIGHER.set(isHigher(text));
    }

    /** The mark for explicit songs is a letter of another font, with a circle or a box around it. */
    private static boolean hasBadge(CharSequence text) {
        if (!(text instanceof Spanned)) return false;
        for (int i = 0; i < text.length(); i++) {
            int letter = Character.codePointAt(text, i);
            if (letter >= 0x2460 && letter < 0x2500 || letter >= 0x1F100 && letter < 0x1F200) return true;
        }
        return false;
    }

    /** What Jetpack Compose asks first, for texts with a single line. */
    public static BoringLayout.Metrics measure(CharSequence text, TextPaint paint, TextDirectionHeuristic direction) {
        BoringLayout.Metrics result = BoringLayout.isBoring(text, paint, direction, isHigher(text), null);
        if (result != null && hasBadge(text)) {
            int width = result.width;
            paint.getFontMetricsInt(result);
            result.width = width;
        }
        return result;
    }

    /** For those with several lines: a badge does not make its line higher. */
    public static CharSequence even(CharSequence text, TextPaint paint) {
        if (!hasBadge(text) || isHigher(text)) return text;
        Paint.FontMetricsInt line = paint.getFontMetricsInt();
        SpannableString result = new SpannableString(text);
        result.setSpan((LineHeightSpan) (all, start, end, top, height, metrics) -> {
            metrics.top = line.top;
            metrics.ascent = line.ascent;
            metrics.descent = line.descent;
            metrics.bottom = line.bottom;
        }, 0, text.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
        return result;
    }

    public static boolean isHigher() {
        return Boolean.TRUE.equals(HIGHER.get());
    }

    /**
     * Shortens a title so that the marks behind it still fit. The app takes away as many letters as it adds, which is not enough if
     * those are narrow ones: the end of the title and the marks then were on a second line that nobody sees.
     */
    public static String shorten(String title, String marks, int end) {
        String all = title + marks;
        if (end >= all.length()) return title;
        Paint paint = paint();
        float needed = paint.measureText("…") + paint.getTextSize() * 0.1f;
        boolean badge = false, star = false;
        for (int i = 0; i < marks.length(); i++) {
            if (marks.charAt(i) == '—') star = true;
            else if (!Character.isWhitespace(marks.charAt(i))) badge = true;
        }
        if (badge) needed += paint.getTextSize() * BADGE;
        if (star) needed += paint.getTextSize() * STAR;
        int fits = paint.breakText(title, true, Math.max(0, paint.measureText(all, 0, Math.max(0, end)) - needed), null);
        if (fits > 1 && fits < title.length() && Character.isLowSurrogate(title.charAt(fits))) fits--;
        fits = Math.max(1, Math.min(fits, title.length()));
        while (fits > 1 && Character.isWhitespace(title.charAt(fits - 1))) fits--;
        return title.substring(0, Math.min(fits, title.length())) + "…";
    }

    private static synchronized Paint paint() {
        if (paint == null) {
            paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setTextSize(100);
            try {
                Resources resources = M3E.resources();
                paint.setTypeface(resources.getFont(resources.getIdentifier("regular", "font", M3E.app())));
            } catch (RuntimeException ignored) {
                // The font of the phone is nearly as wide.
            }
        }
        return paint;
    }
}
