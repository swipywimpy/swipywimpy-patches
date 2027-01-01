package app.m3e.extension;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.lang.reflect.Field;

/**
 * Holds the search field of a playlist, which shows up when its page is pulled down. There it looks like the buttons above it:
 * the page blurred, under their color. While someone searches, it takes the place of the buttons, in the colors of the playlist.
 */
public class ListSearch extends FrameLayout implements ViewTreeObserver.OnPreDrawListener {
    /** Between the buttons and the field, in dp. */
    private static final float GAP = 8;
    /** How strong the blur is, in dp, and how much of it the color covers. */
    private static final float BLUR = 20, GLASS = 0.7f;

    private final float density = getResources().getDisplayMetrics().density;
    private final RenderNode glass = new RenderNode("m3e_list_search");
    private final Path shape = new Path();
    private final int[] place = new int[2], pagePlace = new int[2];
    /** Only the field over a large picture moves like this. The other one is part of the page. */
    private boolean floats, hasGap;
    /** Where the app wants this to be. */
    private float moved;
    private View field;
    private TextView hint;
    private ImageView icon;
    private RenderNode page;
    private int hintColor, ownColor;
    /** Where the glass was drawn, and for how much of the way to a search. The view is not drawn again by itself when these change. */
    private float drawnX = Float.NaN, drawnY, drawnSearching;
    private ColorStateList iconColor, ownIconColor;

    public ListSearch(Context context, AttributeSet attrs) {
        super(context, attrs);
        glass.setRenderEffect(RenderEffect.createBlurEffect(BLUR * density, BLUR * density, Shader.TileMode.CLAMP));
    }

    private int id(String name) {
        return getResources().getIdentifier(name, "id", getContext().getPackageName());
    }

    /** The same layout is also used to choose songs, where there are no buttons. A place where it is used gives it another id. */
    private void identify() {
        if (hasGap || getId() == NO_ID) return;
        floats = getId() == id("uber_search_filter");
        hasGap = floats || getId() == id("non_uber_search_filter");
    }

    private int gap() {
        return hasGap ? Math.round(GAP * density) : 0;
    }

    /** The app gives the height of the bar with the buttons. */
    @Override
    public void setPadding(int left, int top, int right, int bottom) {
        identify();
        super.setPadding(left, top + gap(), right, bottom);
    }

    /** What the app reads here it also gives back. */
    @Override
    public int getPaddingTop() {
        return super.getPaddingTop() - gap();
    }

    /** For a search, the app moves the field up into the middle of the bar, and does not know about the gap. */
    @Override
    public void setTranslationY(float value) {
        moved = value;
        super.setTranslationY(value - gap() * searching());
    }

    @Override
    public float getTranslationY() {
        return moved;
    }

    /** From 0 to 1 while the field moves to the place of the buttons. */
    private float searching() {
        if (field == null || field.getHeight() == 0) return moved < 0 ? 1 : 0;
        TypedValue size = new TypedValue();
        float bar = getContext().getTheme().resolveAttribute(android.R.attr.actionBarSize, size, true)
                ? size.getDimension(getResources().getDisplayMetrics()) : 56 * density;
        return Math.max(0, Math.min(1, -moved * 2 / (bar + field.getHeight())));
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        field = findViewById(id("collection_search_view_content"));
        hint = findViewById(id("dummyView"));
        icon = findViewById(id("icon_search"));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        identify();
        if (!hasGap || field == null || hint == null || icon == null) return;
        page = floats ? findPage() : null;
        if (colored()) getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        page = null;
        super.onDetachedFromWindow();
    }

    /** Without a large picture, there is nothing to blur, and the field keeps the color of the buttons during a search. */
    private boolean colored() {
        return page != null || hasGap && !floats;
    }

    /** The app keeps a drawing of the page next to this, to blur it in other places. */
    private RenderNode findPage() {
        ViewParent parent = getParent();
        View target = parent instanceof ViewGroup ? ((ViewGroup) parent).findViewById(id("blur_target")) : null;
        if (target == null) return null;
        try {
            for (Field field : target.getClass().getDeclaredFields()) {
                if (field.getType() != RenderNode.class) continue;
                field.setAccessible(true);
                target.getLocationInWindow(pagePlace);
                return (RenderNode) field.get(target);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w("AM M3E", "The page behind the search field is not there", e);
        }
        return null;
    }

    /** At rest, the texts have the color of the buttons. The app sets its own at many times, and gets them back for a search. */
    @Override
    public boolean onPreDraw() {
        if (getVisibility() != VISIBLE || !colored()) return true;
        Drawable background = field.getBackground();
        float searching = floats ? searching() : 0;
        if (background != null) {
            int alpha = Math.round(255 * searching);
            if (background.getAlpha() != alpha) background.setAlpha(alpha);
            if (searching == 0 && background.getColorFilter() != null) background.setColorFilter(null);
        }
        field.getLocationInWindow(place);
        if (place[0] != drawnX || place[1] != drawnY || searching != drawnSearching) invalidate();
        if (searching == 0) {
            int color = floats ? PlainButtons.isPageDark() ? Color.WHITE : Color.BLACK : M3E.color("m3e_on_surface");
            if (hint.getCurrentTextColor() != color) {
                hintColor = hint.getCurrentTextColor();
                hint.setTextColor(color);
            }
            if (icon.getImageTintList() != ownIconColor || ownIconColor == null || ownColor != color) {
                if (icon.getImageTintList() != ownIconColor) iconColor = icon.getImageTintList();
                icon.setImageTintList(ownIconColor = ColorStateList.valueOf(color));
            }
            ownColor = color;
        } else if (ownColor != 0) {
            if (hint.getCurrentTextColor() == ownColor) hint.setTextColor(hintColor);
            if (icon.getImageTintList() == ownIconColor) icon.setImageTintList(iconColor);
            ownColor = 0;
        }
        return true;
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long time) {
        if (child == field && colored() && canvas.isHardwareAccelerated()) drawGlass(canvas, floats ? 1 - searching() : 1);
        return super.drawChild(canvas, child, time);
    }

    private void drawGlass(Canvas canvas, float amount) {
        int width = field.getWidth(), height = field.getHeight();
        if (width == 0 || height == 0) return;
        field.getLocationInWindow(place);
        drawnX = place[0];
        drawnY = place[1];
        drawnSearching = 1 - amount;
        if (amount <= 0) return;
        if (floats && page.hasDisplayList()) blurPage(width, height, amount);
        int saved = canvas.save();
        canvas.translate(field.getX(), field.getY());
        shape.rewind();
        shape.addRoundRect(0, 0, width, height, height / 2f, height / 2f, Path.Direction.CW);
        canvas.clipPath(shape);
        if (floats && page.hasDisplayList()) canvas.drawRenderNode(glass);
        // The buttons have the color of the page. If it has none, they have those of the dark theme over a picture.
        int color = PlainButtons.pageColor(floats ? getContext().getColor(android.R.color.system_accent2_700) : M3E.color("m3e_secondary_container"));
        canvas.drawColor(color & 0xFFFFFF | Math.round(255 * GLASS * amount) << 24);
        canvas.restoreToCount(saved);
    }

    private void blurPage(int width, int height, float amount) {
        // More than can be seen, so that the blur has something to work with at the edges.
        int around = Math.round(2 * BLUR * density);
        glass.setPosition(-around, -around, width + around, height + around);
        RecordingCanvas recording = glass.beginRecording(width + 2 * around, height + 2 * around);
        try {
            recording.translate(around + pagePlace[0] - place[0], around + pagePlace[1] - place[1]);
            recording.drawRenderNode(page);
        } finally {
            glass.endRecording();
        }
        glass.setAlpha(amount);
    }
}
