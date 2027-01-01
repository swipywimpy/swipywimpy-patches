package app.m3e.extension;

import android.animation.ArgbEvaluator;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;

import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.Set;

/**
 * Lets the mini player, or the round cover beside the tab bar, grow into the full player as one solid surface. The app
 * moves the sheet, the cover and the lyrics. This gives the sheet its shape and its backdrop, just before it is drawn.
 */
@SuppressWarnings("unused")
public final class PlayerMorph extends ViewOutlineProvider {
    /** The part of the way at which the surface has the size of the player. */
    private static final float PILL_PART = 0.35f, COVER_PART = 0.5f;
    /** The part of the way at which the text and buttons of the mini player are gone. The app shows the player from there. */
    private static final float FADE_PART = 0.13f;
    /** The part of the way at which the round cover has become a square one. The app's backdrop would cover it from there. */
    private static final float SHAPE_PART = FADE_PART;
    /** Until this part of the way, the surface only stays around the round cover. */
    private static final float ALONE_PART = 0.08f;
    /** The part of the way between which the text around the cover appears. Before that, the round cover is on its way past it. */
    private static final float TEXT_FROM = 0.4f, TEXT_TO = 0.62f;

    /** How long a slide may take, in milliseconds. It ends as soon as the spring is at rest, which is much sooner. */
    private static final int LONGEST_SLIDE = 1000;
    /** The app has a lot to prepare when the player opens. Up to this much is waited for, in parts of the slide. */
    private static final float SPARE = 0.6f;
    /** Makes a sheet that was let go arrive before it has slowed down completely. */
    private static final float LANDING = 1.005f, OPEN_LANDING = 1.02f;
    /** The mini player never lands faster than this, in dp per second. It sinks by about a fortieth of that. */
    private static final float FASTEST_LANDING = 200;

    /** The spring never does more than this in one frame. */
    private static final float LONGEST_STEP = 0.034f;

    /** From 0, a mini player, to 1, the full player. */
    private static float progress;
    /** Whether a finger is on the screen, and whether the player has been open since then. */
    private static boolean touching, gripped;
    /** The cover that the app moves. */
    private static WeakReference<View> movingArt = new WeakReference<>(null);
    /** Whether the sheet moves by itself, all the way. A sheet that was dragged has a speed already. */
    private static boolean spring;
    /** Where a finger let go of the sheet. */
    private static float releasedAt;
    /** Whether the sheet closes by itself, and how long the slide may take, in seconds. */
    private static boolean closing;
    private static float slideTime;
    /** How fast the player moves, in parts of its way per second, and for how long it would have been at its end. */
    private static float rate, landedFor;
    /** How far the slide is in time, and how much of that the spring has got. */
    private static float seen, played;

    private final MiniBackground mini;
    private final View root, panel, sheet, coordinator, thumbnail, text;
    /** The moving picture of some albums, which fills the full player instead of a cover. */
    private final View motion;
    private boolean motionClips;
    private final Backdrop backdrop = new Backdrop();
    private final ArgbEvaluator colors = new ArgbEvaluator();
    private final RectF surface = new RectF(), artPlace = new RectF(), picturePlace = new RectF(), motionPlace = new RectF();
    private final int[] place = new int[2];
    private final float finalRadius, dp;
    /** The round cover in the window, if that is where the player comes from. */
    private RectF cover;
    private float radius;
    private boolean active;
    private final Bounce bounce = new Bounce(this::sink);
    /** How far down the mini player, or the round cover, is from where it is in the full player. */
    private float wayDown;
    /** How far the sheet moves, all the way. */
    private float way;
    /** What is on the full player, but not its background, goes a little too far when it opens. */
    private final Bounce arrival = new Bounce(Spring.OPENING, this::rise);
    /** What is held back while the cover passes. */
    private final Set<View> held = new HashSet<>();

    private PlayerMorph(MiniBackground mini, View root) {
        this.mini = mini;
        this.root = root;
        panel = (View) mini.getParent();
        thumbnail = root.findViewById(id(root, "video_surface_container"));
        text = root.findViewById(id(root, "miniplayer_text_container"));
        motion = root.findViewById(id(root, "motion_switcher"));
        sheet = parent(root, "player_sheet_container");
        coordinator = parent(root, "player_coordinator");
        dp = root.getResources().getDisplayMetrics().density;
        finalRadius = root.getResources().getDimension(
                root.getResources().getIdentifier("player_sheet_corner_radius", "dimen", root.getContext().getPackageName()));
    }

    /** Returns nothing on screens that have the mini player, but not this kind of sheet. */
    static PlayerMorph create(MiniBackground mini) {
        View root = parent(mini, "player_root");
        if (root == null) return null;
        PlayerMorph morph = new PlayerMorph(mini, root);
        return morph.thumbnail == null || morph.sheet == null || morph.coordinator == null ? null : morph;
    }

    private static int id(View view, String name) {
        return view.getResources().getIdentifier(name, "id", view.getContext().getPackageName());
    }

    private static View parent(View view, String name) {
        int id = id(view, name);
        while (view != null && view.getId() != id) view = view.getParent() instanceof View ? (View) view.getParent() : null;
        return view;
    }

    /** Called before the app moves its views. */
    public static void onSlide(float offset, View art) {
        progress = clamp(offset);
        if (touching && isOpen()) gripped = true;
        onArt(art);
    }

    /** Called when the app has found the cover to move. */
    public static void onArt(View art) {
        if (art != null && art != movingArt.get()) movingArt = new WeakReference<>(art);
    }

    static boolean isOpen() {
        return progress > 0;
    }

    /** Called with every touch on the screen, before and after it reaches the views. */
    public static void onTouch(MotionEvent event, boolean handled) {
        int action = event.getActionMasked();
        if (!handled) {
            if (action == MotionEvent.ACTION_DOWN) {
                touching = true;
                gripped = isOpen();
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            touching = false;
            if (!gripped) return;
            gripped = false;
            FloatingBar.onPlayerReleased();
        }
    }

    /** Whether a finger has the player, even if that is closed already. Its place on the screen must not change until then. */
    static boolean isHeld() {
        return gripped;
    }

    /** Called when a view starts to slide to a place, but not when a finger lets go of it. */
    public static void onSlideTo(View view) {
        seen = played = 0;
        rate = landedFor = 0;
        closing = progress == 1;
        spring = (progress == 0 || progress == 1) && view.getId() == id(view, "player_sheet_container");
    }

    public static void onRelease() {
        spring = false;
        releasedAt = progress;
        rate = landedFor = 0;
    }

    public static int duration(int normal) {
        int time = spring ? LONGEST_SLIDE : normal;
        slideTime = time / 1000f;
        return time;
    }

    /** The timing of everything that slides. Only the player gets a spring. */
    public static float interpolate(float fraction) {
        if (spring) {
            // Without this, the motion would be half over when the first frame of it is drawn.
            played = Math.max(played + Math.min(LONGEST_STEP, Math.max(0, fraction - seen)), fraction - SPARE);
            seen = fraction;
            if (closing) {
                float time = played * slideTime, arrival = Spring.CLOSING.arrival();
                landedFor = Math.max(0, time - arrival);
                rate = Spring.CLOSING.speed(Math.min(time, arrival));
                return time >= arrival ? 1 : Spring.CLOSING.getInterpolation(time * 1000 / Spring.CLOSING.duration);
            }
            float time = played * slideTime, end = Spring.OPENING.arrival();
            landedFor = Math.max(0, time - end);
            rate = Spring.OPENING.speed(Math.min(time, end));
            return time >= end ? 1 : Spring.OPENING.getInterpolation(time * 1000 / Spring.OPENING.duration);
        }
        float left = fraction - 1;
        float part = left * left * left * left * left + 1;
        // It arrives with some speed left, which the mini player or the full one catches.
        boolean opens = progress >= releasedAt;
        float covered = opens ? 1 - releasedAt : releasedAt, landing = opens ? OPEN_LANDING : LANDING;
        double end = 1 - Math.pow(1 - 1 / landing, 0.2);
        landedFor = (float) Math.max(0, fraction - end) * slideTime;
        rate = slideTime == 0 ? 0 : (float) (covered * landing * 5 * Math.pow(1 - Math.min(fraction, end), 4) / slideTime);
        return Math.min(1, part * landing);
    }

    /** Called before every frame. */
    void apply() {
        if (progress == 0 || progress == 1) {
            if (active) finish();
            return;
        }
        if (!active) {
            active = true;
            bounce.stop();
            arrival.stop();
            cover = FloatingBar.coverPlace();
            FloatingBar.onPlayerOpens();
            root.setBackground(backdrop);
            root.setOutlineProvider(this);
            root.setClipToOutline(true);
            clipCover(false);
            if (motion != null) motionClips = motion.getClipToOutline();
        }
        coordinator.setTranslationY(0);
        coordinator.setTransitionAlpha(1);
        root.getLocationInWindow(place);
        View art = movingArt.get();
        if (art != null && (art.getWidth() == 0 || !art.isAttachedToWindow())) art = null;
        View content = (View) thumbnail.getParent();
        // Where the cover is in the mini player.
        float size = thumbnail.getHeight();
        // Videos are wider than covers, except in the round one.
        float wide = cover == null ? thumbnail.getWidth() : size;
        float x = panel.getLeft() + content.getLeft() + thumbnail.getLeft();
        float y = panel.getTop() + content.getTop() + thumbnail.getTop();
        FloatingBar.slide(progress);
        way = wayDown = sheet.getTop() / (1 - progress);
        // Starts and ends slowly.
        float grown = smooth(progress / (cover == null ? PILL_PART : COVER_PART));
        // The app moves the cover too, but computes its place from the size it had one frame ago, so that it falls behind.
        float fromX = x + wide / 2, fromY = y + size / 2;
        if (cover != null) {
            fromX = cover.centerX() - place[0];
            fromY = cover.centerY() - place[1];
        }
        if (art == null) {
            artPlace.set(fromX - wide / 2, fromY - size / 2, fromX + wide / 2, fromY + size / 2);
        } else {
            float toX = art.getWidth() / 2f, toY = art.getHeight() / 2f;
            for (View view = art; view != root && view != null; view = view.getParent() instanceof View ? (View) view.getParent() : null) {
                toX += view.getLeft();
                toY += view.getTop();
            }
            locate(art);
            // Sideways it keeps up with a surface that grows out of the corner, or else it would end up at one side of that.
            float moveX = mix(fromX, toX, cover == null ? progress : grown) - artPlace.centerX();
            if (cover != null) wayDown = cover.centerY() - toY;
            // The sheet takes the mini player along, but not the round cover.
            float moveY = mix(fromY, cover == null ? toY : toY - sheet.getTop(), progress) - artPlace.centerY();
            art.setTranslationX(art.getTranslationX() + moveX);
            art.setTranslationY(art.getTranslationY() + moveY);
            artPlace.offset(moveX, moveY);
        }

        float start;
        int color = mini.color();
        if (cover == null) {
            surface.set(mini.getLeft(), mini.getTop(), mini.getRight(), mini.getBottom());
            surface.offset(panel.getLeft(), panel.getTop());
            // A cover that gets big soon does not fit into the mini player for long.
            float gap = (mini.getHeight() - size) / 2;
            surface.right = Math.max(surface.right, artPlace.right + gap);
            surface.bottom = Math.max(surface.bottom, artPlace.bottom + gap);
            start = mini.radius();
        } else {
            // The surface stays around the cover. That of a video has to become wide first.
            surface.set(artPlace);
            float narrow = Math.max(0, artPlace.width() - artPlace.height()) / 2 * (1 - smooth(progress / SHAPE_PART));
            surface.inset(narrow, 0);
            float gap = (cover.height() - size) / 2;
            surface.inset(-gap, -gap);
            start = cover.height() / 2;
            // The cover moves sideways first. The surface begins to reach for the edges of the screen a little later.
            grown = smooth((progress - ALONE_PART) / (COVER_PART - ALONE_PART));
            color = (int) colors.evaluate(grown, FloatingBar.containerColor(), color);
        }
        // The lower corners end up below the screen.
        surface.set(mix(surface.left, 0, grown), mix(surface.top, 0, grown), mix(surface.right, root.getWidth(), grown),
                mix(surface.bottom, root.getHeight() - sheet.getTop() + finalRadius, grown));
        radius = mix(start, finalRadius, grown);

        float shaped = cover == null ? 1 : smooth(progress / SHAPE_PART);
        boolean moving = hasMotion(art);
        if (moving) moveMotion(grown, shaped);
        // The app's cover cannot have this shape. It takes over when both look the same.
        if (art != null) art.setAlpha(shaped < 1 || moving ? 0 : 1);
        RectF shownPlace = moving ? motionPlace : artPlace;
        picturePlace.set(shownPlace);
        if (cover != null) {
            // The round cover is larger than the one in the mini player, and smaller while a finger presses it.
            float more = (cover.height() - size) / 2 - FloatingBar.COVER_GAP * dp;
            picturePlace.inset(-more * (1 - shaped), -more * (1 - shaped));
            picturePlace.inset(Math.max(0, picturePlace.width() - picturePlace.height()) / 2 * (1 - shaped), 0);
            float less = (1 - FloatingBar.coverScale()) / 2 * (1 - shaped);
            surface.inset(surface.width() * less, surface.height() * less);
            picturePlace.inset(picturePlace.width() * less, picturePlace.height() * less);
        }
        root.invalidateOutline();
        backdrop.update(color, shaped);
        if (cover != null && art != null) holdBack(art, clamp((progress - TEXT_FROM) / (TEXT_TO - TEXT_FROM)));
        panel.setAlpha(cover == null ? 1 : 0);
        if (cover == null) {
            // The app fades all of it at once, which would also cut off a cover that has grown out of it.
            content.setAlpha(1);
            fadeBeside(1 - clamp(progress / FADE_PART));
        }
        // The moving cover lies in the same place, but is not always there from the first frame on.
        thumbnail.setAlpha(1 - clamp((progress - ALONE_PART) / (FADE_PART - ALONE_PART)));
        if (cover == null) {
            // Both can be seen for a moment, so the small one goes along. The text makes room for them.
            follow(shownPlace.left - x, shownPlace.top - y, shownPlace.width() / wide, Math.max(0, shownPlace.right - x - wide));
        }
    }

    /** The app shows either the moving picture or the cover. The other pages of the player have a small cover instead. */
    private boolean hasMotion(View art) {
        return motion != null && art != null && art.getId() == id(root, "fullplayerSongImage")
                && motion.getVisibility() == View.VISIBLE && motion.getAlpha() > 0.5f && motion.getWidth() > 0;
    }

    /** The app lets it grow until the player is open. But it has to fill the surface, which is as wide as the screen sooner. */
    private void moveMotion(float grown, float shaped) {
        float width = mix(artPlace.width(), root.getWidth(), grown);
        float left = mix(artPlace.left, 0, grown), top = mix(artPlace.top, 0, grown), scale = width / motion.getWidth();
        motionPlace.set(left, top, left + width, top + width);
        motion.setPivotX(0);
        motion.setPivotY(0);
        motion.setScaleX(scale);
        motion.setScaleY(scale);
        motion.setTranslationX(left - motion.getLeft());
        motion.setTranslationY(top - motion.getTop());
        // In the end, the surface has the corners.
        motion.setClipToOutline(motionClips && grown < 0.95f);
        motion.setTransitionAlpha(clamp(shaped * 2 - 1));
    }

    /** The small cover grows out of the mini player, which would cut it off. */
    private void clipCover(boolean clip) {
        ((ViewGroup) thumbnail.getParent()).setClipChildren(clip);
        ((ViewGroup) panel).setClipChildren(clip);
        // The space at its sides also makes it cut off what is below it.
        ((ViewGroup) thumbnail.getParent()).setClipToPadding(clip);
    }

    /** Fades what is beside the cover in the mini player. */
    private void fadeBeside(float alpha) {
        ViewGroup content = (ViewGroup) thumbnail.getParent();
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            if (child != thumbnail) child.setAlpha(alpha);
        }
    }

    private void follow(float moveX, float moveY, float scale, float aside) {
        thumbnail.setPivotX(0);
        thumbnail.setPivotY(0);
        thumbnail.setScaleX(scale);
        thumbnail.setScaleY(scale);
        thumbnail.setTranslationX(moveX);
        thumbnail.setTranslationY(moveY);
        if (text == null) return;
        text.setTranslationX(aside);
        // It must not get under the buttons, which stay.
        text.setClipBounds(aside == 0 ? null : new Rect(0, 0, Math.max(0, Math.round(text.getWidth() - aside)), text.getHeight()));
    }

    /** Finds where a view is drawn on the surface. */
    private void locate(View view) {
        artPlace.set(0, 0, view.getWidth(), view.getHeight());
        while (view != root) {
            view.getMatrix().mapRect(artPlace);
            artPlace.offset(view.getLeft(), view.getTop());
            if (!(view.getParent() instanceof View)) return;
            view = (View) view.getParent();
            artPlace.offset(-view.getScrollX(), -view.getScrollY());
        }
    }

    /** Fades everything beside the cover, on top of what the app does with it. */
    private void holdBack(View art, float alpha) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        int host = id(root, "player_fragments_host");
        View view = art;
        while (view.getParent() instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) view.getParent();
            if (parent == root || parent.getId() == host) break;
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (child == view) continue;
                child.setTransitionAlpha(alpha);
                held.add(child);
            }
            view = parent;
        }
    }

    private void sink(float distance) {
        panel.setTranslationY(distance);
    }

    private void rise(float distance) {
        View content = root.findViewById(id(root, "player_fragments_host"));
        if (content != null) content.setTranslationY(-distance);
    }

    private void finish() {
        boolean round = cover != null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) for (View view : held) view.setTransitionAlpha(1);
        held.clear();
        active = false;
        cover = null;
        root.setClipToOutline(false);
        root.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        root.setBackground(null);
        View art = movingArt.get();
        if (art != null) art.setAlpha(hasMotion(art) ? 0 : 1);
        if (motion != null) {
            motion.setScaleX(1);
            motion.setScaleY(1);
            motion.setTransitionAlpha(1);
            motion.setClipToOutline(motionClips);
        }
        thumbnail.setAlpha(1);
        follow(0, 0, 1, 0);
        clipCover(true);
        ((View) thumbnail.getParent()).setAlpha(1 - progress);
        fadeBeside(1);
        panel.setAlpha(1 - progress);
        float speed = rate * wayDown, barSpeed = rate * FloatingBar.wayUp();
        float openSpeed = rate * way;
        rate = 0;
        if (progress != 0) {
            arrival.start(openSpeed, landedFor);
            return;
        }
        FloatingBar.onPlayerClosed();
        // It goes on where the sheet stops, so that both look like one movement.
        speed = Math.min(speed, FASTEST_LANDING * dp);
        FloatingBar.settle(Math.min(barSpeed, FASTEST_LANDING * dp), landedFor);
        if (round) FloatingBar.bounce(speed, landedFor);
        else bounce.start(speed, landedFor);
    }

    private static float clamp(float value) {
        return Math.max(0, Math.min(1, value));
    }

    private static float smooth(float value) {
        float part = clamp(value);
        return part * part * (3 - 2 * part);
    }

    private static float mix(float from, float to, float part) {
        return from + (to - from) * part;
    }

    @Override
    public void getOutline(View view, Outline outline) {
        outline.setRoundRect(Math.round(surface.left), Math.round(surface.top), Math.round(surface.right),
                Math.round(surface.bottom), Math.min(radius, Math.min(surface.width(), surface.height()) / 2));
    }

    /** The color of the surface, and the round cover on it while that becomes a square one. */
    private final class Backdrop extends ColorDrawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint picture = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Path path = new Path(), part = new Path();
        private final PathMeasure measure = new PathMeasure();
        private final Matrix matrix = new Matrix();
        private final RectF bounds = new RectF();
        /** From 0, a flower, to 1, a rectangle with round corners. */
        private float shaped;

        void update(int color, float shaped) {
            this.shaped = shaped;
            setColor(color);
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            if (shaped >= 1) {
                super.draw(canvas);
                return;
            }
            bounds.set(surface);
            shape(radius);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(getColor());
            canvas.drawPath(path, paint);

            Bitmap bitmap = M3E.cover;
            if (bitmap != null) {
                BitmapShader shader = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                float scale = Math.max(picturePlace.width() / bitmap.getWidth(), picturePlace.height() / bitmap.getHeight());
                matrix.setScale(scale, scale);
                matrix.postTranslate(picturePlace.centerX() - bitmap.getWidth() * scale / 2, picturePlace.centerY() - bitmap.getHeight() * scale / 2);
                shader.setLocalMatrix(matrix);
                picture.setShader(shader);
                bounds.set(picturePlace);
                // The corners that the app gives it are the same in the mini player and in the full one.
                shape(mini.coverRadius);
                canvas.drawPath(path, picture);
            }

            // The progress around the edge does not vanish at once either.
            bounds.set(surface);
            bounds.inset(2 * dp, 2 * dp);
            shape(radius);
            measure.setPath(path, true);
            part.rewind();
            measure.getSegment(0, measure.getLength() * Playback.progress(), part, true);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3.5f * dp);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(M3E.isNight(root) ? M3E.palette.primary : M3E.palette.strong);
            paint.setAlpha(Math.round(255 * clamp(1 - shaped * 2)));
            canvas.drawPath(part, paint);
        }

        /** Something between a flower and a rectangle with round corners, inside of the bounds. */
        private void shape(float corner) {
            float halfWidth = bounds.width() / 2, halfHeight = bounds.height() / 2;
            float round = Math.min(corner, Math.min(halfWidth, halfHeight));
            path.rewind();
            for (int i = 0; i < 360; i++) {
                double angle = i / 180.0 * Math.PI, sin = Math.sin(angle), cos = Math.cos(angle);
                double flower = FloatingBar.flower(angle), edge = edge(Math.abs(sin), Math.abs(cos), halfWidth, halfHeight, round);
                float x = bounds.centerX() + mix((float) (halfWidth * flower * sin), (float) (edge * sin), shaped);
                float y = bounds.centerY() - mix((float) (halfHeight * flower * cos), (float) (edge * cos), shaped);
                if (i == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            path.close();
        }

        /** How far the edge of a rectangle with round corners is from its center, in a direction. */
        private double edge(double sin, double cos, double halfWidth, double halfHeight, double round) {
            double straight = Math.min(sin == 0 ? Double.MAX_VALUE : halfWidth / sin, cos == 0 ? Double.MAX_VALUE : halfHeight / cos);
            double cornerX = halfWidth - round, cornerY = halfHeight - round;
            if (straight * sin <= cornerX || straight * cos <= cornerY) return straight;
            double along = cornerX * sin + cornerY * cos;
            return along + Math.sqrt(Math.max(0, along * along - cornerX * cornerX - cornerY * cornerY + round * round));
        }
    }
}
