package app.m3e.extension;

import android.os.Build;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.LineBreakConfigSpan;

/** Korean has spaces between its words, but Android still breaks its lines after any letter. This keeps the words whole. */
@SuppressWarnings("unused")
public final class KoreanLines {
    /** Longer texts are not worth the time that this takes. */
    private static final int LIMIT = 5000;

    private KoreanLines() {
    }

    /** Older versions of Android have no way to do this. */
    public static CharSequence keepWords(CharSequence text) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM || text == null || text.length() > LIMIT) return text;
        SpannableString result = null;
        int length = text.length();
        for (int start = 0; start < length; start++) {
            boolean korean = false;
            int end = start;
            for (; end < length && !Character.isWhitespace(text.charAt(end)); end++) korean |= isKorean(text.charAt(end));
            if (korean && end - start > 1) {
                if (result == null) result = new SpannableString(text);
                result.setSpan(LineBreakConfigSpan.createNoBreakSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            start = end;
        }
        return result == null ? text : result;
    }

    private static boolean isKorean(char letter) {
        return letter >= 0xAC00 && letter <= 0xD7A3;
    }
}
