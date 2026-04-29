package dev.wang.sticki.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;

import java.io.IOException;

public final class StickerLibraryGenerator {

    private static final String PERF_TAG = "StickerPerf";

    private StickerLibraryGenerator() {
    }

    @NonNull
    public static Bitmap decodeSourceBitmap(@NonNull String sourcePath) throws IOException {
        return StickerBitmapProcessor.decodeSourceBitmap(sourcePath);
    }

    @NonNull
    public static GeneratedSticker createLibrarySticker(@NonNull Context context,
                                                        @NonNull StickerBitmapProcessor.ProcessedSticker processedSticker)
            throws IOException {
        long totalStartMs = SystemClock.elapsedRealtime();
        long cutoutStartMs = SystemClock.elapsedRealtime();
        String cutoutPath = StickerAssetStore.saveLibraryCutout(
                context,
                processedSticker.getCutoutBitmap()
        );
        long cutoutMs = SystemClock.elapsedRealtime() - cutoutStartMs;
        long stickerStartMs = SystemClock.elapsedRealtime();
        String savedPath = StickerAssetStore.saveLibrarySticker(
                context,
                processedSticker.getStickerBitmap()
        );
        long stickerMs = SystemClock.elapsedRealtime() - stickerStartMs;
        Log.d(
                PERF_TAG,
                "saveSticker cutout=" + cutoutMs + "ms sticker=" + stickerMs + "ms total="
                        + (SystemClock.elapsedRealtime() - totalStartMs) + "ms"
        );
        return new GeneratedSticker(savedPath, cutoutPath, processedSticker.isCutoutApplied());
    }

    public static final class GeneratedSticker {

        private final String stickerPath;
        private final String cutoutPath;
        private final boolean cutoutApplied;

        private GeneratedSticker(String stickerPath, String cutoutPath, boolean cutoutApplied) {
            this.stickerPath = stickerPath;
            this.cutoutPath = cutoutPath;
            this.cutoutApplied = cutoutApplied;
        }

        @NonNull
        public String getStickerPath() {
            return stickerPath;
        }

        @NonNull
        public String getCutoutPath() {
            return cutoutPath;
        }

        public boolean isCutoutApplied() {
            return cutoutApplied;
        }
    }
}
