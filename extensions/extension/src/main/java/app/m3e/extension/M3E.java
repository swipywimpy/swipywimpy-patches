package app.m3e.extension;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowInsetsController;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** State shared by the redesigned player views. Used on the main thread only. */
@SuppressWarnings("unused")
public final class M3E {
    static Palette palette = new Palette(0xFF8E7CC3);
    static boolean playing;
    static Bitmap cover;
    static volatile Context context;

    private static final String TAG = "AM M3E";
    private static String lastHex;
    private static WeakReference<Context> screen = new WeakReference<>(null);
    private static WeakReference<View> miniBar = new WeakReference<>(null);

    private static final Set<View> views = Collections.newSetFromMap(new WeakHashMap<>());

    private M3E() {
    }

    /** Called when the app makes its screen, which it does again when its theme changes. */
    public static void onScreen(Context activity) {
        context = activity.getApplicationContext();
        screen = new WeakReference<>(activity);
    }

    /** Called when the launcher opens the screen that sets up a widget, which can happen before the app has any other. */
    public static void onSetup(Context activity) {
        if (screen.get() == null) onScreen(activity);
        // The clock and the other icons above these screens were white, also on a white page.
        if (activity instanceof Activity) {
            new Handler(Looper.getMainLooper()).post(() -> {
                WindowInsetsController bars = ((Activity) activity).getWindow().getInsetsController();
                int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
                boolean night = (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
                if (bars != null) bars.setSystemBarsAppearance(night ? 0 : light, light);
            });
        }
    }

    static void register(View view) {
        context = view.getContext().getApplicationContext();
        views.add(view);
    }

    /** The app itself, which exists before any of its screens: its widgets are made without one. */
    @SuppressLint({"PrivateApi", "DiscouragedPrivateApi"})
    static Context application() {
        if (context == null) {
            try {
                context = (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            } catch (ReflectiveOperationException e) {
                Log.w(TAG, "No app context", e);
            }
        }
        return context;
    }

    private static Context source() {
        Context source = screen.get();
        return source == null ? application() : source;
    }

    /** The numbers of our colors by name. */
    private static final Map<String, Integer> COLORS = new ConcurrentHashMap<>();

    /**
     * One of our colors, for code that has no view of its own. The app has its own light and dark setting, which only its
     * screens know about: the application itself always has that of the phone.
     */
    static int color(String name) {
        Context source = source();
        if (source == null) return 0;
        // Looking a name up is slow, and some of these are needed for every frame.
        Integer id = COLORS.get(name);
        if (id == null) COLORS.put(name, id = source.getResources().getIdentifier(name, "color", source.getPackageName()));
        return id == 0 ? 0 : source.getColor(id);
    }

    static android.content.res.Resources resources() {
        Context source = source();
        return source == null ? null : source.getResources();
    }

    static String app() {
        return source().getPackageName();
    }

    static float density() {
        Context source = source();
        return source == null ? 1 : source.getResources().getDisplayMetrics().density;
    }

    /** The same for Jetpack Compose, which keeps ordinary ARGB colors in the upper half of a long. */
    static long composeColor(String name) {
        return (long) color(name) << 32;
    }

    static void setPlaying(boolean value) {
        if (playing == value) return;
        playing = value;
        for (View view : views) view.postInvalidateOnAnimation();
    }

    /** Whether text is read from right to left, for code that has no view of its own. */
    static boolean isMirrored() {
        Context source = source();
        return source != null && source.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    static boolean isNight(View view) {
        return (view.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Whether the mini player has light text, or null if that is not known yet. See MiniBackground. */
    private static Boolean miniDark;

    static void setMiniDark(boolean value) {
        miniDark = value;
        View bar = miniBar.get();
        if (bar != null) applyPalette(bar);
    }

    static boolean isMiniDark(View view) {
        return miniDark == null ? isNight(view) : miniDark;
    }

    static boolean animationsEnabled() {
        return ValueAnimator.areAnimatorsEnabled();
    }

    /** Called when the mini player binds a song. The color is a hex string, with or without "#". */
    public static void onArtworkColor(View artwork, String hex) {
        try {
            View bar = findParent(artwork, "mini_player_content");
            if (bar == null) return;
            // Only until the first cover arrives: Apple's color is often plain white.
            if (cover == null && hex != null && !hex.isEmpty() && !hex.equals(lastHex)) {
                lastHex = hex;
                palette = new Palette(Color.parseColor(hex.startsWith("#") ? hex : "#" + hex));
            }
            applyPalette(bar);
            miniBar = new WeakReference<>(bar);
        } catch (RuntimeException e) {
            // A cosmetic change must never take the player down.
            Log.w(TAG, "Could not apply the artwork color", e);
        }
    }

    static void onCover(Bitmap art) {
        try {
            Integer color = ArtworkColor.pick(art);
            if (color == null) return;
            cover = art;
            palette = new Palette(color);
            View bar = miniBar.get();
            if (bar != null) applyPalette(bar);
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not read the cover", e);
        }
    }

    private static void applyPalette(View bar) {
        boolean night = isMiniDark(bar);
        int id = bar.getResources().getIdentifier("mini_player_play_btn", "id", bar.getContext().getPackageName());
        View play = bar.findViewById(id);
        // The app picks the icon color by theme, so the button behind it does the same.
        if (play != null) play.setBackgroundTintList(ColorStateList.valueOf(night ? palette.strong : palette.soft));
        // MiniBackground draws a solid backdrop instead. The app still needs its own drawable to be there.
        bar.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
        for (View view : views) {
            if (view instanceof PlayButton) ((PlayButton) view).applyPalette();
            if (view instanceof SmallIconButton) ((SmallIconButton) view).update();
            if (view instanceof SegmentButton) ((SegmentButton) view).update();
            view.postInvalidateOnAnimation();
        }
    }

    /** The app blends player views into the background, which would turn the colored controls white. */
    public static void blend(View view, int layerType, Paint paint) {
        if (containsColors(view)) view.setLayerType(View.LAYER_TYPE_NONE, null);
        else view.setLayerType(layerType, paint);
    }

    private static boolean containsColors(View view) {
        if (view instanceof PlayButton || view instanceof SmallIconButton || view instanceof ToggleStyler) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (containsColors(group.getChildAt(i))) return true;
            }
        }
        return false;
    }

    private static View findParent(View view, String idName) {
        ViewParent parent = view.getParent();
        while (parent instanceof View) {
            View candidate = (View) parent;
            if (candidate.getId() != View.NO_ID) {
                try {
                    if (idName.equals(candidate.getResources().getResourceEntryName(candidate.getId()))) {
                        return candidate;
                    }
                } catch (Resources.NotFoundException ignored) {
                    // Generated ids have no name.
                }
            }
            parent = parent.getParent();
        }
        return null;
    }
}
