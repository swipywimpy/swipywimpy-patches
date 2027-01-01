package app.m3e.extension;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.Log;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The colors behind some cards of Replay are still pictures on top of each other. The app blurs all of them for every frame,
 * which fills the memory for graphics, and the whole page stutters. These are blurred once, when Replay opens, on another
 * thread. Everything else is used on the main thread only.
 */
@SuppressWarnings("unused")
public final class SoftPicture {
    /** How far a blur reaches, as a part of the width of its curve. */
    private static final float REACH = 2.6f;

    /** What each picture looks like blurred, and which of these a blurred picture is. Neither keeps its key. */
    private static final Map<Bitmap, SoftPicture> KNOWN = new WeakHashMap<>();
    private static final Map<Bitmap, WeakReference<SoftPicture>> BLURRED = new WeakHashMap<>();
    /** The blurs of the two cards, in dp. With others, the pictures are blurred when they are needed. */
    private static final float[] GENRES = {30, 30, 30, 50, 30, 40, 20, 40}, MINUTES = {30, 20, 50};
    private static final float GLOW = 80;
    private static WeakReference<Bitmap> next = new WeakReference<>(null);
    private static SoftPicture current;

    private final Bitmap picture;
    private final float scaleX, scaleY;
    private final float radius;

    private SoftPicture(Bitmap picture, float radius, float scaleX, float scaleY) {
        this.picture = picture;
        this.radius = radius;
        this.scaleX = scaleX;
        this.scaleY = scaleY;
    }

    /** The picture that the next blur is for. */
    public static void next(Bitmap picture) {
        next = new WeakReference<>(picture);
        current = null;
    }

    /** Returns false if the app has to blur it on its own. */
    public static boolean prepare(float radius) {
        Bitmap source = next.get();
        if (source == null) return false;
        try {
            current = blurred(source, radius);
            return true;
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.w("AM M3E", "Could not blur a picture", e);
            return false;
        }
    }

    /** One of the circles behind the page. The functions above tell how much larger it has to be. */
    public static Bitmap circle(Bitmap source) {
        next(source);
        return prepare(GLOW) ? picture(source) : source;
    }

    private static synchronized SoftPicture blurred(Bitmap source, float radius) {
        // The app can give the result back to us when it draws again.
        WeakReference<SoftPicture> result = BLURRED.get(source);
        SoftPicture known = result == null ? KNOWN.get(source) : result.get();
        if (known != null && (result != null || known.radius == radius)) return known;
        known = make(source, radius);
        KNOWN.put(source, known);
        BLURRED.put(known.picture, new WeakReference<>(known));
        return known;
    }

    /** The app makes the pictures when the first card needs them, which takes longer than a frame. This gets them earlier. */
    public static void early(Object lazy) {
        Thread thread = new Thread(() -> {
            try {
                Object cards = lazy.getClass().getMethod("getValue").invoke(lazy);
                for (Field field : cards.getClass().getDeclaredFields()) {
                    field.setAccessible(true);
                    if (!(field.get(cards) instanceof List)) continue;
                    List<?> pictures = (List<?>) field.get(cards);
                    float[] radii = pictures.size() == GENRES.length ? GENRES : MINUTES;
                    for (int i = 0; i < pictures.size() && i < radii.length; i++) {
                        if (!(pictures.get(i) instanceof Bitmap)) continue;
                        // This also gives it to the graphics thread.
                        blurred((Bitmap) pictures.get(i), radii[i]).picture.prepareToDraw();
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException | OutOfMemoryError e) {
                // The page can already be closed.
                Log.w("AM M3E", "Could not prepare the cards of Replay", e);
            }
        }, "m3e-replay");
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        thread.start();
    }

    /** The blurred picture is larger, but has as many pixels as before, because these decide its place. So it has to grow. */
    public static float scaleX() {
        return current == null ? 1 : current.scaleX;
    }

    public static float scaleY() {
        return current == null ? 1 : current.scaleY;
    }

    public static Bitmap picture(Bitmap original) {
        return current == null ? original : current.picture;
    }

    private static SoftPicture make(Bitmap source, float radius) {
        int width = source.getWidth(), height = source.getHeight();
        // How Android turns a radius into the width of the curve.
        float sigma = radius * M3E.density() * 0.57735f + 0.5f, reach = sigma * REACH;
        float fullWidth = width + 2 * reach, fullHeight = height + 2 * reach;
        // Nothing small is left after the blur, so it is made with far fewer pixels.
        float step = Math.max(1, sigma / 4);
        int w = (int) Math.ceil(fullWidth / step), h = (int) Math.ceil(fullHeight / step);

        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        Bitmap drawn = source.getConfig() == Bitmap.Config.HARDWARE ? source.copy(Bitmap.Config.ARGB_8888, false) : source;
        // In halves, so that no pixel is left out.
        for (float left = step; left >= 2 && drawn.getWidth() > 1 && drawn.getHeight() > 1; left /= 2) {
            Bitmap half = Bitmap.createBitmap((drawn.getWidth() + 1) / 2, (drawn.getHeight() + 1) / 2, Bitmap.Config.ARGB_8888);
            new Canvas(half).drawBitmap(drawn, null, new RectF(0, 0, half.getWidth(), half.getHeight()), paint);
            drawn = half;
        }
        Bitmap small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        float x = w / fullWidth, y = h / fullHeight;
        new Canvas(small).drawBitmap(drawn, null, new RectF(reach * x, reach * y, (reach + width) * x, (reach + height) * y), paint);
        blur(small, sigma * x, sigma * y);

        Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        new Canvas(result).drawBitmap(small, null, new RectF(0, 0, width, height), paint);
        return new SoftPicture(result, radius, fullWidth / width, fullHeight / height);
    }

    private static void blur(Bitmap picture, float sigmaX, float sigmaY) {
        int width = picture.getWidth(), height = picture.getHeight(), row = picture.getRowBytes();
        ByteBuffer buffer = ByteBuffer.allocate(row * height);
        picture.copyPixelsToBuffer(buffer);
        byte[] bytes = buffer.array();
        float[] from = new float[width * height * 4], to = new float[from.length];
        for (int y = 0; y < height; y++) {
            for (int i = 0; i < width * 4; i++) from[y * width * 4 + i] = bytes[y * row + i] & 0xFF;
        }
        pass(from, to, width, height, 4, width * 4, curve(sigmaX));
        pass(to, from, height, width, width * 4, 4, curve(sigmaY));
        for (int y = 0; y < height; y++) {
            for (int i = 0; i < width * 4; i++) bytes[y * row + i] = (byte) Math.round(from[y * width * 4 + i]);
        }
        buffer.rewind();
        picture.copyPixelsFromBuffer(buffer);
    }

    private static float[] curve(float sigma) {
        float[] curve = new float[(int) Math.ceil(sigma * 3) + 1];
        float total = 0;
        for (int i = 0; i < curve.length; i++) total += (curve[i] = (float) Math.exp(-i * i / (2 * sigma * sigma))) * (i == 0 ? 1 : 2);
        for (int i = 0; i < curve.length; i++) curve[i] /= total;
        return curve;
    }

    /** Blurs along one direction. What is outside is empty. */
    private static void pass(float[] from, float[] to, int length, int lines, int step, int lineStep, float[] curve) {
        for (int line = 0; line < lines; line++) {
            for (int at = 0; at < length; at++) {
                int place = line * lineStep + at * step;
                int first = Math.max(-at, 1 - curve.length), last = Math.min(length - 1 - at, curve.length - 1);
                float a = 0, b = 0, c = 0, d = 0;
                for (int i = first; i <= last; i++) {
                    float weight = curve[Math.abs(i)];
                    int other = place + i * step;
                    a += from[other] * weight;
                    b += from[other + 1] * weight;
                    c += from[other + 2] * weight;
                    d += from[other + 3] * weight;
                }
                to[place] = a;
                to[place + 1] = b;
                to[place + 2] = c;
                to[place + 3] = d;
            }
        }
    }
}
