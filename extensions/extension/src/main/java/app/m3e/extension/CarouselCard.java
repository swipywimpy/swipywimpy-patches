package app.m3e.extension;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Sits invisibly in a large picture card and makes it an item of a Material 3 carousel: at the edges of the list, the card
 * shrinks with its corners intact instead of being cut off by the screen. The middle of the picture stays in the middle of
 * what is visible, and texts fade out when they no longer fit. Some cards have a square cover inside: it shrinks to stay
 * whole until it is small, then it blurs into what is behind it, for which this view draws a blurred copy of it behind.
 */
public class CarouselCard extends View implements ViewTreeObserver.OnPreDrawListener {
    /** The "large" shape of Material 3, which the covers have as well, and the space at the edges of the page. */
    private static final int CORNER = 16, EDGE = 20;
    /** Texts are gone at the first and complete at the second part of the full width. */
    private static final float TEXT_GONE = 0.65f, TEXT_FULL = 0.95f;

    private final float dp = getResources().getDisplayMetrics().density;
    private final Rect mask = new Rect();
    private final ViewOutlineProvider outline = new ViewOutlineProvider() {
        @Override
        public void getOutline(View view, Outline outline) {
            outline.setRoundRect(mask, Math.min(CORNER * dp, mask.width() / 2f));
        }
    };
    /** The corners of a cover inside of a card, the least space beside it, and how strong the copy behind it is blurred. */
    private static final float INNER_CORNER = 12, INNER_SPACE = 10, BLUR = 36;
    private final ViewOutlineProvider innerOutline = new ViewOutlineProvider() {
        @Override
        public void getOutline(View view, Outline outline) {
            // It is scaled together with the cover.
            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), INNER_CORNER * dp / Math.max(inner.getScaleX(), 0.1f));
        }
    };
    /** The cover gets no smaller than this, in dp. It blurs from there on, and is gone where it would have had the second size. */
    private static final float INNER_SMALLEST = 56, INNER_GONE = 14, INNER_BLUR = 14;
    /** How much of that has happened, from 0 to 1. */
    private float gone;
    private RenderEffect corners;
    private int cornersWidth, cornersHeight;
    private final Paint shade = new Paint();
    private View inner;
    private ImageView image;
    private Drawable blurred;
    private ViewGroup content;
    private View card;
    /** The direct child of the list, and the list. */
    private View item;
    private ViewGroup list;

    public CarouselCard(Context context, AttributeSet attrs) {
        super(context, attrs);
        setVisibility(GONE);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        content = (ViewGroup) getParent();
        card = (View) content.getParent();
        item = card;
        list = null;
        inner = null;
        View cover = content.findViewById(id("image_and_motion_container"));
        if (cover != null && cover.findViewById(id("image")) instanceof ImageView) {
            inner = cover;
            image = cover.findViewById(id("image"));
            inner.setOutlineProvider(innerOutline);
            inner.setClipToOutline(true);
            gone = 0;
            // Its blur is larger than itself.
            content.setClipChildren(false);
            setVisibility(VISIBLE);
            setRenderEffect(RenderEffect.createBlurEffect(BLUR * dp, BLUR * dp, Shader.TileMode.CLAMP));
        }
        for (ViewParent parent = card.getParent(); parent instanceof View && list == null; parent = parent.getParent()) {
            if (isList(parent)) list = (ViewGroup) parent;
            else item = (View) parent;
        }
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        super.onDetachedFromWindow();
    }

    private int id(String name) {
        return getResources().getIdentifier(name, "id", getContext().getPackageName());
    }

    /** The cover, large enough to fill the card, and darker toward the texts, which are white. */
    @Override
    protected void onDraw(Canvas canvas) {
        int width = getWidth(), height = getHeight();
        if (inner == null || image.getWidth() == 0 || width == 0) return;
        float scale = 1.1f * Math.max(width / (float) image.getWidth(), height / (float) image.getHeight());
        canvas.save();
        canvas.translate(width / 2f, height / 2f);
        canvas.scale(scale, scale);
        canvas.translate(-image.getWidth() / 2f, -image.getHeight() / 2f);
        image.draw(canvas);
        canvas.restore();
        shade.setShader(new LinearGradient(0, height * 0.45f, 0, height * 0.85f, 0x40000000, 0x9E000000, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, height, shade);
    }

    /** Keeps the cover whole while the card gets narrower, and brings it to the middle, where the texts were. */
    private void fitCover(int visible, int width, int height) {
        if (inner == null || inner.getWidth() == 0) return;
        if (image.getDrawable() != blurred) {
            blurred = image.getDrawable();
            invalidate();
            // The app lets some pictures fade in.
            postDelayed(this::invalidate, 500);
        }
        float fitting = visible - 2 * INNER_SPACE * dp, smallest = INNER_SMALLEST * dp;
        float scale = Math.min(1, Math.max(fitting, smallest) / inner.getWidth());
        blurCover(Math.max(0, Math.min(1, (smallest - fitting) / (smallest - INNER_GONE * dp))), scale);
        float way = Math.min(1, (1 - visible / (float) width) / 0.6f);
        float down = way * way * (3 - 2 * way) * ((height - inner.getHeight()) / 2f - inner.getTop());
        if (inner.getScaleX() == scale && inner.getTranslationY() == down) return;
        inner.setScaleX(scale);
        inner.setScaleY(scale);
        inner.setTranslationY(down);
        inner.invalidateOutline();
    }

    /** The shape of the cover, which has one size for as long as it is blurred. */
    private RenderEffect roundCorners(float scale) {
        int width = inner.getWidth(), height = inner.getHeight();
        if (corners == null || cornersWidth != width || cornersHeight != height) {
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            float round = INNER_CORNER * dp / scale;
            new Canvas(bitmap).drawRoundRect(0, 0, width, height, round, round, new Paint(Paint.ANTI_ALIAS_FLAG));
            corners = RenderEffect.createShaderEffect(new BitmapShader(bitmap, Shader.TileMode.DECAL, Shader.TileMode.DECAL));
            cornersWidth = width;
            cornersHeight = height;
        }
        return corners;
    }

    private void blurCover(float amount, float scale) {
        if (amount == gone) return;
        float radius = INNER_BLUR * dp * amount / scale;
        // The corners have to be cut before the blur, and not out of it.
        boolean blurs = radius >= 0.5f;
        inner.setClipToOutline(!blurs);
        if (blurs) {
            RenderEffect cover = RenderEffect.createBlendModeEffect(roundCorners(scale), RenderEffect.createOffsetEffect(0, 0), BlendMode.SRC_IN);
            inner.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, cover, Shader.TileMode.DECAL));
        } else {
            inner.setRenderEffect(null);
        }
        gone = amount;
        inner.setTransitionAlpha(1 - amount * amount * (3 - 2 * amount));
    }

    static boolean isList(Object view) {
        for (Class<?> type = view.getClass(); type != null; type = type.getSuperclass()) {
            if (type.getName().equals("androidx.recyclerview.widget.RecyclerView")) return true;
        }
        return false;
    }

    @Override
    public boolean onPreDraw() {
        int width = card.getWidth(), height = card.getHeight();
        if (list == null || width == 0) return true;
        int start = item.getLeft() + Math.round(item.getTranslationX()) + (item == card ? 0 : card.getLeft());
        // The row begins below its heading, and ends below the profile picture.
        int edge = Math.round((EDGE + ShiftedItem.INSET) * dp);
        int left = Math.min(Math.max(edge - start, 0), width);
        int right = Math.max(Math.min(list.getWidth() - edge - start, width), left);
        fitCover(right - left, width, height);
        if (card.getOutlineProvider() != outline) {
            card.setOutlineProvider(outline);
            card.setClipToOutline(true);
            // White, because the picture is dark at the bottom in both themes. The mask of the card limits it.
            View pressed = content.isClickable() ? content : card;
            pressed.setForeground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, new ColorDrawable(Color.WHITE)));
        } else if (mask.left == left && mask.right == right && mask.bottom == height) {
            fadeTexts((right - left) / (float) width);
            return true;
        }
        mask.set(left, 0, right, height);
        card.invalidateOutline();
        // An empty outline would not hide anything.
        card.setAlpha(right > left ? 1 : 0);
        content.setTranslationX((left + right - width) / 2f);
        fadeTexts((right - left) / (float) width);
        return true;
    }

    private void fadeTexts(float visible) {
        float alpha = Math.max(0, Math.min(1, (visible - TEXT_GONE) / (TEXT_FULL - TEXT_GONE)));
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            // Not setAlpha, because the app uses that for one of the texts.
            if (child instanceof TextView && child.getTransitionAlpha() != alpha) child.setTransitionAlpha(alpha);
        }
    }
}
