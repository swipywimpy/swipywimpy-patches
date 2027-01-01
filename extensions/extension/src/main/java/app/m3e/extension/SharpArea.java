package app.m3e.extension;

import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewParent;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The top buttons and the search field, which are part of the page but must not be blurred with it. Compose calls this with
 * their coordinates, and the patch gives it the interface for that.
 */
public final class SharpArea {
    /** What Compose knows a button by, with the view of its screen. The coordinates follow the button. */
    private static final Map<Object, WeakReference<View>> AREAS = new WeakHashMap<>();
    /** Buttons that are closer than this are joined, in dp. */
    private static final float JOINED = 6;

    /** The same for what stays below them. Nothing scrolls there, so the blur ends above it. */
    private static final Map<Object, WeakReference<View>> LIMITS = new WeakHashMap<>();

    private final WeakReference<View> screen;
    private final boolean isLimit;

    private SharpArea(View screen, boolean isLimit) {
        this.screen = new WeakReference<>(screen);
        this.isLimit = isLimit;
    }

    /** The view is that of the screen which is being composed. */
    @SuppressWarnings("unused")
    public static Object of(Object view) {
        return new SharpArea(view instanceof View ? (View) view : null, false);
    }

    /** For the tabs of the search, by what happens on a click. */
    @SuppressWarnings("unused")
    public static Object limit(Object view, Object click) {
        return new SharpArea(view instanceof View && SearchTabs.isPinned(click) ? (View) view : null, true);
    }

    @SuppressWarnings("unused")
    public Object invoke(Object coordinates) {
        if (screen.get() != null) (isLimit ? LIMITS : AREAS).put(coordinates, screen);
        return null;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SharpArea && ((SharpArea) other).isLimit == isLimit && ((SharpArea) other).screen.get() == screen.get();
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(screen.get());
    }

    /** Where they are now, inside of a view. */
    static List<RectF> in(View host) {
        return find(AREAS, host);
    }

    /** How far down the page may be blurred. */
    static float limit(View host) {
        float limit = host.getHeight();
        if (!LIMITS.isEmpty()) for (RectF area : find(LIMITS, host)) limit = Math.min(limit, area.top);
        return limit;
    }

    /** While one page opens over another, both are there. */
    private static boolean isInside(View view, View host) {
        for (ViewParent parent = view.getParent(); parent != null; parent = parent.getParent()) {
            if (parent == host) return true;
        }
        return false;
    }

    private static List<RectF> find(Map<Object, WeakReference<View>> areas, View host) {
        List<RectF> found = new ArrayList<>();
        int[] place = new int[2];
        host.getLocationOnScreen(place);
        for (Iterator<Map.Entry<Object, WeakReference<View>>> all = areas.entrySet().iterator(); all.hasNext(); ) {
            Map.Entry<Object, WeakReference<View>> area = all.next();
            View view = area.getValue().get();
            if (view == null || !ComposeState.isAttached(area.getKey())) {
                all.remove();
                continue;
            }
            if (!view.isShown() || !isInside(view, host)) continue;
            long position = ComposeState.position(area.getKey()), size = ComposeState.size(area.getKey());
            float x = Float.intBitsToFloat((int) (position >> 32)) - place[0], y = Float.intBitsToFloat((int) position) - place[1];
            float width = (int) (size >> 32), height = (int) size;
            // Only what is at the top. Buttons of this kind can also be further down on a page.
            if (width > 0 && height > 0 && y >= 0 && y + height < host.getHeight() / 5f && x < host.getWidth() && x + width > 0) {
                found.add(new RectF(x, y, x + width, y + height));
            }
        }
        return found;
    }

    /** Their shapes: round, with sharper corners between two that are joined. */
    static void outline(List<RectF> areas, float density, Path path) {
        path.rewind();
        float inner = ButtonShape.INNER * density;
        for (RectF area : areas) {
            float round = area.height() / 2, left = round, right = round;
            for (RectF other : areas) {
                if (other == area || Math.abs(other.top - area.top) > density) continue;
                if (Math.abs(area.left - other.right) < JOINED * density) left = inner;
                if (Math.abs(other.left - area.right) < JOINED * density) right = inner;
            }
            path.addRoundRect(area, new float[]{left, left, right, right, right, right, left, left}, Path.Direction.CW);
        }
    }
}
