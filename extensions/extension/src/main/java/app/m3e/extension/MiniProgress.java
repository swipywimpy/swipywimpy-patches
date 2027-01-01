package app.m3e.extension;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/** Slim progress line of the mini player. As in Material 3, a gap divides what has been played from the rest. */
public class MiniProgress extends View {
    private static final int GAP = 4;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public MiniProgress(Context context, AttributeSet attrs) {
        super(context, attrs);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        M3E.register(this);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float height = getHeight(), r = height / 2;
        // Never shorter than a dot.
        float played = height + (getWidth() - height) * Playback.progress();
        float rest = played + GAP * getResources().getDisplayMetrics().density;
        int color = M3E.isMiniDark(this) ? M3E.palette.primary : M3E.palette.strong;
        paint.setColor(color);
        canvas.drawRoundRect(0, 0, played, height, r, r, paint);
        if (rest < getWidth()) {
            paint.setAlpha(60);
            // Near the end, the rest shrinks to a dot that gets smaller.
            float half = Math.min(r, (getWidth() - rest) / 2);
            canvas.drawRoundRect(rest, r - half, getWidth(), r + half, half, half, paint);
        }
        if (M3E.playing) postInvalidateDelayed(250);
    }
}
