package app.m3e.extension;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewTreeObserver;

/** Solid backdrop of the mini player, which fades to the color of the next song. */
public class MiniBackground extends View implements ViewTreeObserver.OnPreDrawListener {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ValueAnimator animator;
    private View content;
    private PlayerMorph morph;
    private int target;
    private android.widget.TextView title;
    /** Whether the text is a light one. The app also uses that in light mode, on pages with a color of their own. */
    private boolean dark = M3E.isMiniDark(this);
    private final float coverHeight = dimension("mini_player_thumbnail_height");
    final float coverRadius = dimension("mini_player_thumbnail_radius");

    public MiniBackground(Context context, AttributeSet attrs) {
        super(context, attrs);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        M3E.register(this);
    }

    /** The color of the artist's name on a page with a color of its own: the same as on other pages. */
    public static int artist(int ofPage, int ofApp, boolean dark) {
        int color = M3E.color(dark ? "secondary_label_color_dark" : "secondary_label_color_light");
        return color == 0 ? ofPage : color;
    }

    private float dimension(String name) {
        return getResources().getDimension(getResources().getIdentifier(name, "dimen", getContext().getPackageName()));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        super.onDetachedFromWindow();
    }

    /** The app fades and hides the content while the player opens, so the backdrop follows it. */
    @Override
    public boolean onPreDraw() {
        if (content == null) {
            int id = getResources().getIdentifier("mini_player_content", "id", getContext().getPackageName());
            content = ((View) getParent()).findViewById(id);
            if (content == null) return true;
            morph = PlayerMorph.create(this);
            title = content.findViewById(getResources().getIdentifier("mini_player_title", "id", getContext().getPackageName()));
        }
        if (title != null) {
            boolean light = android.graphics.Color.luminance(title.getCurrentTextColor()) > 0.5f;
            if (light != dark) {
                dark = light;
                M3E.setMiniDark(dark);
                invalidate();
            }
        }
        if (morph != null) morph.apply();
        if (getVisibility() != content.getVisibility()) setVisibility(content.getVisibility());
        // While the player moves, the surface that grows is the backdrop.
        float alpha = morph != null && PlayerMorph.isOpen() ? 0 : content.getAlpha();
        if (getAlpha() != alpha) setAlpha(alpha);
        if (getScaleX() != content.getScaleX()) {
            setPivotX(content.getPivotX());
            setPivotY(content.getPivotY());
            setScaleX(content.getScaleX());
            setScaleY(content.getScaleY());
        }
        return true;
    }

    /** The corners run parallel to those of the cover: its radius, plus the space around it. */
    float radius() {
        float gap = (getHeight() - coverHeight) / 2;
        return Math.min(getHeight() / 2f, coverRadius + Math.max(0, gap));
    }

    int color() {
        updateColor();
        return paint.getColor();
    }

    private void updateColor() {
        int next = dark ? M3E.palette.miniDark : M3E.palette.miniLight;
        if (next == target) return;
        boolean first = target == 0;
        target = next;
        if (animator != null) animator.cancel();
        if (first || !M3E.animationsEnabled()) {
            paint.setColor(next);
            return;
        }
        animator = ValueAnimator.ofObject(new ArgbEvaluator(), paint.getColor(), next);
        animator.setDuration(400);
        animator.addUpdateListener(a -> {
            paint.setColor((int) a.getAnimatedValue());
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        updateColor();
        float radius = radius();
        canvas.drawRoundRect(0, 0, getWidth(), getHeight(), radius, radius, paint);
    }
}
