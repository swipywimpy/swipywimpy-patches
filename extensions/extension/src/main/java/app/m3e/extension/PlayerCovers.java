package app.m3e.extension;

import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The covers of the player: large, and small on the pages with the queue and the lyrics. Each loads a picture of its own
 * size. One that cannot be loaded would turn into a gray note while it moves to its place, so it borrows the cover that
 * another one shows. Used on the main thread only.
 */
@SuppressWarnings("unused")
public final class PlayerCovers {
    /** The pictures that were loaded for the current song. */
    private static final Map<ImageView, Bitmap> LOADED = new WeakHashMap<>();
    /** The covers on the pages of the player. The mini player has others, which can belong to the songs before and after. */
    private static final Set<ImageView> PAGES = Collections.newSetFromMap(new WeakHashMap<>());
    /** Covers without a picture of their own. */
    private static final Set<ImageView> EMPTY = Collections.newSetFromMap(new WeakHashMap<>());

    private PlayerCovers() {
    }

    public static void onLoaded(ImageView view, Bitmap picture) {
        if (picture == null) return;
        LOADED.put(view, picture);
        EMPTY.remove(view);
        fillAll();
    }

    public static void onFailed(ImageView view) {
        LOADED.remove(view);
        EMPTY.add(view);
        fill(view);
    }

    /** Called right before a page of the player fades in and its cover starts to move. */
    public static void onStart(ImageView view) {
        if (view == null) return;
        PAGES.add(view);
        if (view.getDrawable() != null) return;
        EMPTY.add(view);
        fill(view);
    }

    /** Another cover is needed from now on, so neither the old pictures nor the borrowed ones fit any longer. */
    static void onNewCover() {
        LOADED.clear();
        for (ImageView view : EMPTY) view.setImageDrawable(null);
    }

    static void fillAll() {
        for (ImageView view : new ArrayList<>(EMPTY)) fill(view);
    }

    private static void fill(ImageView view) {
        try {
            if (view.getDrawable() != null) return;
            Bitmap best = null;
            for (Map.Entry<ImageView, Bitmap> entry : LOADED.entrySet()) {
                ImageView other = entry.getKey();
                Bitmap picture = entry.getValue();
                // The app reuses the memory of a picture that is no longer shown.
                if (other == view || !PAGES.contains(other) || !other.isAttachedToWindow() || other.getDrawable() == null || picture.isRecycled()) continue;
                if (best == null || picture.getWidth() > best.getWidth()) best = picture;
            }
            // The other cover can go away at any time, so this one needs a copy.
            Bitmap copy = best != null ? best.copy(Bitmap.Config.ARGB_8888, false) : Playback.currentCover();
            if (copy == null) return;
            view.setVisibility(View.VISIBLE);
            view.setImageDrawable(new BitmapDrawable(view.getResources(), copy));
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.w("AM M3E", "Could not borrow the cover", e);
        }
    }
}
