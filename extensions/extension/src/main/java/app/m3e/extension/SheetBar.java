package app.m3e.extension;

import android.app.Dialog;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;

/**
 * Tall sheets, such as the one for a new playlist, are windows that end above the navigation bar, with a black strip below.
 * This lets them reach the bottom of the screen, and keeps what is inside above the bar and the keyboard.
 */
@SuppressWarnings("unused")
public final class SheetBar {
    private SheetBar() {
    }

    /** The app sets the size and the background only after the dialog has started. */
    public static void extend(Dialog dialog) {
        if (dialog != null && dialog.getWindow() != null) dialog.getWindow().getDecorView().post(() -> extendNow(dialog));
    }

    private static void extendNow(Dialog dialog) {
        Window window = dialog.getWindow();
        // Only these have a round background with a space above it.
        if (window == null || !(window.getDecorView().getBackground() instanceof InsetDrawable)) return;
        WindowManager.LayoutParams attributes = window.getAttributes();
        if (attributes.width != WindowManager.LayoutParams.MATCH_PARENT || attributes.height != WindowManager.LayoutParams.MATCH_PARENT) return;
        View frame = window.findViewById(android.R.id.content);
        View content = frame instanceof ViewGroup ? ((ViewGroup) frame).getChildAt(0) : null;
        if (content == null) return;
        window.setDecorFitsSystemWindows(false);
        attributes = window.getAttributes();
        attributes.setFitInsetsTypes(WindowInsets.Type.statusBars());
        window.setAttributes(attributes);
        window.setNavigationBarContrastEnforced(false);
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setNavigationBarColor(M3E.context == null ? android.graphics.Color.TRANSPARENT : M3E.color("background_color_layer1"));
        int bottom = content.getPaddingBottom();
        content.setOnApplyWindowInsetsListener((view, insets) -> {
            int covered = insets.getInsets(WindowInsets.Type.navigationBars() | WindowInsets.Type.ime()).bottom;
            view.setPadding(view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(), bottom + covered);
            return insets;
        });
        content.requestApplyInsets();
    }
}
