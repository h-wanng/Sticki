package dev.wang.sticki.util;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;

public final class StickerBitmapProcessor {

    private static final int MAX_DIMENSION_PX = 960;
    private static final int MODEL_INPUT_SIZE = 320;
    private static final String MODEL_ASSET_PATH = "u2netp.onnx";
    private static final float BASE_THRESHOLD = 0.17f;
    private static final float ALPHA_EPSILON = 0.01f;
    private static final float COMPONENT_CENTER_PENALTY = 0.35f;
    private static final int DEFAULT_OUTLINE_WIDTH_PX = 18;
    private static final int DEFAULT_OUTLINE_COLOR = Color.WHITE;
    private static final int PREVIEW_PAPER_COLOR = 0xFFF6F0E7;
    private static final float PREVIEW_DIM_BLEND = 0.74f;
    private static final int STICKER_TRIM_ALPHA_THRESHOLD = 8;
    private static final float[] RGB_MEAN = new float[]{0.485f, 0.456f, 0.406f};
    private static final float[] RGB_STD = new float[]{0.229f, 0.224f, 0.225f};
    private static final String PERF_TAG = "StickerPerf";
    private static final boolean PERF_LOG_ENABLED = true;

    private static final Object SESSION_LOCK = new Object();

    @Nullable
    private static OrtEnvironment ortEnvironment;
    @Nullable
    private static OrtSession ortSession;
    @Nullable
    private static String ortInputName;

    private StickerBitmapProcessor() {
    }

    @NonNull
    public static Bitmap decodeSourceBitmap(@NonNull String sourcePath) throws IOException {
        long startMs = nowMs();
        File sourceFile = new File(sourcePath);
        if (!sourceFile.exists()) {
            throw new IOException("Sticker source file is missing");
        }
        ImageDecoder.Source source = ImageDecoder.createSource(sourceFile);
        Bitmap bitmap = ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
            int width = info.getSize().getWidth();
            int height = info.getSize().getHeight();
            int largestDimension = Math.max(width, height);
            if (largestDimension > MAX_DIMENSION_PX) {
                float scale = MAX_DIMENSION_PX / (float) largestDimension;
                decoder.setTargetSize(
                        Math.max(1, Math.round(width * scale)),
                        Math.max(1, Math.round(height * scale))
                );
            }
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setMutableRequired(false);
        });
        logPerf(
                "decodeSourceBitmap src=%s out=%dx%d took=%dms",
                sourceFile.getName(),
                bitmap.getWidth(),
                bitmap.getHeight(),
                elapsedSince(startMs)
        );
        return bitmap;
    }

    @NonNull
    public static PreparedSticker prepareSticker(@NonNull Context context,
                                                 @NonNull Bitmap sourceBitmap) throws IOException {
        long totalStartMs = nowMs();
        Bitmap inputBitmap = ensureArgbBitmap(sourceBitmap);
        long inferenceStartMs = nowMs();
        float[] normalizedAlpha = runU2NetInference(context, inputBitmap);
        long inferenceMs = elapsedSince(inferenceStartMs);
        ProcessingConfig config = ProcessingConfig.createDefaultStickerConfig();
        long preparedStartMs = nowMs();
        PreparedSticker preparedSticker = new PreparedSticker(inputBitmap, normalizedAlpha, config);
        long preparedMs = elapsedSince(preparedStartMs);
        long selectionStartMs = nowMs();
        preparedSticker.selectDefaultSubject();
        long selectionMs = elapsedSince(selectionStartMs);
        logPerf(
                "prepareSticker bitmap=%dx%d inference=%dms prepared=%dms defaultSelection=%dms total=%dms",
                inputBitmap.getWidth(),
                inputBitmap.getHeight(),
                inferenceMs,
                preparedMs,
                selectionMs,
                elapsedSince(totalStartMs)
        );
        return preparedSticker;
    }

    @NonNull
    private static float[] runU2NetInference(@NonNull Context context,
                                             @NonNull Bitmap sourceBitmap) throws IOException {
        long totalStartMs = nowMs();
        SessionHandle sessionHandle = getSessionHandle(context);
        long preprocessStartMs = nowMs();
        LetterboxInfo letterboxInfo = buildModelInput(sourceBitmap);
        long preprocessMs = elapsedSince(preprocessStartMs);

        long[] inputShape = new long[]{1L, 3L, MODEL_INPUT_SIZE, MODEL_INPUT_SIZE};
        try (OnnxTensor inputTensor = OnnxTensor.createTensor(
                sessionHandle.environment,
                FloatBuffer.wrap(letterboxInfo.modelInput),
                inputShape
        )) {
            long sessionStartMs = nowMs();
            try (OrtSession.Result result = sessionHandle.session.run(
                    Collections.singletonMap(sessionHandle.inputName, inputTensor)
            )) {
                long sessionMs = elapsedSince(sessionStartMs);
                if (result == null || result.size() == 0) {
                    throw new IOException("U2NetP returned no outputs");
                }
                OnnxValue outputValue = result.get(0);
                long restoreStartMs = nowMs();
                float[] restored = restoreMaskToSource(
                        outputValue,
                        letterboxInfo,
                        sourceBitmap.getWidth(),
                        sourceBitmap.getHeight()
                );
                logPerf(
                        "u2net inference bitmap=%dx%d preprocess=%dms session=%dms restore=%dms total=%dms",
                        sourceBitmap.getWidth(),
                        sourceBitmap.getHeight(),
                        preprocessMs,
                        sessionMs,
                        elapsedSince(restoreStartMs),
                        elapsedSince(totalStartMs)
                );
                return restored;
            }
        } catch (OrtException exception) {
            throw new IOException("Failed to run U2NetP inference", exception);
        }
    }

    @NonNull
    private static SessionHandle getSessionHandle(@NonNull Context context) throws IOException {
        synchronized (SESSION_LOCK) {
            if (ortEnvironment != null && ortSession != null && ortInputName != null) {
                return new SessionHandle(ortEnvironment, ortSession, ortInputName);
            }

            try {
                long startMs = nowMs();
                byte[] modelBytes = readAssetBytes(context.getAssets(), MODEL_ASSET_PATH);
                ortEnvironment = OrtEnvironment.getEnvironment();
                OrtSession.SessionOptions sessionOptions = new OrtSession.SessionOptions();
                sessionOptions.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
                sessionOptions.setIntraOpNumThreads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors())));
                ortSession = ortEnvironment.createSession(modelBytes, sessionOptions);
                ortInputName = ortSession.getInputNames().iterator().next();
                logPerf(
                        "sessionInit model=%s size=%.1fMB took=%dms",
                        MODEL_ASSET_PATH,
                        modelBytes.length / (1024f * 1024f),
                        elapsedSince(startMs)
                );
                return new SessionHandle(ortEnvironment, ortSession, ortInputName);
            } catch (OrtException exception) {
                throw new IOException("Failed to initialize U2NetP session", exception);
            }
        }
    }

    @NonNull
    private static byte[] readAssetBytes(@NonNull AssetManager assetManager,
                                         @NonNull String assetPath) throws IOException {
        try (InputStream inputStream = assetManager.open(assetPath);
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, bytesRead);
            }
            return outputStream.toByteArray();
        } catch (IOException exception) {
            throw new IOException("Missing sticker model asset: " + assetPath, exception);
        }
    }

    @NonNull
    private static LetterboxInfo buildModelInput(@NonNull Bitmap sourceBitmap) {
        Bitmap resizedBitmap = Bitmap.createBitmap(
                MODEL_INPUT_SIZE,
                MODEL_INPUT_SIZE,
                Bitmap.Config.ARGB_8888
        );
        Canvas canvas = new Canvas(resizedBitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        canvas.drawBitmap(
                sourceBitmap,
                null,
                new Rect(0, 0, MODEL_INPUT_SIZE, MODEL_INPUT_SIZE),
                paint
        );

        int[] pixels = new int[MODEL_INPUT_SIZE * MODEL_INPUT_SIZE];
        resizedBitmap.getPixels(pixels, 0, MODEL_INPUT_SIZE, 0, 0, MODEL_INPUT_SIZE, MODEL_INPUT_SIZE);
        float[] input = new float[3 * MODEL_INPUT_SIZE * MODEL_INPUT_SIZE];
        int planeSize = MODEL_INPUT_SIZE * MODEL_INPUT_SIZE;
        float maxChannelValue = 1f;
        for (int color : pixels) {
            maxChannelValue = Math.max(maxChannelValue, (color >> 16) & 0xFF);
            maxChannelValue = Math.max(maxChannelValue, (color >> 8) & 0xFF);
            maxChannelValue = Math.max(maxChannelValue, color & 0xFF);
        }
        for (int index = 0; index < pixels.length; index++) {
            int color = pixels[index];
            float red = ((color >> 16) & 0xFF) / maxChannelValue;
            float green = ((color >> 8) & 0xFF) / maxChannelValue;
            float blue = (color & 0xFF) / maxChannelValue;
            input[index] = (red - RGB_MEAN[0]) / RGB_STD[0];
            input[planeSize + index] = (green - RGB_MEAN[1]) / RGB_STD[1];
            input[planeSize * 2 + index] = (blue - RGB_MEAN[2]) / RGB_STD[2];
        }

        return new LetterboxInfo(input, MODEL_INPUT_SIZE, MODEL_INPUT_SIZE, 0, 0);
    }

    @NonNull
    private static float[] restoreMaskToSource(@NonNull OnnxValue outputValue,
                                               @NonNull LetterboxInfo letterboxInfo,
                                               int sourceWidth,
        int sourceHeight) throws IOException {
        if (!(outputValue instanceof OnnxTensor)) {
            throw new IOException("Unexpected U2NetP output type");
        }

        OnnxTensor outputTensor = (OnnxTensor) outputValue;
        TensorInfo tensorInfo = (TensorInfo) outputTensor.getInfo();
        long[] shape = tensorInfo.getShape();
        int outputHeight = (int) shape[Math.max(0, shape.length - 2)];
        int outputWidth = (int) shape[Math.max(0, shape.length - 1)];
        if (outputWidth <= 0 || outputHeight <= 0) {
            throw new IOException("Invalid U2NetP output shape");
        }

        float[] modelOutput;
        try {
            modelOutput = flattenPrimaryOutput(outputTensor.getValue(), outputWidth, outputHeight);
        } catch (OrtException exception) {
            throw new IOException("Failed to read U2NetP output tensor", exception);
        }
        float[] restored = new float[sourceWidth * sourceHeight];
        float inputToOutputX = outputWidth / (float) MODEL_INPUT_SIZE;
        float inputToOutputY = outputHeight / (float) MODEL_INPUT_SIZE;

        float minValue = Float.MAX_VALUE;
        float maxValue = -Float.MAX_VALUE;
        for (int y = 0; y < sourceHeight; y++) {
            float sourceY = letterboxInfo.padTop
                    + ((y + 0.5f) * letterboxInfo.scaledHeight / sourceHeight);
            float outputY = sourceY * inputToOutputY - 0.5f;
            for (int x = 0; x < sourceWidth; x++) {
                float sourceX = letterboxInfo.padLeft
                        + ((x + 0.5f) * letterboxInfo.scaledWidth / sourceWidth);
                float outputX = sourceX * inputToOutputX - 0.5f;
                float value = sampleBilinear(modelOutput, outputWidth, outputHeight, outputX, outputY);
                int index = y * sourceWidth + x;
                restored[index] = value;
                minValue = Math.min(minValue, value);
                maxValue = Math.max(maxValue, value);
            }
        }

        float range = maxValue - minValue;
        if (range < 1e-6f) {
            Arrays.fill(restored, 0f);
            return restored;
        }

        for (int i = 0; i < restored.length; i++) {
            restored[i] = clamp01((restored[i] - minValue) / range);
        }
        return restored;
    }

    @NonNull
    private static float[] flattenPrimaryOutput(@NonNull Object value,
                                                int outputWidth,
                                                int outputHeight) throws IOException {
        float[] flatOutput = new float[outputWidth * outputHeight];
        if (value instanceof float[][][][]) {
            float[][][][] array = (float[][][][]) value;
            for (int y = 0; y < outputHeight; y++) {
                System.arraycopy(array[0][0][y], 0, flatOutput, y * outputWidth, outputWidth);
            }
            return flatOutput;
        }
        if (value instanceof float[][][]) {
            float[][][] array = (float[][][]) value;
            for (int y = 0; y < outputHeight; y++) {
                System.arraycopy(array[0][y], 0, flatOutput, y * outputWidth, outputWidth);
            }
            return flatOutput;
        }
        if (value instanceof float[][]) {
            float[][] array = (float[][]) value;
            for (int y = 0; y < outputHeight; y++) {
                System.arraycopy(array[y], 0, flatOutput, y * outputWidth, outputWidth);
            }
            return flatOutput;
        }
        if (value instanceof float[]) {
            float[] array = (float[]) value;
            if (array.length != flatOutput.length) {
                throw new IOException("Unexpected U2NetP output length");
            }
            System.arraycopy(array, 0, flatOutput, 0, array.length);
            return flatOutput;
        }
        throw new IOException("Unsupported U2NetP output payload");
    }

    private static float sampleBilinear(@NonNull float[] values,
                                        int width,
                                        int height,
                                        float x,
                                        float y) {
        float clampedX = clamp(x, 0f, width - 1f);
        float clampedY = clamp(y, 0f, height - 1f);

        int x0 = (int) Math.floor(clampedX);
        int y0 = (int) Math.floor(clampedY);
        int x1 = Math.min(width - 1, x0 + 1);
        int y1 = Math.min(height - 1, y0 + 1);

        float dx = clampedX - x0;
        float dy = clampedY - y0;

        float top = lerp(values[y0 * width + x0], values[y0 * width + x1], dx);
        float bottom = lerp(values[y1 * width + x0], values[y1 * width + x1], dx);
        return lerp(top, bottom, dy);
    }

    @NonNull
    private static Bitmap ensureArgbBitmap(@NonNull Bitmap bitmap) {
        if (bitmap.getConfig() == Bitmap.Config.ARGB_8888) {
            return bitmap;
        }
        return bitmap.copy(Bitmap.Config.ARGB_8888, false);
    }

    private static float lerp(float start, float end, float fraction) {
        return start + (end - start) * fraction;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clamp01(float value) {
        return clamp(value, 0f, 1f);
    }

    public static final class PreparedSticker {

        private final Bitmap sourceBitmap;
        private final int sourceWidth;
        private final int sourceHeight;
        private final int[] sourcePixels;
        private final int[] dimmedPreviewPixels;
        private final float[] normalizedAlpha;
        private final int[] componentLabelMap;
        private final List<ConnectedComponent> components;
        private final ProcessingConfig config;

        @Nullable
        private ProcessedSticker currentSelection;

        private PreparedSticker(@NonNull Bitmap sourceBitmap,
                                @NonNull float[] normalizedAlpha,
                                @NonNull ProcessingConfig config) throws IOException {
            long startMs = nowMs();
            this.sourceBitmap = sourceBitmap;
            this.sourceWidth = sourceBitmap.getWidth();
            this.sourceHeight = sourceBitmap.getHeight();
            this.normalizedAlpha = normalizedAlpha;
            this.config = config;
            this.sourcePixels = new int[sourceWidth * sourceHeight];
            sourceBitmap.getPixels(sourcePixels, 0, sourceWidth, 0, 0, sourceWidth, sourceHeight);
            this.dimmedPreviewPixels = buildDimmedPreviewPixels(sourcePixels);

            ComponentSelection componentSelection = buildComponents(
                    normalizedAlpha,
                    sourceWidth,
                    sourceHeight,
                    config.getThreshold(),
                    config.cleanupPreset.minAreaRatio
            );
            if (componentSelection.components.isEmpty() && config.getThreshold() > BASE_THRESHOLD) {
                componentSelection = buildComponents(
                        normalizedAlpha,
                        sourceWidth,
                        sourceHeight,
                        BASE_THRESHOLD,
                        Math.max(0.0015f, config.cleanupPreset.minAreaRatio * 0.65f)
                );
            }
            this.componentLabelMap = componentSelection.labelMap;
            this.components = componentSelection.components;

            if (components.isEmpty()) {
                throw new IOException("No subject detected in the source image");
            }
            logPerf(
                    "preparedSticker components=%d threshold=%.3f source=%dx%d took=%dms",
                    components.size(),
                    config.getThreshold(),
                    sourceWidth,
                    sourceHeight,
                    elapsedSince(startMs)
            );
        }

        @NonNull
        public Bitmap getSourceBitmap() {
            return sourceBitmap;
        }

        @NonNull
        public ProcessedSticker getCurrentSelection() throws IOException {
            if (currentSelection == null) {
                return selectDefaultSubject();
            }
            return currentSelection;
        }

        @NonNull
        public ProcessedSticker selectDefaultSubject() throws IOException {
            long startMs = nowMs();
            ConnectedComponent component = findDefaultComponent();
            if (component == null) {
                throw new IOException("Unable to select a foreground subject");
            }
            currentSelection = buildProcessedSticker(
                    component,
                    component.centerX,
                    component.centerY,
                    false
            );
            logPerf(
                    "selectDefault component=%d area=%.4f center=(%.3f,%.3f) took=%dms",
                    component.id,
                    component.areaRatio,
                    component.centerX,
                    component.centerY,
                    elapsedSince(startMs)
            );
            return currentSelection;
        }

        @NonNull
        public ProcessedSticker selectSubject(float normalizedX, float normalizedY) throws IOException {
            long startMs = nowMs();
            float clampedX = clamp(normalizedX, 0f, 1f);
            float clampedY = clamp(normalizedY, 0f, 1f);
            ConnectedComponent component = findComponentForTap(clampedX, clampedY);
            if (component == null) {
                throw new IOException("Unable to resolve a subject for the tapped point");
            }
            currentSelection = buildProcessedSticker(component, clampedX, clampedY, true);
            logPerf(
                    "selectTap tap=(%.3f,%.3f) component=%d area=%.4f took=%dms",
                    clampedX,
                    clampedY,
                    component.id,
                    component.areaRatio,
                    elapsedSince(startMs)
            );
            return currentSelection;
        }

        @Nullable
        private ConnectedComponent findDefaultComponent() {
            if (components.isEmpty()) {
                return null;
            }
            ConnectedComponent bestComponent = null;
            float bestScore = -Float.MAX_VALUE;
            for (ConnectedComponent component : components) {
                float distance = distanceFromCenter(component.centerX, component.centerY);
                float score = component.areaRatio - COMPONENT_CENTER_PENALTY * distance;
                if (bestComponent == null || score > bestScore) {
                    bestComponent = component;
                    bestScore = score;
                }
            }
            return bestComponent;
        }

        @Nullable
        private ConnectedComponent findComponentForTap(float normalizedX, float normalizedY) {
            if (components.isEmpty()) {
                return null;
            }
            int tapX = clamp(Math.round(normalizedX * (sourceWidth - 1)), 0, sourceWidth - 1);
            int tapY = clamp(Math.round(normalizedY * (sourceHeight - 1)), 0, sourceHeight - 1);
            int tappedComponentId = componentLabelMap[tapY * sourceWidth + tapX];
            if (tappedComponentId > 0) {
                return components.get(tappedComponentId - 1);
            }

            ConnectedComponent nearestComponent = null;
            float bestDistance = Float.MAX_VALUE;
            for (ConnectedComponent component : components) {
                float distance = component.distanceTo(normalizedX, normalizedY);
                if (nearestComponent == null || distance < bestDistance) {
                    nearestComponent = component;
                    bestDistance = distance;
                }
            }
            return nearestComponent;
        }

        @NonNull
        private ProcessedSticker buildProcessedSticker(@NonNull ConnectedComponent component,
                                                       float focusX,
                                                       float focusY,
                                                       boolean userSelectionApplied) throws IOException {
            long totalStartMs = nowMs();
            Rect processingRect = resolveProcessingRect(component.toRect(), sourceWidth, sourceHeight, config);
            int processingWidth = processingRect.width();
            int processingHeight = processingRect.height();

            long maskStartMs = nowMs();
            byte[] selectedMask = buildComponentMask(
                    component.id,
                    componentLabelMap,
                    sourceWidth,
                    processingRect
            );
            byte[] refinedMask = refineSelectedMask(selectedMask, processingWidth, processingHeight, config);
            if (isMaskEmpty(refinedMask)) {
                refinedMask = selectedMask;
            }
            long maskMs = elapsedSince(maskStartMs);

            long cropStartMs = nowMs();
            float[] localNormalizedAlpha = cropFloatArray(normalizedAlpha, sourceWidth, processingRect);
            int[] localSourcePixels = cropIntArray(sourcePixels, sourceWidth, processingRect);
            long cropMs = elapsedSince(cropStartMs);
            long alphaStartMs = nowMs();
            float[] finalAlpha = buildFinalAlpha(
                    localNormalizedAlpha,
                    refinedMask,
                    config.getThreshold()
            );
            long alphaMs = elapsedSince(alphaStartMs);
            long smoothMs = 0L;
            if (config.cleanupPreset.guidedRadius > 0) {
                long smoothStartMs = nowMs();
                finalAlpha = applyEdgeAwareSmoothing(
                        finalAlpha,
                        localSourcePixels,
                        processingWidth,
                        processingHeight,
                        config.cleanupPreset.guidedRadius
                );
                smoothMs = elapsedSince(smoothStartMs);
            }
            long featherMs = 0L;
            if (config.cleanupPreset.featherRadius > 0) {
                long featherStartMs = nowMs();
                finalAlpha = blurAlpha(
                        finalAlpha,
                        processingWidth,
                        processingHeight,
                        config.cleanupPreset.featherRadius
                );
                featherMs = elapsedSince(featherStartMs);
            }

            long boundsStartMs = nowMs();
            Rect alphaBounds = resolveAlphaBounds(finalAlpha, processingWidth, processingHeight, ALPHA_EPSILON);
            if (alphaBounds == null) {
                Rect componentBounds = component.toRect();
                alphaBounds = new Rect(
                        Math.max(0, componentBounds.left - processingRect.left),
                        Math.max(0, componentBounds.top - processingRect.top),
                        Math.min(processingWidth, componentBounds.right - processingRect.left),
                        Math.min(processingHeight, componentBounds.bottom - processingRect.top)
                );
            }
            long boundsMs = elapsedSince(boundsStartMs);

            long previewStartMs = nowMs();
            Bitmap previewBitmap = createPreviewBitmap(
                    dimmedPreviewPixels,
                    localSourcePixels,
                    finalAlpha,
                    processingRect,
                    sourceWidth,
                    sourceHeight
            );
            long previewMs = elapsedSince(previewStartMs);
            logPerf(
                    "buildSelection component=%d crop=%dx%d mask=%dms cropCopy=%dms alpha=%dms smooth=%dms feather=%dms bounds=%dms preview=%dms total=%dms",
                    component.id,
                    processingWidth,
                    processingHeight,
                    maskMs,
                    cropMs,
                    alphaMs,
                    smoothMs,
                    featherMs,
                    boundsMs,
                    previewMs,
                    elapsedSince(totalStartMs)
            );
            return new ProcessedSticker(
                    previewBitmap,
                    localSourcePixels,
                    finalAlpha,
                    processingWidth,
                    processingHeight,
                    alphaBounds,
                    config.outlineWidthPx,
                    config.outlineColor,
                    true,
                    focusX,
                    focusY,
                    component.id,
                    userSelectionApplied
            );
        }
    }

    public static final class ProcessedSticker {

        private final Bitmap previewBitmap;
        private final int[] sourcePixels;
        private final float[] finalAlpha;
        private final int cropWidth;
        private final int cropHeight;
        private final Rect alphaBounds;
        private final int outlineWidthPx;
        private final int outlineColor;
        private final boolean cutoutApplied;
        private final float focusNormalizedX;
        private final float focusNormalizedY;
        private final int componentId;
        private final boolean userSelectionApplied;
        @Nullable
        private Bitmap cutoutBitmap;
        @Nullable
        private Bitmap stickerBitmap;

        private ProcessedSticker(@NonNull Bitmap previewBitmap,
                                 @NonNull int[] sourcePixels,
                                 @NonNull float[] finalAlpha,
                                 int cropWidth,
                                 int cropHeight,
                                 @NonNull Rect alphaBounds,
                                 int outlineWidthPx,
                                 int outlineColor,
                                 boolean cutoutApplied,
                                 float focusNormalizedX,
                                 float focusNormalizedY,
                                 int componentId,
                                 boolean userSelectionApplied) {
            this.previewBitmap = previewBitmap;
            this.sourcePixels = sourcePixels;
            this.finalAlpha = finalAlpha;
            this.cropWidth = cropWidth;
            this.cropHeight = cropHeight;
            this.alphaBounds = new Rect(alphaBounds);
            this.outlineWidthPx = outlineWidthPx;
            this.outlineColor = outlineColor;
            this.cutoutApplied = cutoutApplied;
            this.focusNormalizedX = focusNormalizedX;
            this.focusNormalizedY = focusNormalizedY;
            this.componentId = componentId;
            this.userSelectionApplied = userSelectionApplied;
        }

        @NonNull
        public Bitmap getBitmap() {
            return getStickerBitmap();
        }

        @NonNull
        public Bitmap getPreviewBitmap() {
            return previewBitmap;
        }

        @NonNull
        public Bitmap getCutoutBitmap() {
            if (cutoutBitmap == null) {
                long startMs = nowMs();
                cutoutBitmap = createCutoutBitmap(
                        sourcePixels,
                        finalAlpha,
                        cropWidth,
                        cropHeight,
                        alphaBounds
                );
                logPerf(
                        "createCutout size=%dx%d took=%dms",
                        cutoutBitmap.getWidth(),
                        cutoutBitmap.getHeight(),
                        elapsedSince(startMs)
                );
            }
            return cutoutBitmap;
        }

        @NonNull
        public Bitmap getStickerBitmap() {
            if (stickerBitmap == null) {
                long startMs = nowMs();
                stickerBitmap = createStickerBitmap(
                        sourcePixels,
                        finalAlpha,
                        cropWidth,
                        cropHeight,
                        alphaBounds,
                        outlineWidthPx,
                        outlineColor
                );
                logPerf(
                        "createSticker size=%dx%d took=%dms",
                        stickerBitmap.getWidth(),
                        stickerBitmap.getHeight(),
                        elapsedSince(startMs)
                );
            }
            return stickerBitmap;
        }

        public boolean isCutoutApplied() {
            return cutoutApplied;
        }

        public float getFocusNormalizedX() {
            return focusNormalizedX;
        }

        public float getFocusNormalizedY() {
            return focusNormalizedY;
        }

        public int getComponentId() {
            return componentId;
        }

        public boolean isUserSelectionApplied() {
            return userSelectionApplied;
        }
    }

    @NonNull
    private static ComponentSelection buildComponents(@NonNull float[] alpha,
                                                      int width,
                                                      int height,
                                                      float threshold,
                                                      float minAreaRatio) {
        int pixelCount = width * height;
        boolean[] visited = new boolean[pixelCount];
        int[] labelMap = new int[pixelCount];
        int[] queue = new int[pixelCount];
        int minArea = Math.max(8, Math.round(pixelCount * minAreaRatio));
        List<ConnectedComponent> components = new ArrayList<>();

        int[] neighborOffsets = new int[]{
                -width - 1, -width, -width + 1,
                -1, 1,
                width - 1, width, width + 1
        };

        for (int y = 0; y < height; y++) {
            int rowStart = y * width;
            for (int x = 0; x < width; x++) {
                int startIndex = rowStart + x;
                if (visited[startIndex] || alpha[startIndex] < threshold) {
                    continue;
                }

                int head = 0;
                int tail = 0;
                queue[tail++] = startIndex;
                visited[startIndex] = true;

                int minX = x;
                int minY = y;
                int maxX = x;
                int maxY = y;
                long sumX = 0L;
                long sumY = 0L;

                while (head < tail) {
                    int current = queue[head++];
                    int currentY = current / width;
                    int currentX = current - currentY * width;

                    minX = Math.min(minX, currentX);
                    minY = Math.min(minY, currentY);
                    maxX = Math.max(maxX, currentX);
                    maxY = Math.max(maxY, currentY);
                    sumX += currentX;
                    sumY += currentY;

                    for (int offset : neighborOffsets) {
                        int next = current + offset;
                        if (next < 0 || next >= pixelCount || visited[next] || alpha[next] < threshold) {
                            continue;
                        }
                        int nextY = next / width;
                        int nextX = next - nextY * width;
                        if (Math.abs(nextX - currentX) > 1 || Math.abs(nextY - currentY) > 1) {
                            continue;
                        }
                        visited[next] = true;
                        queue[tail++] = next;
                    }
                }

                if (tail < minArea) {
                    continue;
                }

                int componentId = components.size() + 1;
                for (int i = 0; i < tail; i++) {
                    labelMap[queue[i]] = componentId;
                }

                float areaRatio = tail / (float) pixelCount;
                float centerX = sumX / (float) tail / Math.max(1f, width - 1f);
                float centerY = sumY / (float) tail / Math.max(1f, height - 1f);
                components.add(new ConnectedComponent(
                        componentId,
                        tail,
                        areaRatio,
                        minX,
                        minY,
                        maxX,
                        maxY,
                        minX / Math.max(1f, width - 1f),
                        minY / Math.max(1f, height - 1f),
                        maxX / Math.max(1f, width - 1f),
                        maxY / Math.max(1f, height - 1f),
                        centerX,
                        centerY
                ));
            }
        }

        return new ComponentSelection(labelMap, components);
    }

    @NonNull
    private static byte[] buildComponentMask(int componentId,
                                             @NonNull int[] componentLabelMap,
                                             int sourceWidth,
                                             @NonNull Rect cropRect) {
        int cropWidth = cropRect.width();
        int cropHeight = cropRect.height();
        byte[] mask = new byte[cropWidth * cropHeight];
        for (int y = 0; y < cropHeight; y++) {
            int sourceRow = (cropRect.top + y) * sourceWidth;
            int destRow = y * cropWidth;
            for (int x = 0; x < cropWidth; x++) {
                int sourceIndex = sourceRow + cropRect.left + x;
                mask[destRow + x] = (byte) (componentLabelMap[sourceIndex] == componentId ? 1 : 0);
            }
        }
        return mask;
    }

    @NonNull
    private static byte[] refineSelectedMask(@NonNull byte[] mask,
                                             int width,
                                             int height,
                                             @NonNull ProcessingConfig config) {
        byte[] refined = Arrays.copyOf(mask, mask.length);
        if (config.cleanupPreset.shrinkPx > 0) {
            refined = erodeBinary(refined, width, height, config.cleanupPreset.shrinkPx);
        }
        int morphRadius = Math.max(0, (config.morphKernel - 1) / 2);
        if (morphRadius > 0) {
            refined = dilateBinary(erodeBinary(refined, width, height, morphRadius), width, height, morphRadius);
            refined = erodeBinary(dilateBinary(refined, width, height, morphRadius), width, height, morphRadius);
        }
        return refined;
    }

    @NonNull
    private static float[] buildFinalAlpha(@NonNull float[] normalizedAlpha,
                                           @NonNull byte[] supportMask,
                                           float threshold) {
        float[] finalAlpha = new float[normalizedAlpha.length];
        float denominator = Math.max(1e-6f, 1f - threshold);
        for (int i = 0; i < normalizedAlpha.length; i++) {
            if (supportMask[i] == 0) {
                finalAlpha[i] = 0f;
                continue;
            }
            float alphaValue = normalizedAlpha[i];
            if (alphaValue <= threshold) {
                finalAlpha[i] = 0f;
                continue;
            }
            finalAlpha[i] = clamp01((alphaValue - threshold) / denominator);
        }
        return finalAlpha;
    }

    @NonNull
    private static float[] applyEdgeAwareSmoothing(@NonNull float[] alpha,
                                                   @NonNull int[] sourcePixels,
                                                   int width,
                                                   int height,
                                                   int radius) {
        if (radius <= 0) {
            return alpha;
        }
        boolean[] edgeBand = buildEdgeBand(alpha, width, height);
        float[] output = Arrays.copyOf(alpha, alpha.length);
        int kernelSize = radius * 2 + 1;
        float[] spatialWeights = new float[kernelSize * kernelSize];
        float sigmaSpace = Math.max(1f, radius * 0.85f);
        for (int dy = -radius; dy <= radius; dy++) {
            for (int dx = -radius; dx <= radius; dx++) {
                float distance = dx * dx + dy * dy;
                spatialWeights[(dy + radius) * kernelSize + (dx + radius)] =
                        1f / (1f + distance / (sigmaSpace * sigmaSpace));
            }
        }

        float sigmaColorSq = 32f * 32f;
        for (int y = 0; y < height; y++) {
            int rowStart = y * width;
            for (int x = 0; x < width; x++) {
                int index = rowStart + x;
                if (!edgeBand[index]) {
                    continue;
                }

                int centerColor = sourcePixels[index];
                int centerR = (centerColor >> 16) & 0xFF;
                int centerG = (centerColor >> 8) & 0xFF;
                int centerB = centerColor & 0xFF;

                float weightedAlpha = 0f;
                float weightSum = 0f;
                for (int dy = -radius; dy <= radius; dy++) {
                    int sampleY = clamp(y + dy, 0, height - 1);
                    int sampleRowStart = sampleY * width;
                    for (int dx = -radius; dx <= radius; dx++) {
                        int sampleX = clamp(x + dx, 0, width - 1);
                        int sampleIndex = sampleRowStart + sampleX;
                        float sampleAlpha = alpha[sampleIndex];
                        if (sampleAlpha <= 0f && !edgeBand[sampleIndex]) {
                            continue;
                        }

                        int sampleColor = sourcePixels[sampleIndex];
                        int dr = centerR - ((sampleColor >> 16) & 0xFF);
                        int dg = centerG - ((sampleColor >> 8) & 0xFF);
                        int db = centerB - (sampleColor & 0xFF);
                        float colorDistance = dr * dr + dg * dg + db * db;
                        float colorWeight = 1f / (1f + colorDistance / sigmaColorSq);
                        float spatialWeight = spatialWeights[(dy + radius) * kernelSize + (dx + radius)];
                        float weight = spatialWeight * colorWeight;
                        weightedAlpha += sampleAlpha * weight;
                        weightSum += weight;
                    }
                }
                if (weightSum > 0f) {
                    output[index] = clamp01(weightedAlpha / weightSum);
                }
            }
        }
        return output;
    }

    @NonNull
    private static boolean[] buildEdgeBand(@NonNull float[] alpha, int width, int height) {
        boolean[] edgeBand = new boolean[alpha.length];
        for (int y = 0; y < height; y++) {
            int rowStart = y * width;
            for (int x = 0; x < width; x++) {
                int index = rowStart + x;
                float value = alpha[index];
                if (value > 0f && value < 0.999f) {
                    edgeBand[index] = true;
                    continue;
                }
                boolean inside = value > 0f;
                if (x > 0 && (alpha[index - 1] > 0f) != inside) {
                    edgeBand[index] = true;
                    continue;
                }
                if (x + 1 < width && (alpha[index + 1] > 0f) != inside) {
                    edgeBand[index] = true;
                    continue;
                }
                if (y > 0 && (alpha[index - width] > 0f) != inside) {
                    edgeBand[index] = true;
                    continue;
                }
                if (y + 1 < height && (alpha[index + width] > 0f) != inside) {
                    edgeBand[index] = true;
                }
            }
        }
        return edgeBand;
    }

    @NonNull
    private static float[] blurAlpha(@NonNull float[] alpha, int width, int height, int radius) {
        if (radius <= 0) {
            return alpha;
        }
        float[] horizontal = new float[alpha.length];
        for (int y = 0; y < height; y++) {
            int rowStart = y * width;
            float windowSum = 0f;
            int windowStart = 0;
            int windowEnd = 0;
            for (int x = 0; x < width; x++) {
                int targetStart = Math.max(0, x - radius);
                int targetEnd = Math.min(width - 1, x + radius);
                while (windowStart < targetStart) {
                    windowSum -= alpha[rowStart + windowStart];
                    windowStart++;
                }
                while (windowEnd <= targetEnd) {
                    windowSum += alpha[rowStart + windowEnd];
                    windowEnd++;
                }
                horizontal[rowStart + x] = windowSum / Math.max(1, windowEnd - windowStart);
            }
        }

        float[] output = new float[alpha.length];
        for (int x = 0; x < width; x++) {
            float windowSum = 0f;
            int windowStart = 0;
            int windowEnd = 0;
            for (int y = 0; y < height; y++) {
                int targetStart = Math.max(0, y - radius);
                int targetEnd = Math.min(height - 1, y + radius);
                while (windowStart < targetStart) {
                    windowSum -= horizontal[windowStart * width + x];
                    windowStart++;
                }
                while (windowEnd <= targetEnd) {
                    windowSum += horizontal[windowEnd * width + x];
                    windowEnd++;
                }
                output[y * width + x] = clamp01(windowSum / Math.max(1, windowEnd - windowStart));
            }
        }
        return output;
    }

    private static boolean isMaskEmpty(@NonNull byte[] mask) {
        for (byte value : mask) {
            if (value != 0) {
                return false;
            }
        }
        return true;
    }

    @NonNull
    private static byte[] dilateBinary(@NonNull byte[] mask, int width, int height, int radius) {
        if (radius <= 0) {
            return Arrays.copyOf(mask, mask.length);
        }
        return applyWindowBinaryMask(mask, width, height, radius, false);
    }

    @NonNull
    private static byte[] erodeBinary(@NonNull byte[] mask, int width, int height, int radius) {
        if (radius <= 0) {
            return Arrays.copyOf(mask, mask.length);
        }
        return applyWindowBinaryMask(mask, width, height, radius, true);
    }

    @NonNull
    private static byte[] applyWindowBinaryMask(@NonNull byte[] mask,
                                                int width,
                                                int height,
                                                int radius,
                                                boolean requireFullWindow) {
        int integralWidth = width + 1;
        int[] integral = new int[(width + 1) * (height + 1)];
        for (int y = 0; y < height; y++) {
            int rowSum = 0;
            for (int x = 0; x < width; x++) {
                rowSum += mask[y * width + x];
                int integralIndex = (y + 1) * integralWidth + (x + 1);
                integral[integralIndex] = integral[y * integralWidth + (x + 1)] + rowSum;
            }
        }

        byte[] output = new byte[mask.length];
        for (int y = 0; y < height; y++) {
            int y0 = Math.max(0, y - radius);
            int y1 = Math.min(height - 1, y + radius);
            for (int x = 0; x < width; x++) {
                int x0 = Math.max(0, x - radius);
                int x1 = Math.min(width - 1, x + radius);
                int sum = integral[(y1 + 1) * integralWidth + (x1 + 1)]
                        - integral[y0 * integralWidth + (x1 + 1)]
                        - integral[(y1 + 1) * integralWidth + x0]
                        + integral[y0 * integralWidth + x0];
                int area = (x1 - x0 + 1) * (y1 - y0 + 1);
                output[y * width + x] = (byte) ((requireFullWindow ? sum == area : sum > 0) ? 1 : 0);
            }
        }
        return output;
    }

    @Nullable
    private static Rect resolveAlphaBounds(@NonNull float[] alpha,
                                           int width,
                                           int height,
                                           float threshold) {
        int minX = width;
        int minY = height;
        int maxX = -1;
        int maxY = -1;
        for (int y = 0; y < height; y++) {
            int rowStart = y * width;
            for (int x = 0; x < width; x++) {
                if (alpha[rowStart + x] <= threshold) {
                    continue;
                }
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                maxX = Math.max(maxX, x);
                maxY = Math.max(maxY, y);
            }
        }
        if (maxX < minX || maxY < minY) {
            return null;
        }
        return new Rect(minX, minY, maxX + 1, maxY + 1);
    }

    @NonNull
    private static int[] buildDimmedPreviewPixels(@NonNull int[] sourcePixels) {
        int[] previewPixels = new int[sourcePixels.length];
        for (int i = 0; i < sourcePixels.length; i++) {
            previewPixels[i] = blendOpaqueColors(sourcePixels[i], PREVIEW_PAPER_COLOR, PREVIEW_DIM_BLEND);
        }
        return previewPixels;
    }

    @NonNull
    private static Bitmap createPreviewBitmap(@NonNull int[] dimmedPixels,
                                              @NonNull int[] sourcePixels,
                                              @NonNull float[] alpha,
                                              @NonNull Rect processingRect,
                                              int fullWidth,
                                              int fullHeight) {
        int[] previewPixels = Arrays.copyOf(dimmedPixels, dimmedPixels.length);
        int localWidth = processingRect.width();
        int localHeight = processingRect.height();
        for (int y = 0; y < localHeight; y++) {
            int previewRow = (processingRect.top + y) * fullWidth;
            int localRow = y * localWidth;
            for (int x = 0; x < localWidth; x++) {
                float alphaValue = clamp01(alpha[localRow + x]);
                if (alphaValue <= 0f) {
                    continue;
                }
                int previewIndex = previewRow + processingRect.left + x;
                previewPixels[previewIndex] = blendOpaqueColors(
                        previewPixels[previewIndex],
                        sourcePixels[localRow + x],
                        alphaValue
                );
            }
        }
        Bitmap previewBitmap = Bitmap.createBitmap(fullWidth, fullHeight, Bitmap.Config.ARGB_8888);
        previewBitmap.setPixels(previewPixels, 0, fullWidth, 0, 0, fullWidth, fullHeight);
        return previewBitmap;
    }

    @NonNull
    private static Bitmap createCutoutBitmap(@NonNull int[] sourcePixels,
                                             @NonNull float[] alpha,
                                             int width,
                                             int height,
                                             @NonNull Rect bounds) {
        int cropWidth = Math.max(1, bounds.width());
        int cropHeight = Math.max(1, bounds.height());
        int[] pixels = new int[cropWidth * cropHeight];
        for (int y = 0; y < cropHeight; y++) {
            int sourceRow = (bounds.top + y) * width;
            int destRow = y * cropWidth;
            for (int x = 0; x < cropWidth; x++) {
                int sourceIndex = sourceRow + bounds.left + x;
                int alphaByte = Math.round(clamp01(alpha[sourceIndex]) * 255f);
                pixels[destRow + x] = (alphaByte << 24) | (sourcePixels[sourceIndex] & 0x00FFFFFF);
            }
        }
        Bitmap cutoutBitmap = Bitmap.createBitmap(cropWidth, cropHeight, Bitmap.Config.ARGB_8888);
        cutoutBitmap.setPixels(pixels, 0, cropWidth, 0, 0, cropWidth, cropHeight);
        return cutoutBitmap;
    }

    @NonNull
    private static Bitmap createStickerBitmap(@NonNull int[] sourcePixels,
                                              @NonNull float[] alpha,
                                              int width,
                                              int height,
                                              @NonNull Rect alphaBounds,
                                              int outlineWidth,
                                              int outlineColor) {
        int padding = Math.max(8, outlineWidth + 4);
        int left = Math.max(0, alphaBounds.left - padding);
        int top = Math.max(0, alphaBounds.top - padding);
        int right = Math.min(width, alphaBounds.right + padding);
        int bottom = Math.min(height, alphaBounds.bottom + padding);
        int cropWidth = Math.max(1, right - left);
        int cropHeight = Math.max(1, bottom - top);

        float[] croppedAlpha = new float[cropWidth * cropHeight];
        byte[] binaryMask = new byte[cropWidth * cropHeight];
        int[] subjectPixels = new int[cropWidth * cropHeight];

        for (int y = 0; y < cropHeight; y++) {
            int sourceRow = (top + y) * width;
            int destRow = y * cropWidth;
            for (int x = 0; x < cropWidth; x++) {
                int sourceIndex = sourceRow + left + x;
                float alphaValue = clamp01(alpha[sourceIndex]);
                int destIndex = destRow + x;
                croppedAlpha[destIndex] = alphaValue;
                binaryMask[destIndex] = (byte) (alphaValue > ALPHA_EPSILON ? 1 : 0);
                subjectPixels[destIndex] = sourcePixels[sourceIndex];
            }
        }

        byte[] dilatedMask = dilateBinary(binaryMask, cropWidth, cropHeight, outlineWidth);
        int[] outputPixels = new int[cropWidth * cropHeight];
        int outlineRgb = outlineColor & 0x00FFFFFF;
        for (int i = 0; i < outputPixels.length; i++) {
            if (dilatedMask[i] != 0 && binaryMask[i] == 0) {
                outputPixels[i] = 0xFF000000 | outlineRgb;
            }
        }

        for (int i = 0; i < outputPixels.length; i++) {
            int subjectAlpha = Math.round(croppedAlpha[i] * 255f);
            if (subjectAlpha <= 0) {
                continue;
            }
            int subjectColor = (subjectAlpha << 24) | (subjectPixels[i] & 0x00FFFFFF);
            outputPixels[i] = compositeOver(outputPixels[i], subjectColor);
        }

        return createTrimmedBitmap(outputPixels, cropWidth, cropHeight, STICKER_TRIM_ALPHA_THRESHOLD);
    }

    @NonNull
    private static Bitmap createTrimmedBitmap(@NonNull int[] pixels,
                                              int width,
                                              int height,
                                              int alphaThreshold) {
        Rect bounds = resolveOpaquePixelBounds(pixels, width, height, alphaThreshold);
        if (bounds == null) {
            Bitmap emptyBitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            emptyBitmap.eraseColor(Color.TRANSPARENT);
            return emptyBitmap;
        }

        int trimmedWidth = Math.max(1, bounds.width());
        int trimmedHeight = Math.max(1, bounds.height());
        Bitmap trimmedBitmap = Bitmap.createBitmap(trimmedWidth, trimmedHeight, Bitmap.Config.ARGB_8888);
        int[] trimmedPixels = new int[trimmedWidth * trimmedHeight];
        for (int y = 0; y < trimmedHeight; y++) {
            int sourceRow = (bounds.top + y) * width;
            int destRow = y * trimmedWidth;
            System.arraycopy(
                    pixels,
                    sourceRow + bounds.left,
                    trimmedPixels,
                    destRow,
                    trimmedWidth
            );
        }
        trimmedBitmap.setPixels(trimmedPixels, 0, trimmedWidth, 0, 0, trimmedWidth, trimmedHeight);
        return trimmedBitmap;
    }

    @NonNull
    private static int[] cropIntArray(@NonNull int[] source,
                                      int sourceWidth,
                                      @NonNull Rect cropRect) {
        int cropWidth = cropRect.width();
        int cropHeight = cropRect.height();
        int[] cropped = new int[cropWidth * cropHeight];
        for (int y = 0; y < cropHeight; y++) {
            int sourceRow = (cropRect.top + y) * sourceWidth;
            int destRow = y * cropWidth;
            System.arraycopy(source, sourceRow + cropRect.left, cropped, destRow, cropWidth);
        }
        return cropped;
    }

    @NonNull
    private static float[] cropFloatArray(@NonNull float[] source,
                                          int sourceWidth,
                                          @NonNull Rect cropRect) {
        int cropWidth = cropRect.width();
        int cropHeight = cropRect.height();
        float[] cropped = new float[cropWidth * cropHeight];
        for (int y = 0; y < cropHeight; y++) {
            int sourceRow = (cropRect.top + y) * sourceWidth;
            int destRow = y * cropWidth;
            System.arraycopy(source, sourceRow + cropRect.left, cropped, destRow, cropWidth);
        }
        return cropped;
    }

    @NonNull
    private static Rect resolveProcessingRect(@NonNull Rect componentRect,
                                              int sourceWidth,
                                              int sourceHeight,
                                              @NonNull ProcessingConfig config) {
        int padding = Math.max(
                16,
                config.outlineWidthPx + config.cleanupPreset.shrinkPx * 4
                        + config.cleanupPreset.guidedRadius * 6
                        + config.cleanupPreset.featherRadius * 8
        );
        int left = Math.max(0, componentRect.left - padding);
        int top = Math.max(0, componentRect.top - padding);
        int right = Math.min(sourceWidth, componentRect.right + padding);
        int bottom = Math.min(sourceHeight, componentRect.bottom + padding);
        return new Rect(left, top, right, bottom);
    }

    @Nullable
    private static Rect resolveOpaquePixelBounds(@NonNull int[] pixels,
                                                 int width,
                                                 int height,
                                                 int alphaThreshold) {
        int minX = width;
        int minY = height;
        int maxX = -1;
        int maxY = -1;
        for (int y = 0; y < height; y++) {
            int rowStart = y * width;
            for (int x = 0; x < width; x++) {
                int alphaByte = (pixels[rowStart + x] >>> 24) & 0xFF;
                if (alphaByte <= alphaThreshold) {
                    continue;
                }
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                maxX = Math.max(maxX, x);
                maxY = Math.max(maxY, y);
            }
        }
        if (maxX < minX || maxY < minY) {
            return null;
        }
        return new Rect(minX, minY, maxX + 1, maxY + 1);
    }

    private static int compositeOver(int destColor, int srcColor) {
        float srcAlpha = ((srcColor >>> 24) & 0xFF) / 255f;
        float destAlpha = ((destColor >>> 24) & 0xFF) / 255f;
        float outAlpha = srcAlpha + destAlpha * (1f - srcAlpha);
        if (outAlpha <= 1e-6f) {
            return 0;
        }

        float srcR = (srcColor >> 16) & 0xFF;
        float srcG = (srcColor >> 8) & 0xFF;
        float srcB = srcColor & 0xFF;
        float destR = (destColor >> 16) & 0xFF;
        float destG = (destColor >> 8) & 0xFF;
        float destB = destColor & 0xFF;

        int outA = Math.round(outAlpha * 255f);
        int outR = Math.round((srcR * srcAlpha + destR * destAlpha * (1f - srcAlpha)) / outAlpha);
        int outG = Math.round((srcG * srcAlpha + destG * destAlpha * (1f - srcAlpha)) / outAlpha);
        int outB = Math.round((srcB * srcAlpha + destB * destAlpha * (1f - srcAlpha)) / outAlpha);
        return (outA << 24) | (outR << 16) | (outG << 8) | outB;
    }

    private static int blendOpaqueColors(int fromColor, int toColor, float fraction) {
        float clampedFraction = clamp01(fraction);
        int fromR = (fromColor >> 16) & 0xFF;
        int fromG = (fromColor >> 8) & 0xFF;
        int fromB = fromColor & 0xFF;
        int toR = (toColor >> 16) & 0xFF;
        int toG = (toColor >> 8) & 0xFF;
        int toB = toColor & 0xFF;
        int outR = Math.round(fromR * (1f - clampedFraction) + toR * clampedFraction);
        int outG = Math.round(fromG * (1f - clampedFraction) + toG * clampedFraction);
        int outB = Math.round(fromB * (1f - clampedFraction) + toB * clampedFraction);
        return 0xFF000000 | (outR << 16) | (outG << 8) | outB;
    }

    private static float distanceFromCenter(float normalizedX, float normalizedY) {
        float dx = normalizedX - 0.5f;
        float dy = normalizedY - 0.5f;
        return (float) (Math.sqrt(dx * dx + dy * dy) / Math.sqrt(0.5f));
    }

    private static long nowMs() {
        return SystemClock.elapsedRealtime();
    }

    private static long elapsedSince(long startMs) {
        return nowMs() - startMs;
    }

    private static void logPerf(@NonNull String message, Object... args) {
        if (!PERF_LOG_ENABLED) {
            return;
        }
        Log.d(PERF_TAG, String.format(java.util.Locale.US, message, args));
    }

    private static final class SessionHandle {

        private final OrtEnvironment environment;
        private final OrtSession session;
        private final String inputName;

        private SessionHandle(@NonNull OrtEnvironment environment,
                              @NonNull OrtSession session,
                              @NonNull String inputName) {
            this.environment = environment;
            this.session = session;
            this.inputName = inputName;
        }
    }

    private static final class LetterboxInfo {

        private final float[] modelInput;
        private final int scaledWidth;
        private final int scaledHeight;
        private final int padLeft;
        private final int padTop;

        private LetterboxInfo(@NonNull float[] modelInput,
                              int scaledWidth,
                              int scaledHeight,
                              int padLeft,
                              int padTop) {
            this.modelInput = modelInput;
            this.scaledWidth = scaledWidth;
            this.scaledHeight = scaledHeight;
            this.padLeft = padLeft;
            this.padTop = padTop;
        }
    }

    private static final class ComponentSelection {

        private final int[] labelMap;
        private final List<ConnectedComponent> components;

        private ComponentSelection(@NonNull int[] labelMap,
                                   @NonNull List<ConnectedComponent> components) {
            this.labelMap = labelMap;
            this.components = components;
        }
    }

    private static final class ConnectedComponent {

        private final int id;
        private final int area;
        private final float areaRatio;
        private final int minX;
        private final int minY;
        private final int maxX;
        private final int maxY;
        private final float normalizedLeft;
        private final float normalizedTop;
        private final float normalizedRight;
        private final float normalizedBottom;
        private final float centerX;
        private final float centerY;

        private ConnectedComponent(int id,
                                   int area,
                                   float areaRatio,
                                   int minX,
                                   int minY,
                                   int maxX,
                                   int maxY,
                                   float normalizedLeft,
                                   float normalizedTop,
                                   float normalizedRight,
                                   float normalizedBottom,
                                   float centerX,
                                   float centerY) {
            this.id = id;
            this.area = area;
            this.areaRatio = areaRatio;
            this.minX = minX;
            this.minY = minY;
            this.maxX = maxX;
            this.maxY = maxY;
            this.normalizedLeft = normalizedLeft;
            this.normalizedTop = normalizedTop;
            this.normalizedRight = normalizedRight;
            this.normalizedBottom = normalizedBottom;
            this.centerX = centerX;
            this.centerY = centerY;
        }

        private float distanceTo(float normalizedX, float normalizedY) {
            float pointX = normalizedX;
            float pointY = normalizedY;
            float dx = 0f;
            float dy = 0f;
            if (pointX < normalizedLeft) {
                dx = normalizedLeft - pointX;
            } else if (pointX > normalizedRight) {
                dx = pointX - normalizedRight;
            }
            if (pointY < normalizedTop) {
                dy = normalizedTop - pointY;
            } else if (pointY > normalizedBottom) {
                dy = pointY - normalizedBottom;
            }
            if (dx == 0f && dy == 0f) {
                return 0f;
            }
            return dx * dx + dy * dy;
        }

        @NonNull
        private Rect toRect() {
            return new Rect(minX, minY, maxX + 1, maxY + 1);
        }
    }

    private static final class ProcessingConfig {

        private final CleanupPreset cleanupPreset;
        private final int morphKernel;
        private final int outlineWidthPx;
        private final int outlineColor;

        private ProcessingConfig(@NonNull CleanupPreset cleanupPreset,
                                 int morphKernel,
                                 int outlineWidthPx,
                                 int outlineColor) {
            this.cleanupPreset = cleanupPreset;
            this.morphKernel = morphKernel;
            this.outlineWidthPx = outlineWidthPx;
            this.outlineColor = outlineColor;
        }

        @NonNull
        private static ProcessingConfig createDefaultStickerConfig() {
            return new ProcessingConfig(
                    CleanupPreset.STANDARD,
                    3,
                    DEFAULT_OUTLINE_WIDTH_PX,
                    DEFAULT_OUTLINE_COLOR
            );
        }

        private float getThreshold() {
            return BASE_THRESHOLD + cleanupPreset.thresholdDelta;
        }
    }

    private enum CleanupPreset {
        NATURAL(0.00f, 0, 0.002f, 2, 2),
        STANDARD(0.05f, 1, 0.0035f, 2, 1),
        CLEAN(0.09f, 2, 0.0055f, 1, 1),
        STRONG(0.13f, 3, 0.0080f, 1, 0);

        private final float thresholdDelta;
        private final int shrinkPx;
        private final float minAreaRatio;
        private final int guidedRadius;
        private final int featherRadius;

        CleanupPreset(float thresholdDelta,
                      int shrinkPx,
                      float minAreaRatio,
                      int guidedRadius,
                      int featherRadius) {
            this.thresholdDelta = thresholdDelta;
            this.shrinkPx = shrinkPx;
            this.minAreaRatio = minAreaRatio;
            this.guidedRadius = guidedRadius;
            this.featherRadius = featherRadius;
        }
    }
}
