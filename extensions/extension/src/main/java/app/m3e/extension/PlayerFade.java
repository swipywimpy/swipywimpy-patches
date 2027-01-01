package app.m3e.extension;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.util.Property;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The song, its lyrics and the queue are pages that fade into each other as a whole. All have the same controls in the
 * same place, which would only become dim for a moment. So everything else fades, and the controls change at once.
 */
@SuppressWarnings("unused")
public final class PlayerFade {
    private static final Map<View, Fade> RUNNING = new WeakHashMap<>();
    /** The controls of the page that came last. */
    private static WeakReference<View> last = new WeakReference<>(null);

    private PlayerFade() {
    }

    /** The fade of a page of the player, or nothing for other views. */
    public static ObjectAnimator animator(View page, float from, float to) {
        if (!(page instanceof ViewGroup) || from == to) return null;
        View controls = page.findViewById(id(page, "player_controls"));
        if (controls == null || controls == page || page.getId() == id(page, "player_root")) return null;
        boolean appears = to > from;
        // While reading lyrics the controls hide. Then there is nothing that could stay.
        View before = appears ? last.get() : controls;
        boolean stay = before == null || isShown(before);
        if (appears) last = new WeakReference<>(controls);
        if (!stay) return null;

        Fade old = RUNNING.get(page);
        if (old != null) {
            from = old.value;
            old.animator.cancel();
        }
        Fade fade = new Fade(page, controls, appears);
        fade.set(from);
        fade.animator = ObjectAnimator.ofFloat(fade, Fade.VALUE, from, to);
        fade.animator.addListener(fade);
        RUNNING.put(page, fade);
        return fade.animator;
    }

    private static boolean isShown(View view) {
        for (View at = view; ; ) {
            if (at.getVisibility() != View.VISIBLE || at.getAlpha() < 0.5f || at.getTranslationY() > at.getHeight() / 2f && at.getHeight() > 0) return false;
            ViewParent parent = at.getParent();
            if (!(parent instanceof View) || ((View) parent).getId() == id(view, "player_fragments_host")) return true;
            at = (View) parent;
        }
    }

    private static int id(View view, String name) {
        return view.getResources().getIdentifier(name, "id", view.getContext().getPackageName());
    }

    private static final class Fade extends AnimatorListenerAdapter {
        static final Property<Fade, Float> VALUE = new Property<Fade, Float>(Float.class, "value") {
            @Override
            public Float get(Fade fade) {
                return fade.value;
            }

            @Override
            public void set(Fade fade, Float value) {
                fade.set(value);
            }
        };

        private final View page;
        private final View controls;
        private final List<View> parts = new ArrayList<>();
        private final List<View> layers = new ArrayList<>();
        private final boolean appears;
        private ObjectAnimator animator;
        private float value;

        Fade(View page, View controls, boolean appears) {
            this.page = page;
            this.controls = controls;
            this.appears = appears;
            // Everything beside the way from the page to the controls.
            for (View at = controls; at != page; at = (View) at.getParent()) {
                ViewGroup parent = (ViewGroup) at.getParent();
                for (int i = 0; i < parent.getChildCount(); i++) if (parent.getChildAt(i) != at) parts.add(parent.getChildAt(i));
            }
        }

        void set(float next) {
            value = next;
            for (View part : parts) part.setTransitionAlpha(next);
            // Two of them on top of each other would be too bright, because they let the color behind them through.
            controls.setTransitionAlpha(appears ? 1 : 0);
        }

        @Override
        public void onAnimationStart(Animator animation) {
            for (View part : parts) {
                if (part.getVisibility() != View.VISIBLE || !part.hasOverlappingRendering() || part.getLayerType() != View.LAYER_TYPE_NONE) continue;
                part.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                layers.add(part);
            }
        }

        @Override
        public void onAnimationEnd(Animator animation) {
            for (View part : layers) part.setLayerType(View.LAYER_TYPE_NONE, null);
            layers.clear();
            for (View part : parts) part.setTransitionAlpha(1);
            controls.setTransitionAlpha(1);
            if (RUNNING.get(page) == this) RUNNING.remove(page);
        }
    }
}
