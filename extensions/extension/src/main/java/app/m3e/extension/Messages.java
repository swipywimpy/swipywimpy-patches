package app.m3e.extension;

import android.content.res.ColorStateList;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupWindow;
import android.widget.TextView;

/** Messages at the bottom of the screen and small windows, which the app colors by code. */
@SuppressWarnings("unused")
public final class Messages {
    private Messages() {
    }

    /** Called right before a message is shown. Its colors are those of the other mode: light in the dark and dark in the light. */
    public static void show(View bar) {
        try {
            float dp = bar.getResources().getDisplayMetrics().density;
            GradientDrawable background = new GradientDrawable();
            background.setColor(bar.getContext().getColor(id(bar, "m3e_inverse_surface", "color")));
            background.setCornerRadius(MESSAGE_CORNER * dp);
            bar.setBackground(background);
            int text = bar.getContext().getColor(id(bar, "m3e_inverse_on_surface", "color"));
            TextView message = bar.findViewById(id(bar, "snackbar_text", "id"));
            if (message != null) {
                message.setTextColor(text);
                message.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                for (Drawable icon : message.getCompoundDrawablesRelative()) if (icon != null) icon.setColorFilter(text, PorterDuff.Mode.SRC_IN);
            }
            TextView action = bar.findViewById(id(bar, "snackbar_action", "id"));
            if (action != null) {
                action.setTextColor(bar.getContext().getColor(id(bar, "m3e_inverse_primary", "color")));
                action.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                action.setAllCaps(false);
            }
        } catch (RuntimeException e) {
            // A cosmetic change must never take the screen down.
            Log.w("AM M3E", "Could not color a message", e);
        }
    }

    /** In dp. Google's own is 4, but messages open right above the mini player, which is round. */
    private static final int MESSAGE_CORNER = 16;

    /** The background of a menu that is a window of its own. */
    public static void menu(PopupWindow window, Drawable old) {
        View content = window.getContentView();
        int id = content == null ? 0 : id(content, "m3e_menu", "drawable");
        window.setBackgroundDrawable(id == 0 ? old : content.getContext().getDrawable(id));
        if (content != null) content.setClipToOutline(true);
    }

    /** One of the two buttons at the end of a menu, once it is chosen. The app would fill its rectangle with a color. */
    public static void choose(View button, int color) {
        button.setBackgroundTintList(ColorStateList.valueOf(color));
        button.post(() -> tint(button, button.getContext().getColor(id(button, "m3e_on_primary", "color"))));
    }

    private static void tint(View view, int color) {
        if (view instanceof TextView) ((TextView) view).setTextColor(color);
        if (view instanceof android.widget.ImageView) ((android.widget.ImageView) view).setColorFilter(color);
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) tint(((ViewGroup) view).getChildAt(i), color);
    }

    private static int id(View view, String name, String type) {
        return view.getResources().getIdentifier(name, type, view.getContext().getPackageName());
    }
}
