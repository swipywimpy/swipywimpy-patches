package app.m3e.extension;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inspector.WindowInspector;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The page about these patches, which opens from a row in the settings. The patch makes this class a function of the app,
 * so that it can be what happens on a tap on that row.
 */
@SuppressWarnings("unused")
public final class AboutPage {
    private static final String NAME = "swipywimpy's patches", SITE = "https://morphe.software";
    private static final String OWNER = "swipywimpy", REPOSITORY = OWNER + "/swipywimpy-patches", SOURCE = "https://github.com/" + REPOSITORY;
    /** Says which version was released last. It is empty before the first release. */
    private static final String LATEST = "https://raw.githubusercontent.com/" + REPOSITORY + "/main/patches-bundle.json";

    /** The patch replaces this with the version of the patches. */
    public static String version() {
        return "";
    }

    public static String title() {
        return "About " + NAME;
    }

    public static List<Object> withRow(Object row, List<?> rows) {
        List<Object> all = new ArrayList<>(rows.size() + 1);
        all.add(row);
        all.addAll(rows);
        return all;
    }

    public Object invoke() {
        try {
            Activity activity = activity();
            if (activity != null) show(activity);
        } catch (RuntimeException e) {
            Log.w("AM M3E", "The page about the patches did not open", e);
        }
        return null;
    }

    private static Activity activity() {
        List<View> windows = WindowInspector.getGlobalWindowViews();
        for (int i = windows.size() - 1; i >= 0; i--) {
            // The outermost view of a window only knows the app.
            Activity activity = activity(windows.get(i).findViewById(android.R.id.content));
            if (activity != null && !activity.isFinishing()) return activity;
        }
        return null;
    }

    private static Activity activity(View view) {
        if (view == null) return null;
        for (Context context = view.getContext(); context instanceof ContextWrapper; context = ((ContextWrapper) context).getBaseContext()) {
            if (context instanceof Activity) return (Activity) context;
        }
        return view instanceof ViewGroup ? activity(((ViewGroup) view).getChildAt(0)) : null;
    }

    private static int dp(float value) {
        return Math.round(value * M3E.density());
    }

    private static int color(String name) {
        return M3E.color(name);
    }

    private static void show(Activity activity) {
        Dialog dialog = new Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar);
        int background = color("background_color");

        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        ImageView back = new ImageView(activity);
        back.setBackground(pressable(shape(20, 20, color("m3e_secondary_container") & 0xFFFFFF | 0xB3000000)));
        back.setImageDrawable(new Arrow(false));
        back.setImageTintList(ColorStateList.valueOf(color("m3e_on_surface")));
        back.setScaleType(ImageView.ScaleType.CENTER);
        int up = activity.getResources().getIdentifier("abc_action_bar_up_description", "string", activity.getPackageName());
        back.setContentDescription(up == 0 ? "Back" : activity.getString(up));
        back.setOnClickListener(v -> dialog.dismiss());
        add(page, back, dp(40), dp(40), 20, 16, 0);
        add(page, text(activity, NAME, 32, "semibold", "m3e_on_surface"), -1, -2, 22, 20, 16);

        add(page, card(activity, 20, 5, "Version", version()), -1, -2, 20, 0, 0);
        add(page, updates(activity), -1, -2, 20, 2, 0);

        add(page, text(activity, "GitHub", 14, "semibold", "m3e_primary"), -1, -2, 36, 24, 8);
        add(page, link(activity, 20, 5, "m3e_github", true, "Repository", REPOSITORY, SOURCE), -1, -2, 20, 0, 0);
        add(page, link(activity, 5, 20, "m3e_swipywimpy", false, "Profile", "@" + OWNER, "https://github.com/" + OWNER), -1, -2, 20, 2, 0);

        add(page, text(activity, "Morphe", 14, "semibold", "m3e_primary"), -1, -2, 36, 24, 8);
        LinearLayout morphe = card(activity, 20, 20, null, "This app uses code from Morphe. To learn more, visit " + SITE);
        morphe.setPadding(dp(20), dp(20), dp(20), dp(20));
        LinearLayout button = new LinearLayout(activity);
        button.setGravity(Gravity.CENTER);
        button.setBackground(pressable(shape(24, 24, color("m3e_primary"))));
        button.addView(text(activity, "morphe.software", 16, "medium", "m3e_on_primary"));
        ImageView out = new ImageView(activity);
        out.setImageDrawable(new Arrow(true));
        out.setImageTintList(ColorStateList.valueOf(color("m3e_on_primary")));
        LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(dp(20), dp(20));
        beside.setMarginStart(dp(8));
        button.addView(out, beside);
        announceAsButton(button);
        button.setOnClickListener(v -> open(activity, SITE));
        LinearLayout.LayoutParams below = new LinearLayout.LayoutParams(-1, dp(48));
        below.topMargin = dp(16);
        morphe.addView(button, below);
        add(page, morphe, -1, -2, 20, 0, 0);
        // Like the version and the copyright below the settings.
        TextView made = text(activity, "Made with love and Claude", 14, "regular", "m3e_on_surface");
        made.setTextColor(android.graphics.Color.luminance(background) > 0.5f ? 0x993C3C43 : 0x99EBEBF5);
        add(page, made, -1, -2, 36, 16, 24);

        ScrollView scroller = new ScrollView(activity);
        scroller.setBackgroundColor(background);
        scroller.setClipToPadding(false);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.addView(page, new FrameLayout.LayoutParams(-1, -2));
        scroller.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });

        dialog.setContentView(scroller);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        window.setLayout(-1, -1);
        window.setDecorFitsSystemWindows(false);
        window.setStatusBarColor(0);
        window.setNavigationBarColor(0);
        window.setNavigationBarContrastEnforced(false);
        window.getAttributes().layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        window.setWindowAnimations(android.R.style.Animation_Activity);
        dialog.show();
        WindowInsetsController bars = window.getInsetsController();
        int dark = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        if (bars != null) bars.setSystemBarsAppearance(android.graphics.Color.luminance(background) > 0.5f ? dark : 0, dark);
        // The theme may have changed the page behind it, which then is another one.
        Context app = activity.getApplicationContext();
        app.registerComponentCallbacks(new android.content.ComponentCallbacks() {
            @Override
            public void onConfigurationChanged(android.content.res.Configuration configuration) {
                app.unregisterComponentCallbacks(this);
                if (dialog.isShowing()) dialog.dismiss();
            }

            @Override
            public void onLowMemory() {
            }
        });
    }

    private static void open(Activity activity, String address) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address)));
        } catch (ActivityNotFoundException e) {
            Log.w("AM M3E", "No browser", e);
        }
    }

    private static void announceAsButton(View view) {
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Button");
            }
        });
    }

    /** Only looks for a new version when it is tapped. Once there is one, the next tap opens it. */
    private static View updates(Activity activity) {
        LinearLayout row = row(activity, 5, 20, "Check for updates", "Tap to check");
        TextView state = (TextView) ((ViewGroup) row.getChildAt(0)).getChildAt(1);
        state.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        View arrow = row.getChildAt(1);
        boolean[] checking = {false};
        row.setOnClickListener(v -> {
            if (arrow.getVisibility() == View.VISIBLE) {
                open(activity, SOURCE + "/releases/latest");
                return;
            }
            if (checking[0]) return;
            checking[0] = true;
            state.setText("Checking…");
            new Thread(() -> {
                String latest = latest();
                row.post(() -> {
                    checking[0] = false;
                    boolean newer = latest != null && isNewer(latest, version());
                    state.setText(latest == null ? "Could not check. Tap to try again" : latest.isEmpty() ? "Nothing has been released yet"
                            : newer ? "Version " + latest + " is available" : "You have the latest version");
                    arrow.setVisibility(newer ? View.VISIBLE : View.GONE);
                });
            }, "M3E updates").start();
        });
        return row;
    }

    /** The version that was released last, or nothing if that cannot be found out. */
    private static String latest() {
        java.net.HttpURLConnection connection = null;
        try {
            connection = (java.net.HttpURLConnection) new java.net.URL(LATEST).openConnection();
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            connection.setUseCaches(false);
            if (connection.getResponseCode() != 200) return null;
            try (java.util.Scanner answer = new java.util.Scanner(connection.getInputStream(), "UTF-8").useDelimiter("\\A")) {
                return new org.json.JSONObject(answer.hasNext() ? answer.next() : "").getString("version").trim();
            }
        } catch (java.io.IOException | org.json.JSONException | RuntimeException e) {
            Log.w("AM M3E", "Could not check for updates", e);
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /** Compares versions like 0.6.10 number by number. */
    static boolean isNewer(String latest, String current) {
        String[] a = latest.split("[^0-9]+"), b = current.split("[^0-9]+");
        for (int i = 0; i < 3; i++) {
            int x = i < a.length && !a[i].isEmpty() ? Integer.parseInt(a[i]) : 0, y = i < b.length && !b[i].isEmpty() ? Integer.parseInt(b[i]) : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    /** A row with a round picture that opens a page in the browser. */
    private static View link(Activity activity, float top, float bottom, String picture, boolean tinted, String title, String about, String address) {
        LinearLayout row = row(activity, top, bottom, title, about);
        row.getChildAt(1).setVisibility(View.VISIBLE);
        ImageView icon = new ImageView(activity);
        int id = activity.getResources().getIdentifier(picture, "drawable", activity.getPackageName());
        if (id != 0) icon.setImageResource(id);
        if (tinted) icon.setImageTintList(ColorStateList.valueOf(color("m3e_on_surface")));
        icon.setClipToOutline(!tinted);
        icon.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(dp(32), dp(32));
        place.setMarginStart(dp(20));
        row.addView(icon, 0, place);
        row.getChildAt(1).setPaddingRelative(dp(16), dp(12), dp(20), dp(12));
        row.setOnClickListener(v -> open(activity, address));
        return row;
    }

    /** A card that can be tapped, with an arrow at its end that is hidden at first. */
    private static LinearLayout row(Context context, float top, float bottom, String title, String about) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = card(context, top, bottom, title, about);
        texts.setBackground(null);
        row.setBackground(pressable(shape(top, bottom, color("m3e_row"))));
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView arrow = new ImageView(context);
        arrow.setImageDrawable(new Arrow(true));
        arrow.setImageTintList(ColorStateList.valueOf(color("m3e_on_surface_variant")));
        arrow.setVisibility(View.GONE);
        LinearLayout.LayoutParams end = new LinearLayout.LayoutParams(dp(24), dp(24));
        end.setMarginEnd(dp(20));
        row.addView(arrow, end);
        announceAsButton(row);
        return row;
    }

    private static void add(LinearLayout page, View view, int width, int height, float side, float above, float below) {
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(width, height);
        place.setMargins(dp(side), dp(above), dp(side), dp(below));
        page.addView(view, place);
    }

    private static LinearLayout card(Context context, float top, float bottom, String title, String about) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(shape(top, bottom, color("m3e_row")));
        card.setPadding(dp(20), dp(12), dp(20), dp(12));
        card.setMinimumHeight(dp(68));
        if (title != null) card.addView(text(context, title, 16, "regular", "m3e_on_surface"));
        if (about != null) card.addView(text(context, about, 14, "regular", "m3e_on_surface_variant"));
        return card;
    }

    private static TextView text(Context context, String content, float size, String font, String color) {
        TextView text = new TextView(context);
        text.setText(content);
        text.setTextSize(size);
        text.setTextColor(color(color));
        text.setIncludeFontPadding(false);
        text.setLineSpacing(0, size > 20 ? 1 : 1.15f);
        int id = context.getResources().getIdentifier(font, "font", context.getPackageName());
        if (id != 0) text.setTypeface(context.getResources().getFont(id), Typeface.NORMAL);
        return text;
    }

    private static GradientDrawable shape(float top, float bottom, int color) {
        GradientDrawable shape = new GradientDrawable();
        float t = dp(top), b = dp(bottom);
        shape.setCornerRadii(new float[]{t, t, t, t, b, b, b, b});
        shape.setColor(color);
        return shape;
    }

    private static Drawable pressable(GradientDrawable shape) {
        return new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(color("m3e_on_surface") & 0xFFFFFF | 0x1F000000), shape, null);
    }

    /** Google's icons for going back and for leaving the app, as lines in a square of 24. */
    private static final class Arrow extends Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        private final boolean out;

        Arrow(boolean out) {
            this.out = out;
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(2);
            paint.setStrokeJoin(android.graphics.Paint.Join.MITER);
            if (out) {
                path.moveTo(6, 18);
                path.lineTo(17.3f, 6.7f);
                path.moveTo(8, 6);
                path.lineTo(18, 6);
                path.lineTo(18, 16);
            } else {
                path.moveTo(20, 12);
                path.lineTo(5.4f, 12);
                path.moveTo(12.7f, 4.7f);
                path.lineTo(5.4f, 12);
                path.lineTo(12.7f, 19.3f);
            }
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            int saved = canvas.save();
            canvas.translate(getBounds().left, getBounds().top);
            canvas.scale(getBounds().width() / 24f, getBounds().height() / 24f);
            if (!out && M3E.context != null && M3E.context.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) {
                canvas.scale(-1, 1, 12, 12);
            }
            canvas.drawPath(path, paint);
            canvas.restoreToCount(saved);
        }

        @Override
        public int getIntrinsicWidth() {
            return dp(24);
        }

        @Override
        public int getIntrinsicHeight() {
            return dp(24);
        }

        @Override
        public void setTintList(ColorStateList tint) {
            if (tint != null) paint.setColor(tint.getDefaultColor());
            invalidateSelf();
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter filter) {
            paint.setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }
}
