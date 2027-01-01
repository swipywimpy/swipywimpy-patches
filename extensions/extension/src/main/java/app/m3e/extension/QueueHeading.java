package app.m3e.extension;

import android.annotation.SuppressLint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;

import java.lang.ref.WeakReference;
import java.util.function.IntSupplier;

/**
 * Keeps the queue at the first song that is still to come, until someone scrolls it. The heading of these songs is above
 * the list, so the same heading in the list has to stay out of sight.
 * When songs come or go, the list holds on to whatever is at its top instead. The heading was then visible twice, the one
 * above the list was that of the songs before it, or songs of the history were below the heading of the next ones.
 */
public final class QueueHeading implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    /** The page of the queue, which goes to the first song that is still to come when run. */
    private static Runnable page;
    private static WeakReference<QueueHeading> current = new WeakReference<>(null);

    private final ViewGroup list;
    private final Runnable goToStart;
    /** How many rows the one at the top is after the first song that is still to come. */
    private final IntSupplier offset;
    /** Whether the list is where it always opens, instead of where someone scrolled it. */
    private boolean atStart = true;
    private boolean changed;
    private boolean touched;
    private View top;
    private int topY;
    private View first;

    @SuppressLint("ClickableViewAccessibility")
    private QueueHeading(ViewGroup list, Runnable page) {
        this.list = list;
        goToStart = page;
        offset = (IntSupplier) page;
        // The list only gets movements itself once it scrolls or one of its songs is moved.
        list.setOnTouchListener((view, event) -> {
            int action = event.getActionMasked();
            touched = action == MotionEvent.ACTION_MOVE || touched && action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL;
            if (action == MotionEvent.ACTION_MOVE) atStart = false;
            return false;
        });
        list.addOnAttachStateChangeListener(this);
        if (list.isAttachedToWindow()) onViewAttachedToWindow(list);
    }

    /** Whether a row is the first song that is still to come. The heading before it can be above the list. */
    static boolean isFirst(View row) {
        QueueHeading heading = current.get();
        if (heading == null || row.getParent() != heading.list) return false;
        int rows = heading.offset.getAsInt();
        return rows == 0 && heading.topSong() == row;
    }

    /** Called right before {@link #onChange}. */
    public static void setPage(Runnable queue) {
        page = queue;
    }

    /** Called when songs were added to or removed from the queue, before the list is laid out again. */
    public static void onChange(View list) {
        Runnable queue = page;
        page = null;
        if (list == null || queue == null) return;
        QueueHeading heading = current.get();
        if (heading == null || heading.list != list) {
            heading = new QueueHeading((ViewGroup) list, queue);
            current = new WeakReference<>(heading);
        }
        if (!heading.changed) heading.first = heading.topSong();
        heading.changed = true;
    }

    @Override
    public void onViewAttachedToWindow(View view) {
        list.getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    public void onViewDetachedFromWindow(View view) {
        list.getViewTreeObserver().removeOnPreDrawListener(this);
        close();
    }

    private void close() {
        atStart = true;
        touched = false;
        top = null;
    }

    @Override
    public boolean onPreDraw() {
        // The app keeps the list when another page of the player is shown, and goes to the start when it comes back.
        if (!list.isShown()) close();
        if (list.isLayoutRequested() || !list.isShown() || list.getChildCount() == 0) return true;
        View child = list.getChildAt(0);
        // The app knows about new songs a little earlier than the list, so the offset only counts once something moved.
        if (!changed && child == top && child.getTop() == topY) return true;
        boolean songsChanged = changed;
        changed = false;
        top = child;
        topY = child.getTop();
        int rows = offset.getAsInt();
        View song = topSong();
        boolean there = rows == 0 && song != null && Math.abs(song.getTop() - list.getPaddingTop()) <= 1;
        if (there && !touched) atStart = true;
        if (there || !atStart || touched || isDragging()) return true;
        View heading = songsChanged && rows == -1 ? heading() : null;
        int distance = heading == null ? 0 : heading.getBottom() - list.getPaddingTop();
        goToStart.run();
        if (distance > 0) {
            // The next songs stay where they were at first, and then move up to the place of the one that left.
            if (first != null) hideWhileLeaving(first);
            list.animate().cancel();
            list.setTranslationY(distance);
            list.animate().translationY(0).setDuration(300).setInterpolator(new PathInterpolator(0.2f, 0, 0, 1)).start();
        }
        // The list has to be laid out again before it is drawn. Where it is afterwards, it stays.
        list.post(() -> {
            top = list.getChildAt(0);
            topY = top == null ? 0 : top.getTop();
        });
        return !list.isLayoutRequested();
    }

    private boolean isDragging() {
        for (int i = 0; i < list.getChildCount(); i++) if (list.getChildAt(i).getElevation() > 0) return true;
        return false;
    }

    private View topSong() {
        View first = null;
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (RowBackground.isRow(child) && child.getBottom() > list.getPaddingTop()
                    && (first == null || child.getTop() < first.getTop())) first = child;
        }
        return first;
    }

    private View heading() {
        View first = null;
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (!RowBackground.isRow(child) && (first == null || child.getTop() < first.getTop())) first = child;
        }
        return first;
    }

    /** The song that left fades out in the place that the next one has already taken, so it moves above the edge. */
    private void hideWhileLeaving(View song) {
        list.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                boolean leaving = false;
                for (int i = 0; i < list.getChildCount() && song.getParent() == list; i++) {
                    View other = list.getChildAt(i);
                    if (other != song && RowBackground.isRow(other) && other.getTop() == song.getTop()) leaving = true;
                }
                // The list uses the row for another song later.
                song.setTranslationY(leaving ? -song.getBottom() : 0);
                if (!leaving) list.getViewTreeObserver().removeOnPreDrawListener(this);
                return true;
            }
        });
    }
}
