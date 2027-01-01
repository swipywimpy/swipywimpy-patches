package app.m3e.extension;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** The lines of Material 3 tabs: a short one below the name of the chosen tab, and a thin one below all of them. */
@SuppressWarnings("unused")
public final class TabLine {
    private TabLine() {
    }

    /** The offset is how far the page has been swiped to the next one, from 0 to 1. */
    public static void draw(ViewGroup tabs, Canvas canvas, int chosen, float offset) {
        View tab = tabs.getChildAt(chosen);
        if (tab == null) return;
        float dp = tabs.getResources().getDisplayMetrics().density, bottom = tabs.getHeight();
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(M3E.color("m3e_outline_variant"));
        canvas.drawRect(0, bottom - dp, tabs.getWidth(), bottom, paint);
        View next = tabs.getChildAt(chosen + 1);
        float half = half(tab), middle = middle(tab);
        if (next != null) {
            half += (half(next) - half) * offset;
            middle += (middle(next) - middle) * offset;
        }
        float round = 3 * dp;
        Path path = new Path();
        path.addRoundRect(middle - half, bottom - 3 * dp, middle + half, bottom,
                new float[] {round, round, round, round, 0, 0, 0, 0}, Path.Direction.CW);
        paint.setColor(M3E.color("m3e_primary"));
        canvas.drawPath(path, paint);
    }

    private static float middle(View tab) {
        return (tab.getLeft() + tab.getRight()) / 2f;
    }

    private static float half(View tab) {
        if (!(tab instanceof TextView)) return tab.getWidth() / 2f;
        TextView name = (TextView) tab;
        return name.getPaint().measureText(name.getText().toString()) / 2;
    }
}
