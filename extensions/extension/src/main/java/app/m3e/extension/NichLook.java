package app.m3e.extension;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Material 3 Expressive for what the patches of Nich87 add: their pages in the settings and the Sing button. */
@SuppressWarnings("unused")
public final class NichLook {
    private static final Set<View> done = Collections.newSetFromMap(new WeakHashMap<>());
    /** The place of each row in its card: 1 is the first one, 2 the last one. */
    private static final Map<View, Integer> places = new WeakHashMap<>();

    private NichLook() {
    }

    /** One of their pages opens. They add and replace rows later, so this looks again after each layout. */
    public static void page(Dialog dialog, View view) {
        if (!(view instanceof LinearLayout) || M3E.context == null) return;
        LinearLayout root = (LinearLayout) view;
        update(root, dialog);
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> update(root, dialog));
    }

    private static void update(LinearLayout root, Dialog dialog) {
        try {
            // Other dialogs have no such bar.
            if (!header(root, dialog)) return;
            for (int i = 1; i < root.getChildCount(); i++) {
                View child = root.getChildAt(i);
                if (child.getClass() == View.class) hide(child);
                else if (child instanceof ScrollView && ((ScrollView) child).getChildAt(0) instanceof LinearLayout) {
                    body((LinearLayout) ((ScrollView) child).getChildAt(0));
                }
            }
        } catch (RuntimeException e) {
            Log.w("AM M3E", "A page of Nich87 keeps its look", e);
        }
    }

    private static void hide(View view) {
        if (view.getVisibility() != View.GONE) view.setVisibility(View.GONE);
    }

    private static int dp(float value) {
        return Math.round(value * M3E.density());
    }

    private static int id(View view, String type, String name) {
        return view.getResources().getIdentifier(name, type, view.getContext().getPackageName());
    }

    private static Drawable drawable(View view, String name) {
        int id = id(view, "drawable", name);
        return id == 0 ? null : view.getContext().getDrawable(id);
    }

    private static RippleDrawable pressable(GradientDrawable shape) {
        return new RippleDrawable(ColorStateList.valueOf(M3E.color("m3e_on_surface") & 0xFFFFFF | 0x1F000000), shape, null);
    }

    /** A round button to go back, and a large title below it. */
    private static boolean header(LinearLayout root, Dialog dialog) {
        if (!(root.getChildAt(0) instanceof FrameLayout)) return false;
        FrameLayout bar = (FrameLayout) root.getChildAt(0);
        TextView title = null;
        ImageButton back = null;
        for (int i = 0; i < bar.getChildCount(); i++) {
            View child = bar.getChildAt(i);
            if (child instanceof ImageButton && back == null) back = (ImageButton) child;
            else if (child instanceof TextView && title == null) title = (TextView) child;
        }
        if (back == null) return false;
        if (title == null) {
            // Pages with a choice only have the name of their window.
            CharSequence name = dialog.getWindow() == null ? null : dialog.getWindow().getAttributes().getTitle();
            if (name == null || name.length() == 0) return false;
            title = new TextView(bar.getContext());
            title.setText(name);
            bar.addView(title);
        }
        if (!done.add(bar)) return true;

        ViewGroup.LayoutParams size = bar.getLayoutParams();
        size.height = dp(116);
        bar.setLayoutParams(size);
        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        place.setMargins(dp(22), 0, dp(22), dp(8));
        title.setLayoutParams(place);
        title.setGravity(Gravity.START);
        title.setTextSize(36);
        title.setTextColor(M3E.color("m3e_on_surface"));
        // Like the title of the settings, which these pages open from.
        int font = id(title, "font", "semibold");
        if (font != 0) title.setTypeface(title.getResources().getFont(font), Typeface.NORMAL);
        // Long titles get smaller instead of losing their end.
        int width = title.getResources().getDisplayMetrics().widthPixels - dp(44);
        for (int sp = 35; sp >= 24 && title.getPaint().measureText(title.getText().toString()) > width; sp--) {
            title.setTextSize(sp);
        }

        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP | Gravity.START);
        corner.setMarginStart(dp(20));
        corner.topMargin = dp(16);
        back.setLayoutParams(corner);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        // As see-through as the buttons of the other pages.
        circle.setColor(M3E.color("m3e_secondary_container") & 0xFFFFFF | 0xB3000000);
        back.setBackground(pressable(circle));
        back.setPadding(dp(8), dp(8), dp(8), dp(8));
        Drawable arrow = drawable(back, "m3e_back");
        if (arrow != null) back.setImageDrawable(arrow);
        back.setImageTintList(ColorStateList.valueOf(M3E.color("m3e_on_surface")));
        back.setImageAlpha(0xFF);
        return true;
    }

    private static boolean isCard(View view) {
        return view instanceof LinearLayout && (places.containsKey(view) || view.getBackground() instanceof GradientDrawable);
    }

    private static void body(LinearLayout body) {
        for (int i = 0; i < body.getChildCount(); i++) {
            View child = body.getChildAt(i);
            if (child instanceof RadioGroup) {
                if (done.add(child)) {
                    choices((RadioGroup) child);
                    // As far below the title as the cards of the other pages.
                    if (i == 0) body.setPadding(body.getPaddingLeft(), dp(20), body.getPaddingRight(), body.getPaddingBottom());
                }
            } else if (isCard(child)) {
                card((LinearLayout) child);
            } else if (child instanceof TextView && i + 1 < body.getChildCount() && isCard(body.getChildAt(i + 1))
                    && ((TextView) child).getTypeface() != null && ((TextView) child).length() < 40 && done.add(child)) {
                TextView heading = (TextView) child;
                heading.setTextSize(14);
                heading.setTextColor(M3E.color("m3e_primary"));
                heading.setPaddingRelative(dp(16), dp(16), dp(16), dp(4));
            }
        }
    }

    /** The same list, where one row is chosen. */
    private static void choices(RadioGroup group) {
        group.setBackground(null);
        group.setClipToOutline(false);
        int last = group.getChildCount() - 1;
        for (int i = 0; i <= last; i++) {
            if (!(group.getChildAt(i) instanceof RadioButton)) continue;
            RadioButton row = (RadioButton) group.getChildAt(i);
            row.setBackground(pressable(shape(i == 0 ? 20 : 5, i == last ? 20 : 5)));
            row.setPaddingRelative(dp(20), dp(12), dp(20), dp(12));
            row.setMinHeight(0);
            row.setMinimumHeight(dp(64));
            row.setTextSize(17);
            letters(row, 17);
            row.setTextColor(M3E.color("m3e_on_surface"));
            Drawable circle = row.getCompoundDrawablesRelative()[2];
            if (circle != null) {
                circle.setTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{M3E.color("m3e_primary"), M3E.color("m3e_on_surface_variant")}));
            }
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) row.getLayoutParams();
            margins.topMargin = i == 0 ? 0 : dp(2);
            row.setLayoutParams(margins);
        }
    }

    /** A segmented list: each row has its own background, 2dp apart, and only the ends of the list are fully round. */
    private static void card(LinearLayout card) {
        int count = 0;
        boolean rows = true;
        for (int i = 0; i < card.getChildCount(); i++) {
            View child = card.getChildAt(i);
            if (child.getClass() == View.class || child.getVisibility() == View.GONE) continue;
            count++;
            rows &= child instanceof LinearLayout;
        }
        if (count == 0) return;
        int kind = rows ? 1 : 2;
        if (!Integer.valueOf(kind).equals(places.put(card, kind))) {
            card.setBackground(rows ? null : shape(20, 20));
            if (rows) card.setPadding(0, 0, 0, 0);
            else card.setPadding(dp(20), dp(12), dp(20), dp(12));
        }
        int index = 0;
        for (int i = 0; i < card.getChildCount(); i++) {
            View child = card.getChildAt(i);
            if (child.getClass() == View.class) {
                // The lines between the rows.
                if (child.getLayoutParams().height <= dp(1)) hide(child);
                continue;
            }
            if (child.getVisibility() == View.GONE) continue;
            if (rows) row((LinearLayout) child, index == 0, index == count - 1);
            index++;
            texts(child);
        }
    }

    private static GradientDrawable shape(float top, float bottom) {
        GradientDrawable shape = new GradientDrawable();
        float t = dp(top), b = dp(bottom);
        shape.setCornerRadii(new float[]{t, t, t, t, b, b, b, b});
        shape.setColor(M3E.color("m3e_row"));
        return shape;
    }

    private static void row(LinearLayout row, boolean first, boolean last) {
        int place = (first ? 1 : 0) + (last ? 2 : 0);
        if (Integer.valueOf(place).equals(places.put(row, place))) return;
        row.setBackground(pressable(shape(first ? 20 : 5, last ? 20 : 5)));
        row.setPaddingRelative(dp(20), dp(12), dp(20), dp(12));
        row.setMinimumHeight(dp(64));
        if (row.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) row.getLayoutParams();
            margins.setMargins(0, first ? 0 : dp(2), 0, 0);
            row.setLayoutParams(margins);
        }
    }

    private static void texts(View view) {
        if (view instanceof Switch) {
            if (done.add(view)) toggle((Switch) view);
        } else if (view instanceof TextView) {
            if (!done.add(view)) return;
            TextView text = (TextView) view;
            String content = text.getText().toString();
            // Rows of Material open pages without an arrow.
            if (content.equals("\u203a") || content.equals("\u2039")) {
                hide(text);
                return;
            }
            float size = text.getTextSize() / TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 1, text.getResources().getDisplayMetrics());
            // The sizes and colors of the rows in the app's settings.
            if (size > 14.5f && size < 16.5f) {
                text.setTextSize(17);
                letters(text, 17);
                text.setTextColor(M3E.color("m3e_on_surface"));
            } else if (size > 11.5f && size < 13.5f) {
                text.setTextSize(13);
                letters(text, 13);
                text.setLineHeight(Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 18.3f, text.getResources().getDisplayMetrics())));
                text.setTextColor(M3E.color("m3e_on_surface") & 0xFFFFFF | 0xD1000000);
            }
        } else if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) texts(((ViewGroup) view).getChildAt(i));
        }
    }

    /** Small letters are wider and further apart in this font. The app tells it the size of its texts, like this. */
    private static void letters(TextView text, int size) {
        int font = id(text, "font", "regular");
        if (font == 0) return;
        text.setTypeface(text.getResources().getFont(font), Typeface.NORMAL);
        text.setFontVariationSettings("'wght' 400, 'opsz' " + size);
    }

    private static void toggle(Switch view) {
        Drawable track = drawable(view, "m3e_switch_track"), thumb = drawable(view, "m3e_switch_thumb");
        if (track == null || thumb == null) return;
        view.setTrackTintList(null);
        view.setTrackDrawable(track);
        view.setThumbTintList(null);
        view.setThumbDrawable(thumb);
        view.setSwitchMinWidth(dp(52));
        view.setBackground(null);
    }

    /** The color of the Sing button while it is on, and of its icon: like the other buttons in the player. */
    public static int on(int color) {
        return M3E.palette.primary;
    }

    public static void onIcon(Drawable icon) {
        icon.setTint(M3E.palette.onPrimary);
    }

    /** What the Sing button says before it can be used: a Material dialog card with the loading indicator. */
    public static View panel(View view) {
        try {
            if (!(view instanceof ViewGroup) || !(((ViewGroup) view).getChildAt(0) instanceof LinearLayout)) return view;
            LinearLayout card = (LinearLayout) ((ViewGroup) view).getChildAt(0);
            GradientDrawable background = new GradientDrawable();
            background.setCornerRadius(dp(28));
            background.setColor(M3E.color("m3e_dialog"));
            card.setBackground(background);
            card.setPadding(dp(20), dp(20), dp(20), dp(20));
            for (int i = 0; i < card.getChildCount(); i++) {
                View child = card.getChildAt(i);
                if (child instanceof ProgressBar) {
                    ProgressBar loading = new ProgressBar(card.getContext());
                    loading.setIndeterminateDrawable(new LoadingShape());
                    LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(dp(48), dp(48));
                    place.gravity = Gravity.CENTER_HORIZONTAL;
                    place.topMargin = dp(12);
                    card.removeViewAt(i);
                    card.addView(loading, i, place);
                } else if (child instanceof TextView) {
                    TextView text = (TextView) child;
                    if (text.hasOnClickListeners() || text.isFocusable()) {
                        GradientDrawable pill = new GradientDrawable();
                        pill.setCornerRadius(dp(24));
                        pill.setColor(M3E.color("m3e_primary"));
                        text.setBackground(pressable(pill));
                        text.setTextColor(M3E.color("m3e_on_primary"));
                    } else {
                        text.setTextColor(M3E.color(i == 0 ? "m3e_on_surface" : "m3e_on_surface_variant"));
                    }
                }
            }
        } catch (RuntimeException e) {
            Log.w("AM M3E", "The Sing panel keeps its look", e);
        }
        return view;
    }
}
