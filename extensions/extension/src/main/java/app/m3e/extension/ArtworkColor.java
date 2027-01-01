package app.m3e.extension;

import android.graphics.Bitmap;
import android.graphics.Color;

/** Picks the most prominent lively color of a cover. */
final class ArtworkColor {
    private static final int SIZE = 24;
    private static final int BINS = 12;

    private ArtworkColor() {
    }

    /** Returns null if the cover is empty. */
    static Integer pick(Bitmap cover) {
        Bitmap small = Bitmap.createScaledBitmap(cover, SIZE, SIZE, true);
        int[] pixels = new int[SIZE * SIZE];
        small.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE);
        float[] weight = new float[BINS];
        float[][] sum = new float[BINS][3];
        float[] hsv = new float[3];
        long r = 0, g = 0, b = 0, count = 0;
        float total = 0;
        for (int pixel : pixels) {
            if (Color.alpha(pixel) < 128) continue;
            count++;
            r += Color.red(pixel);
            g += Color.green(pixel);
            b += Color.blue(pixel);
            Color.colorToHSV(pixel, hsv);
            float w = hsv[1] * hsv[1] * hsv[2];
            int bin = Math.min(BINS - 1, (int) (hsv[0] / 360f * BINS));
            weight[bin] += w;
            total += w;
            sum[bin][0] += w * Color.red(pixel);
            sum[bin][1] += w * Color.green(pixel);
            sum[bin][2] += w * Color.blue(pixel);
        }
        if (count == 0) return null;
        // Black and white covers have no lively color, so they keep their average.
        if (total / count < 0.02f) return Color.rgb((int) (r / count), (int) (g / count), (int) (b / count));

        int best = 0;
        for (int i = 1; i < BINS; i++) if (weight[i] > weight[best]) best = i;
        return Color.rgb(Math.round(sum[best][0] / weight[best]), Math.round(sum[best][1] / weight[best]),
                Math.round(sum[best][2] / weight[best]));
    }
}
