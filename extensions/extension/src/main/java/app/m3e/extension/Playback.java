package app.m3e.extension;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.nio.ByteBuffer;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/** Follows what the app reports to Android's media session, which can happen on any thread. */
@SuppressWarnings("unused")
public final class Playback {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Executor LOADER = Executors.newSingleThreadExecutor();
    private static volatile Uri coverUri;
    /** The cover that the loaded pictures belong to. Unlike the one above, it stays when a cover cannot be loaded. */
    private static Uri shownUri;
    /** The last cover, and what it belongs to. Only used on the main thread. */
    private static Bitmap lastCover;
    private static Uri lastUri;
    private static volatile PlaybackState state;
    private static volatile long duration;

    private Playback() {
    }

    public static void setPlaybackState(MediaSession session, PlaybackState value) {
        state = value;
        session.setPlaybackState(value);
    }

    public static void setMetadata(MediaSession session, MediaMetadata value) {
        duration = value == null ? 0 : value.getLong(MediaMetadata.METADATA_KEY_DURATION);
        session.setMetadata(value);
        Uri uri = value == null ? null : value.getDescription().getIconUri();
        MAIN.post(() -> {
            if (uri == null || uri.equals(shownUri)) return;
            shownUri = uri;
            PlayerCovers.onNewCover();
        });
        if (uri == null || uri.equals(coverUri)) return;
        coverUri = uri;
        LOADER.execute(() -> loadCover(uri));
    }

    private static void loadCover(Uri uri) {
        Context context = M3E.context;
        try {
            if (context == null) throw new IOException("No screen is open yet");
            Bitmap cover = ImageDecoder.decodeBitmap(
                    source(context, uri),
                    (decoder, info, source) -> {
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        decoder.setTargetSize(192, 192);
                    });
            MAIN.post(() -> {
                // A slow load must not replace the cover of a newer song.
                if (!uri.equals(coverUri)) return;
                M3E.onCover(cover);
                lastCover = cover;
                lastUri = uri;
                PlayerCovers.fillAll();
            });
        } catch (IOException | RuntimeException e) {
            Log.w("AM M3E", "Could not load the cover", e);
            if (uri.equals(coverUri)) coverUri = null;
        }
    }

    /** A small picture of the current cover, or null while there is none. */
    static Bitmap currentCover() {
        return lastUri != null && lastUri.equals(shownUri) ? lastCover : null;
    }

    /** Library covers come from the app itself, and the others from the address the app loads them from too. */
    private static ImageDecoder.Source source(Context context, Uri uri) throws IOException {
        if (!"https".equals(uri.getScheme())) return ImageDecoder.createSource(context.getContentResolver(), uri);
        URLConnection connection = new URL(uri.toString()).openConnection();
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(10_000);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (InputStream input = connection.getInputStream()) {
            byte[] buffer = new byte[16 * 1024];
            for (int read; (read = input.read(buffer)) != -1; ) data.write(buffer, 0, read);
        }
        return ImageDecoder.createSource(ByteBuffer.wrap(data.toByteArray()));
    }

    /** The played part of the song from 0 to 1. */
    static float progress() {
        PlaybackState current = state;
        long length = duration;
        if (current == null || length <= 0) return 0;
        float position = current.getPosition();
        if (current.getState() == PlaybackState.STATE_PLAYING) {
            position += (SystemClock.elapsedRealtime() - current.getLastPositionUpdateTime()) * current.getPlaybackSpeed();
        }
        return Math.max(0, Math.min(1, position / length));
    }
}
