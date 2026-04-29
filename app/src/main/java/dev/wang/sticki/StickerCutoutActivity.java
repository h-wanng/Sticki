package dev.wang.sticki;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.wang.sticki.util.AppLocaleManager;
import dev.wang.sticki.util.StickerAssetStore;
import dev.wang.sticki.util.StickerBitmapProcessor;
import dev.wang.sticki.util.StickerLibraryGenerator;

public class StickerCutoutActivity extends AppCompatActivity {

    public static final String EXTRA_INPUT_PATH = "extra_input_path";
    public static final String EXTRA_DELETE_INPUT_AFTER = "extra_delete_input_after";
    public static final String EXTRA_RESULT_STICKER_PATH = "extra_result_sticker_path";
    private static final String PERF_TAG = "StickerPerf";

    private final ExecutorService backgroundExecutor = Executors.newSingleThreadExecutor();

    private FrameLayout previewFrame;
    private ImageView previewView;
    private View markerView;
    private View progressOverlay;
    private TextView progressTextView;
    private TextView actionButton;
    private TextView hintView;

    private String inputPath;
    private boolean deleteInputAfter;
    private boolean inputConsumed;
    private boolean isBusy;
    private Bitmap sourceBitmap;
    private StickerBitmapProcessor.PreparedSticker preparedSticker;
    private StickerBitmapProcessor.ProcessedSticker currentProcessedSticker;
    private float selectedX = -1f;
    private float selectedY = -1f;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppLocaleManager.applyStoredLocale(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sticker_cutout);

        inputPath = getIntent().getStringExtra(EXTRA_INPUT_PATH);
        deleteInputAfter = getIntent().getBooleanExtra(EXTRA_DELETE_INPUT_AFTER, false);
        if (TextUtils.isEmpty(inputPath)) {
            finish();
            return;
        }

        previewFrame = findViewById(R.id.layout_sticker_cutout_preview_frame);
        previewView = findViewById(R.id.iv_sticker_cutout_preview);
        markerView = findViewById(R.id.view_sticker_cutout_marker);
        progressOverlay = findViewById(R.id.layout_sticker_cutout_progress);
        progressTextView = findViewById(R.id.tv_sticker_cutout_progress);
        actionButton = findViewById(R.id.btn_sticker_cutout_confirm);
        hintView = findViewById(R.id.tv_sticker_cutout_hint);
        TextView closeButton = findViewById(R.id.btn_sticker_cutout_close);

        closeButton.setOnClickListener(v -> finish());
        actionButton.setOnClickListener(v -> generateSticker());
        actionButton.setEnabled(false);
        actionButton.setAlpha(0.46f);
        markerView.setVisibility(View.GONE);

        previewFrame.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() != MotionEvent.ACTION_UP
                    || sourceBitmap == null
                    || preparedSticker == null
                    || isBusy) {
                return true;
            }
            RectF imageRect = resolveDisplayedImageRect();
            if (imageRect == null || !imageRect.contains(event.getX(), event.getY())) {
                return true;
            }
            selectedX = (event.getX() - imageRect.left) / imageRect.width();
            selectedY = (event.getY() - imageRect.top) / imageRect.height();
            updateMarkerPosition(imageRect);
            rerunSelectionFromTap();
            return true;
        });

        loadSourceBitmap();
    }

    @Override
    protected void onDestroy() {
        backgroundExecutor.shutdownNow();
        if (isFinishing() && deleteInputAfter && !inputConsumed) {
            StickerAssetStore.deleteIfExists(inputPath);
        }
        super.onDestroy();
    }

    private void loadSourceBitmap() {
        setBusy(true, R.string.sticker_cutout_loading);
        backgroundExecutor.execute(() -> {
            long startMs = SystemClock.elapsedRealtime();
            try {
                Bitmap bitmap = StickerLibraryGenerator.decodeSourceBitmap(inputPath);
                StickerBitmapProcessor.PreparedSticker prepared = StickerBitmapProcessor.prepareSticker(this, bitmap);
                StickerBitmapProcessor.ProcessedSticker processedSticker = prepared.getCurrentSelection();
                Log.d(
                        PERF_TAG,
                        "cutoutActivity.load bitmap=" + bitmap.getWidth() + "x" + bitmap.getHeight()
                                + " total=" + (SystemClock.elapsedRealtime() - startMs) + "ms"
                );
                runOnUiThread(() -> {
                    sourceBitmap = bitmap;
                    preparedSticker = prepared;
                    currentProcessedSticker = processedSticker;
                    previewView.setImageBitmap(processedSticker.getPreviewBitmap());
                    hintView.setText(R.string.sticker_cutout_auto_ready_hint);
                    actionButton.setEnabled(true);
                    actionButton.setAlpha(1f);
                    setBusy(false, 0);
                });
            } catch (Exception exception) {
                runOnUiThread(() -> {
                    setBusy(false, 0);
                    toast(R.string.sticker_library_generate_failed);
                    finish();
                });
            }
        });
    }

    private void rerunSelectionFromTap() {
        if (preparedSticker == null || isBusy) {
            return;
        }
        setBusy(true, R.string.sticker_cutout_retargeting);
        backgroundExecutor.execute(() -> {
            long startMs = SystemClock.elapsedRealtime();
            try {
                StickerBitmapProcessor.ProcessedSticker processedSticker =
                        preparedSticker.selectSubject(selectedX, selectedY);
                Log.d(
                        PERF_TAG,
                        "cutoutActivity.retarget tap=(" + selectedX + "," + selectedY + ") total="
                                + (SystemClock.elapsedRealtime() - startMs) + "ms"
                );
                runOnUiThread(() -> {
                    currentProcessedSticker = processedSticker;
                    previewView.setImageBitmap(processedSticker.getPreviewBitmap());
                    hintView.setText(R.string.sticker_cutout_ready_hint);
                    actionButton.setEnabled(true);
                    actionButton.setAlpha(1f);
                    setBusy(false, 0);
                });
            } catch (Exception exception) {
                runOnUiThread(() -> {
                    hintView.setText(R.string.sticker_cutout_auto_ready_hint);
                    setBusy(false, 0);
                    toast(R.string.sticker_library_generate_failed);
                });
            }
        });
    }

    private void generateSticker() {
        if (sourceBitmap == null || currentProcessedSticker == null || isBusy) {
            return;
        }
        setBusy(true, R.string.sticker_library_generating);
        backgroundExecutor.execute(() -> {
            long startMs = SystemClock.elapsedRealtime();
            try {
                StickerLibraryGenerator.GeneratedSticker generatedSticker =
                        StickerLibraryGenerator.createLibrarySticker(this, currentProcessedSticker);
                Log.d(
                        PERF_TAG,
                        "cutoutActivity.generate total=" + (SystemClock.elapsedRealtime() - startMs) + "ms"
                );
                inputConsumed = true;
                if (deleteInputAfter) {
                    StickerAssetStore.deleteIfExists(inputPath);
                }
                runOnUiThread(() -> {
                    setBusy(false, 0);
                    Intent result = new Intent();
                    result.putExtra(EXTRA_RESULT_STICKER_PATH, generatedSticker.getStickerPath());
                    setResult(RESULT_OK, result);
                    finish();
                });
            } catch (Exception exception) {
                runOnUiThread(() -> {
                    setBusy(false, 0);
                    toast(R.string.sticker_library_generate_failed);
                });
            }
        });
    }

    private void setBusy(boolean busy, int progressMessageRes) {
        isBusy = busy;
        progressOverlay.setVisibility(busy ? View.VISIBLE : View.GONE);
        if (busy && progressMessageRes != 0) {
            progressTextView.setText(progressMessageRes);
        }
    }

    private void updateMarkerPosition(@NonNull RectF imageRect) {
        int markerWidth = markerView.getWidth() > 0 ? markerView.getWidth() : dpToPx(22);
        int markerHeight = markerView.getHeight() > 0 ? markerView.getHeight() : dpToPx(22);
        markerView.setVisibility(View.VISIBLE);
        markerView.setX(imageRect.left + imageRect.width() * selectedX - markerWidth / 2f);
        markerView.setY(imageRect.top + imageRect.height() * selectedY - markerHeight / 2f);
    }

    private RectF resolveDisplayedImageRect() {
        if (sourceBitmap == null || previewView.getWidth() <= 0 || previewView.getHeight() <= 0) {
            return null;
        }
        float imageWidth = sourceBitmap.getWidth();
        float imageHeight = sourceBitmap.getHeight();
        float frameWidth = previewView.getWidth();
        float frameHeight = previewView.getHeight();
        float scale = Math.min(frameWidth / imageWidth, frameHeight / imageHeight);
        float displayedWidth = imageWidth * scale;
        float displayedHeight = imageHeight * scale;
        float left = previewView.getLeft() + (frameWidth - displayedWidth) / 2f;
        float top = previewView.getTop() + (frameHeight - displayedHeight) / 2f;
        return new RectF(left, top, left + displayedWidth, top + displayedHeight);
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private void toast(int stringRes) {
        Toast.makeText(this, stringRes, Toast.LENGTH_SHORT).show();
    }
}
