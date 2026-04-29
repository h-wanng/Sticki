package dev.wang.sticki;

import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.Spannable;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.Window;
import android.view.WindowManager;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.io.File;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import dev.wang.sticki.data.NoteDatabaseHelper;
import dev.wang.sticki.data.NoteItem;
import dev.wang.sticki.data.NoteStickerItem;
import dev.wang.sticki.util.AppLocaleManager;
import dev.wang.sticki.util.StickerAssetStore;
import dev.wang.sticki.view.SelectionAwareEditText;
import dev.wang.sticki.view.StickerAwareTextPreviewView;
import dev.wang.sticki.view.StickerBoardLayout;

public class NoteEditorActivity extends AppCompatActivity {

    public static final String EXTRA_NOTE_ID = "extra_note_id";
    public static final String EXTRA_INITIAL_STICKER_PATH = "extra_initial_sticker_path";

    private static final int MAX_STICKERS = 6;

    private boolean isApplyingFormatting = false;
    private boolean isMetaExpanded = false;
    private int selectedWeatherIndex = 0;
    private int selectedMoodIndex = 0;

    private ImageButton[] weatherButtons;
    private ImageButton[] moodButtons;
    private View metaDetailPanel;
    private TextView metaSummaryValueView;
    private ImageView summaryWeatherIconView;
    private ImageView summaryMoodIconView;
    private ImageView metaToggleIconView;
    private EditText tagInputView;
    private SelectionAwareEditText noteInputView;
    private StickerAwareTextPreviewView notePreviewView;
    private TextView editorTitleView;
    private TextView dateLabelView;
    private ImageButton deleteButton;
    private ImageButton addStickerButton;
    private View editorSheetShell;
    private View stickerDeleteTargetView;
    private StickerBoardLayout stickerBoardLayout;
    private NoteDatabaseHelper noteDatabaseHelper;
    private final List<NoteStickerItem> initialStickerItems = new ArrayList<>();
    private final Rect stickerDeleteTargetHitRect = new Rect();
    private long editingNoteId = -1L;
    private long originalCreatedAt = -1L;
    private String pendingCameraOutputPath;
    private int previewTouchSlop;
    private float previewTouchDownX;
    private float previewTouchDownY;
    private int previewTouchStartScrollY;
    private boolean previewTouchDragging;
    private int editorSheetBaseBottomMargin;
    private boolean isStickerDeleteTargetVisible;
    private boolean isStickerDeleteTargetHot;
    private boolean isStickerOperationInFlight;
    private boolean hasAppliedInitialSticker;

    private final ActivityResultLauncher<String> galleryStickerLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), this::handleGallerySticker);

    private final ActivityResultLauncher<Uri> cameraStickerLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), this::handleCameraStickerResult);

    private final ActivityResultLauncher<Intent> stickerLibraryLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                    return;
                }
                String stickerPath = result.getData().getStringExtra(StickerLibraryActivity.EXTRA_SELECTED_STICKER_PATH);
                if (TextUtils.isEmpty(stickerPath)) {
                    return;
                }
                try {
                    String noteStickerPath = StickerAssetStore.duplicateLibraryStickerToNote(this, stickerPath);
                    addStickerFromLocalPath(noteStickerPath, NoteStickerItem.CUTOUT_MODE_CUTOUT);
                } catch (Exception exception) {
                    toast(R.string.sticker_lab_add_failed);
                }
            });

    private final ActivityResultLauncher<Intent> stickerCutoutLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                    return;
                }
                String stickerPath = result.getData().getStringExtra(StickerCutoutActivity.EXTRA_RESULT_STICKER_PATH);
                if (TextUtils.isEmpty(stickerPath)) {
                    toast(R.string.sticker_lab_add_failed);
                    return;
                }
                try {
                    String noteStickerPath = StickerAssetStore.duplicateLibraryStickerToNote(this, stickerPath);
                    addStickerFromLocalPath(noteStickerPath, NoteStickerItem.CUTOUT_MODE_CUTOUT);
                } catch (Exception exception) {
                    toast(R.string.sticker_lab_add_failed);
                }
            });

    private final int[] weatherIconRes = new int[]{
            R.drawable.ic_weather_sunny,
            R.drawable.ic_weather_cloudy,
            R.drawable.ic_weather_rainy,
            R.drawable.ic_weather_sleet,
            R.drawable.ic_weather_windy,
            R.drawable.ic_weather_snowy
    };

    private final int[] moodIconRes = new int[]{
            R.drawable.ic_mood_smile,
            R.drawable.ic_mood_happy,
            R.drawable.ic_mood_sad,
            R.drawable.ic_mood_sorrow,
            R.drawable.ic_mood_unhappy,
            R.drawable.ic_mood_disdain
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppLocaleManager.applyStoredLocale(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_note_editor);

        Window window = getWindow();
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        View decorView = window.getDecorView();
        decorView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);

        noteDatabaseHelper = new NoteDatabaseHelper(this);
        ImageButton doneButton = findViewById(R.id.btn_done);
        editorTitleView = findViewById(R.id.tv_editor_title);
        addStickerButton = findViewById(R.id.btn_add_sticker);
        deleteButton = findViewById(R.id.btn_delete_note);
        editorSheetShell = findViewById(R.id.editor_sheet_shell);
        dateLabelView = findViewById(R.id.tv_editor_date);
        noteInputView = findViewById(R.id.et_note_input);
        notePreviewView = findViewById(R.id.note_preview_view);
        metaDetailPanel = findViewById(R.id.meta_detail_panel);
        metaSummaryValueView = findViewById(R.id.tv_meta_summary_value);
        summaryWeatherIconView = findViewById(R.id.iv_summary_weather);
        summaryMoodIconView = findViewById(R.id.iv_summary_mood);
        metaToggleIconView = findViewById(R.id.iv_meta_toggle);
        tagInputView = findViewById(R.id.et_tag_input);
        stickerBoardLayout = findViewById(R.id.sticker_board);
        stickerDeleteTargetView = findViewById(R.id.sticker_delete_target);
        previewTouchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        ViewGroup.MarginLayoutParams sheetShellLayoutParams =
                (ViewGroup.MarginLayoutParams) editorSheetShell.getLayoutParams();
        editorSheetBaseBottomMargin = sheetShellLayoutParams.bottomMargin;

        weatherButtons = new ImageButton[]{
                findViewById(R.id.btn_weather_sunny),
                findViewById(R.id.btn_weather_cloudy),
                findViewById(R.id.btn_weather_rainy),
                findViewById(R.id.btn_weather_sleet),
                findViewById(R.id.btn_weather_windy),
                findViewById(R.id.btn_weather_snowy)
        };
        moodButtons = new ImageButton[]{
                findViewById(R.id.btn_mood_smile),
                findViewById(R.id.btn_mood_happy),
                findViewById(R.id.btn_mood_sad),
                findViewById(R.id.btn_mood_sorrow),
                findViewById(R.id.btn_mood_unhappy),
                findViewById(R.id.btn_mood_disdain)
        };

        metaDetailPanel.setVisibility(View.GONE);
        stickerDeleteTargetView.setVisibility(View.GONE);
        stickerDeleteTargetView.setAlpha(0f);
        applyMetaExpandedState();
        populateFromIntent();
        bindStickerBoard();

        View metaSummaryBar = findViewById(R.id.meta_summary_bar);
        metaSummaryBar.setOnClickListener(v -> {
            isMetaExpanded = !isMetaExpanded;
            applyMetaExpandedState();
        });

        bindIconButtons(weatherButtons, index -> {
            selectedWeatherIndex = index;
            updateMetaValues();
        });
        bindIconButtons(moodButtons, index -> {
            selectedMoodIndex = index;
            updateMetaValues();
        });
        tagInputView.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void afterTextChanged(Editable editable) {
                updateMetaValues();
            }
        });

        noteInputView.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable editable) {
                applyNoteFormatting(editable, noteInputView);
                notePreviewView.setTextContent(editable == null ? "" : editable.toString());
                notePreviewView.post(() -> syncPreviewScroll(noteInputView.getScrollY()));
            }
        });
        noteInputView.setSelectionChangedListener((selStart, selEnd) -> updatePreviewSelection());
        noteInputView.setOnFocusChangeListener((v, hasFocus) -> updatePreviewSelection());
        noteInputView.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) ->
                syncPreviewScroll(scrollY));
        notePreviewView.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    previewTouchDownX = event.getX();
                    previewTouchDownY = event.getY();
                    previewTouchStartScrollY = noteInputView.getScrollY();
                    previewTouchDragging = false;
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    float deltaX = event.getX() - previewTouchDownX;
                    float deltaY = event.getY() - previewTouchDownY;
                    if (!previewTouchDragging
                            && Math.abs(deltaY) > previewTouchSlop
                            && Math.abs(deltaY) >= Math.abs(deltaX)) {
                        previewTouchDragging = true;
                    }
                    if (previewTouchDragging) {
                        driveEditorScroll(previewTouchStartScrollY - Math.round(deltaY));
                    }
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                    if (!previewTouchDragging) {
                        moveCaretToPreviewPosition(event.getX(), event.getY());
                    }
                    previewTouchDragging = false;
                    return true;
                case android.view.MotionEvent.ACTION_CANCEL:
                    previewTouchDragging = false;
                    return true;
                default:
                    return false;
            }
        });
        notePreviewView.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                syncPreviewScroll(noteInputView.getScrollY()));
        bindWindowInsets();

        noteInputView.post(() -> {
            noteInputView.requestFocus();
            applyNoteFormatting(noteInputView.getText(), noteInputView);
            notePreviewView.setHintText(getString(R.string.editor_note_hint));
            notePreviewView.setTextContent(noteInputView.getText() == null ? "" : noteInputView.getText().toString());
            syncPreviewScroll(noteInputView.getScrollY());
            updatePreviewSelection();
        });

        addStickerButton.setOnClickListener(v -> showStickerSourceDialog());
        doneButton.setOnClickListener(v -> saveNoteAndFinish());
        deleteButton.setOnClickListener(v -> showDeleteDialog());
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
    }

    private void bindStickerBoard() {
        stickerBoardLayout.setStickerBoardListener(new StickerBoardLayout.StickerBoardListener() {
            @Override
            public void onStickerLayoutChanged(int stickerCount, int maxStickerBottomPx, List<RectF> exclusionRects) {
                notePreviewView.setExclusionRects(exclusionRects);
                updateStickerActionState(stickerCount);
                notePreviewView.post(() -> syncPreviewScroll(noteInputView.getScrollY()));
            }

            @Override
            public void onStickerDragStarted(float rawX, float rawY) {
                showStickerDeleteTarget();
                updateStickerDeleteTargetHot(rawX, rawY);
            }

            @Override
            public void onStickerDragLocationChanged(float rawX, float rawY) {
                updateStickerDeleteTargetHot(rawX, rawY);
            }

            @Override
            public boolean shouldDeleteStickerAt(float rawX, float rawY) {
                return isPointInsideStickerDeleteTarget(rawX, rawY);
            }

            @Override
            public void onStickerDragEnded(boolean deleted) {
                hideStickerDeleteTarget();
            }
        });
        stickerBoardLayout.post(() -> {
            configureStickerBounds();
            stickerBoardLayout.setStickerItems(initialStickerItems);
            if (initialStickerItems.isEmpty()) {
                notePreviewView.setExclusionRects(new ArrayList<>());
                updateStickerActionState(0);
            }
        });
        stickerBoardLayout.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                configureStickerBounds();
                if (stickerBoardLayout.getStickerCount() == 0 && !initialStickerItems.isEmpty()) {
                    stickerBoardLayout.setStickerItems(initialStickerItems);
                }
            }
        });
    }

    private void showStickerDeleteTarget() {
        if (stickerDeleteTargetView == null) {
            return;
        }
        isStickerDeleteTargetVisible = true;
        stickerDeleteTargetView.animate().cancel();
        if (stickerDeleteTargetView.getVisibility() != View.VISIBLE) {
            stickerDeleteTargetView.setVisibility(View.VISIBLE);
            stickerDeleteTargetView.setAlpha(0f);
            stickerDeleteTargetView.setScaleX(0.92f);
            stickerDeleteTargetView.setScaleY(0.92f);
            stickerDeleteTargetView.setTranslationY(dpToPx(8));
        }
        stickerDeleteTargetView.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(150L)
                .start();
    }

    private void hideStickerDeleteTarget() {
        if (stickerDeleteTargetView == null) {
            return;
        }
        isStickerDeleteTargetVisible = false;
        setStickerDeleteTargetHot(false);
        stickerDeleteTargetView.animate().cancel();
        stickerDeleteTargetView.animate()
                .alpha(0f)
                .scaleX(0.92f)
                .scaleY(0.92f)
                .translationY(dpToPx(8))
                .setDuration(140L)
                .withEndAction(() -> {
                    if (!isStickerDeleteTargetVisible) {
                        stickerDeleteTargetView.setVisibility(View.GONE);
                        stickerDeleteTargetView.setTranslationY(0f);
                        stickerDeleteTargetView.setScaleX(1f);
                        stickerDeleteTargetView.setScaleY(1f);
                    }
                })
                .start();
    }

    private void updateStickerDeleteTargetHot(float rawX, float rawY) {
        setStickerDeleteTargetHot(isPointInsideStickerDeleteTarget(rawX, rawY));
    }

    private boolean isPointInsideStickerDeleteTarget(float rawX, float rawY) {
        if (stickerDeleteTargetView == null || stickerDeleteTargetView.getVisibility() != View.VISIBLE) {
            return false;
        }
        if (!stickerDeleteTargetView.getGlobalVisibleRect(stickerDeleteTargetHitRect)) {
            return false;
        }
        stickerDeleteTargetHitRect.inset(-dpToPx(18), -dpToPx(14));
        return stickerDeleteTargetHitRect.contains(Math.round(rawX), Math.round(rawY));
    }

    private void setStickerDeleteTargetHot(boolean hot) {
        if (isStickerDeleteTargetHot == hot || stickerDeleteTargetView == null) {
            return;
        }
        isStickerDeleteTargetHot = hot;
        stickerDeleteTargetView.setSelected(hot);
        if (hot) {
            stickerDeleteTargetView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        stickerDeleteTargetView.animate()
                .scaleX(hot ? 1.12f : 1f)
                .scaleY(hot ? 1.12f : 1f)
                .setDuration(120L)
                .start();
    }

    private void configureStickerBounds() {
        if (stickerBoardLayout.getHeight() <= 0) {
            return;
        }
        int reservedBottom = dpToPx(24);
        stickerBoardLayout.setBottomReservedPx(reservedBottom);
    }

    private void updateStickerActionState(int stickerCount) {
        boolean canAddMore = stickerCount < MAX_STICKERS && !isStickerOperationInFlight;
        addStickerButton.setAlpha(canAddMore ? 1f : 0.46f);
        addStickerButton.setEnabled(canAddMore);
    }

    private void showStickerSourceDialog() {
        if (isStickerOperationInFlight) {
            toast(R.string.sticker_library_generating);
            return;
        }
        if (stickerBoardLayout.getStickerCount() >= MAX_STICKERS) {
            toast(R.string.sticker_lab_limit_reached);
            return;
        }

        View dialogView = getLayoutInflater().inflate(R.layout.dialog_profile_info, null, false);
        TextView titleView = dialogView.findViewById(R.id.tv_profile_info_title);
        TextView subtitleView = dialogView.findViewById(R.id.tv_profile_info_subtitle);
        LinearLayout contentLayout = dialogView.findViewById(R.id.layout_profile_info_content);
        TextView primaryButton = dialogView.findViewById(R.id.btn_profile_info_primary);
        TextView secondaryButton = dialogView.findViewById(R.id.btn_profile_info_secondary);

        titleView.setText(R.string.sticker_lab_source_title);
        subtitleView.setText(R.string.sticker_lab_source_subtitle);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        contentLayout.addView(createSourceOption(
                R.string.sticker_lab_source_library,
                R.string.sticker_lab_source_library_subtitle,
                v -> {
                    dialog.dismiss();
                    launchStickerLibraryPicker();
                }
        ));
        contentLayout.addView(createSourceOption(
                R.string.sticker_lab_source_gallery,
                R.string.sticker_lab_source_gallery_subtitle,
                v -> {
                    dialog.dismiss();
                    galleryStickerLauncher.launch("image/*");
                }
        ));
        contentLayout.addView(createSourceOption(
                R.string.sticker_lab_source_camera,
                R.string.sticker_lab_source_camera_subtitle,
                v -> {
                    dialog.dismiss();
                    launchCameraStickerCapture();
                }
        ));

        primaryButton.setVisibility(View.GONE);
        secondaryButton.setVisibility(View.VISIBLE);
        secondaryButton.setText(R.string.profile_dialog_close);
        secondaryButton.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
        animateDialogSurface(dialogView);
    }

    private View createSourceOption(int titleRes, int subtitleRes, View.OnClickListener listener) {
        LinearLayout optionView = new LinearLayout(this);
        optionView.setOrientation(LinearLayout.VERTICAL);
        optionView.setBackgroundResource(R.drawable.bg_profile_stat_card);
        optionView.setClickable(true);
        optionView.setFocusable(true);
        optionView.setOnClickListener(listener);
        int padding = dpToPx(14);
        optionView.setPadding(padding, padding, padding, padding);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.bottomMargin = dpToPx(10);
        optionView.setLayoutParams(params);

        TextView titleView = new TextView(this);
        titleView.setText(titleRes);
        titleView.setTextColor(getColor(R.color.screen_title));
        titleView.setTextSize(15f);
        titleView.setTypeface(titleView.getTypeface(), android.graphics.Typeface.BOLD);
        optionView.addView(titleView);

        TextView subtitleView = new TextView(this);
        subtitleView.setText(subtitleRes);
        subtitleView.setTextColor(getColor(R.color.screen_subtitle));
        subtitleView.setTextSize(13f);
        subtitleView.setLineSpacing(0f, 1.1f);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        subtitleParams.topMargin = dpToPx(6);
        subtitleView.setLayoutParams(subtitleParams);
        optionView.addView(subtitleView);

        return optionView;
    }

    private void launchCameraStickerCapture() {
        try {
            File outputFile = StickerAssetStore.createCameraOutputFile(this);
            pendingCameraOutputPath = outputFile.getAbsolutePath();
            Uri outputUri = FileProvider.getUriForFile(
                    this,
                    getPackageName() + ".fileprovider",
                    outputFile
            );
            cameraStickerLauncher.launch(outputUri);
        } catch (Exception exception) {
            pendingCameraOutputPath = null;
            toast(R.string.sticker_lab_add_failed);
        }
    }

    private void handleGallerySticker(@Nullable Uri sourceUri) {
        if (sourceUri == null) {
            return;
        }
        try {
            String inputPath = StickerAssetStore.copyIntoCutoutInputStorage(this, sourceUri);
            launchStickerCutout(inputPath, true);
        } catch (Exception exception) {
            toast(R.string.sticker_lab_add_failed);
        }
    }

    private void handleCameraStickerResult(boolean success) {
        if (!success || TextUtils.isEmpty(pendingCameraOutputPath)) {
            cleanupPendingCameraOutput(true);
            return;
        }
        String inputPath = pendingCameraOutputPath;
        pendingCameraOutputPath = null;
        launchStickerCutout(inputPath, true);
    }

    private void cleanupPendingCameraOutput(boolean deleteFile) {
        if (deleteFile && !TextUtils.isEmpty(pendingCameraOutputPath)) {
            new File(pendingCameraOutputPath).delete();
        }
        pendingCameraOutputPath = null;
    }

    private void launchStickerLibraryPicker() {
        Intent intent = new Intent(this, StickerLibraryActivity.class);
        intent.putExtra(StickerLibraryActivity.EXTRA_PICK_MODE, true);
        stickerLibraryLauncher.launch(intent);
    }

    private void launchStickerCutout(@NonNull String inputPath, boolean deleteInputAfter) {
        Intent intent = new Intent(this, StickerCutoutActivity.class);
        intent.putExtra(StickerCutoutActivity.EXTRA_INPUT_PATH, inputPath);
        intent.putExtra(StickerCutoutActivity.EXTRA_DELETE_INPUT_AFTER, deleteInputAfter);
        stickerCutoutLauncher.launch(intent);
    }

    private void setStickerOperationInFlight(boolean inFlight) {
        isStickerOperationInFlight = inFlight;
        updateStickerActionState(stickerBoardLayout == null ? 0 : stickerBoardLayout.getStickerCount());
    }

    private void addStickerFromLocalPath(String localPath, @NonNull String cutoutMode) {
        if (TextUtils.isEmpty(localPath)) {
            toast(R.string.sticker_lab_add_failed);
            return;
        }
        if (stickerBoardLayout.getStickerCount() >= MAX_STICKERS) {
            toast(R.string.sticker_lab_limit_reached);
            return;
        }
        stickerBoardLayout.post(() -> {
            NoteStickerItem stickerItem = createStickerItem(localPath, cutoutMode);
            if (stickerItem == null) {
                toast(R.string.sticker_lab_add_failed);
                return;
            }
            stickerBoardLayout.addSticker(stickerItem);
        });
    }

    @Nullable
    private NoteStickerItem createStickerItem(String localPath, @NonNull String cutoutMode) {
        if (stickerBoardLayout.getWidth() <= 0 || stickerBoardLayout.getHeight() <= 0) {
            return null;
        }

        float aspectRatio = resolveStickerAspectRatio(localPath);
        float boardWidth = stickerBoardLayout.getWidth();
        float boardHeight = stickerBoardLayout.getHeight();
        float widthRatio = 0.34f;
        float targetWidthPx = boardWidth * widthRatio;
        float targetHeightPx = targetWidthPx / aspectRatio;
        float heightRatio = targetHeightPx / boardHeight;

        if (heightRatio > 0.34f) {
            float shrinkFactor = 0.34f / heightRatio;
            widthRatio *= shrinkFactor;
            heightRatio *= shrinkFactor;
        }

        widthRatio = clamp(widthRatio, 0.24f, 0.42f);
        heightRatio = clamp(heightRatio, 0.18f, 0.34f);

        int stickerCount = stickerBoardLayout.getStickerCount();
        float maxX = Math.max(0.02f, 0.92f - widthRatio);
        float x = Math.min(maxX, 0.08f + (stickerCount % 3) * 0.18f);
        float maxY = Math.max(0.08f, 0.96f - heightRatio);
        float y = Math.min(maxY, 0.66f + (stickerCount / 2) * 0.05f + (stickerCount % 2) * 0.02f);

        NoteStickerItem stickerItem = new NoteStickerItem();
        stickerItem.setId(UUID.randomUUID().toString());
        stickerItem.setLocalPath(localPath);
        stickerItem.setCutoutMode(cutoutMode);
        stickerItem.setX(x);
        stickerItem.setY(y);
        stickerItem.setWidth(widthRatio);
        stickerItem.setHeight(heightRatio);
        stickerItem.setRotationDegrees(0f);
        stickerItem.setScale(1f);
        stickerItem.setZIndex(stickerCount);
        return stickerItem;
    }

    private float resolveStickerAspectRatio(String localPath) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(localPath, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return 1f;
        }
        return bounds.outWidth / (float) bounds.outHeight;
    }

    private void bindIconButtons(ImageButton[] buttons, OnMetaOptionSelected listener) {
        for (int i = 0; i < buttons.length; i++) {
            final int index = i;
            buttons[i].setOnClickListener(v -> listener.onSelected(index));
        }
    }

    private void updateMetaValues() {
        updateButtonStates(weatherButtons, selectedWeatherIndex);
        updateButtonStates(moodButtons, selectedMoodIndex);
        summaryWeatherIconView.setImageResource(weatherIconRes[selectedWeatherIndex]);
        summaryMoodIconView.setImageResource(moodIconRes[selectedMoodIndex]);
        String tagText = tagInputView.getText() == null ? "" : tagInputView.getText().toString().trim();
        metaSummaryValueView.setText(tagText.isEmpty() ? getString(R.string.editor_meta_summary_placeholder) : tagText);
    }

    private void updateButtonStates(ImageButton[] buttons, int selectedIndex) {
        for (int i = 0; i < buttons.length; i++) {
            boolean isSelected = i == selectedIndex;
            buttons[i].setSelected(isSelected);
            buttons[i].setAlpha(isSelected ? 1f : 0.42f);
            buttons[i].setScaleX(isSelected ? 1f : 0.94f);
            buttons[i].setScaleY(isSelected ? 1f : 0.94f);
        }
    }

    private void saveNoteAndFinish() {
        if (isStickerLabMode()) {
            finish();
            return;
        }
        String rawContent = noteInputView.getText() == null ? "" : noteInputView.getText().toString();
        String trimmedContent = rawContent.trim();
        String tagValue = tagInputView.getText() == null ? "" : tagInputView.getText().toString().trim();
        List<NoteStickerItem> stickers = stickerBoardLayout.getStickerItems();

        if (trimmedContent.isEmpty() && tagValue.isEmpty() && stickers.isEmpty()) {
            finish();
            return;
        }

        NoteItem noteItem = buildNoteItem(rawContent, tagValue, stickers);
        if (editingNoteId >= 0L) {
            noteItem.setId(editingNoteId);
            noteDatabaseHelper.updateNote(noteItem);
        } else {
            noteDatabaseHelper.insertNote(noteItem);
        }
        setResult(RESULT_OK);
        finish();
    }

    private NoteItem buildNoteItem(String rawContent, String tagValue, List<NoteStickerItem> stickers) {
        NoteItem noteItem = new NoteItem();
        String normalizedContent = rawContent == null ? "" : rawContent;
        String[] parsedContent = splitTitleAndBody(normalizedContent);
        long now = System.currentTimeMillis();

        noteItem.setTitle(parsedContent[0]);
        noteItem.setBody(parsedContent[1]);
        noteItem.setRawContent(normalizedContent);
        noteItem.setTag(tagValue);
        noteItem.setWeatherIndex(selectedWeatherIndex);
        noteItem.setMoodIndex(selectedMoodIndex);
        noteItem.setStickers(stickers);
        noteItem.setCreatedAt(originalCreatedAt > 0L ? originalCreatedAt : now);
        noteItem.setUpdatedAt(now);
        return noteItem;
    }

    private String[] splitTitleAndBody(String rawContent) {
        String normalizedContent = rawContent == null ? "" : rawContent;
        int newlineIndex = normalizedContent.indexOf('\n');
        if (newlineIndex < 0) {
            String singleLine = normalizedContent.trim();
            return new String[]{singleLine, ""};
        }

        String title = normalizedContent.substring(0, newlineIndex).trim();
        String body = normalizedContent.substring(newlineIndex + 1).trim();
        return new String[]{title, body};
    }

    private void applyNoteFormatting(Editable editable, EditText noteInput) {
        if (isApplyingFormatting || editable == null) {
            return;
        }

        isApplyingFormatting = true;
        int selectionStart = noteInput.getSelectionStart();
        int selectionEnd = noteInput.getSelectionEnd();

        StyleSpan[] styleSpans = editable.getSpans(0, editable.length(), StyleSpan.class);
        for (StyleSpan span : styleSpans) {
            editable.removeSpan(span);
        }

        RelativeSizeSpan[] sizeSpans = editable.getSpans(0, editable.length(), RelativeSizeSpan.class);
        for (RelativeSizeSpan span : sizeSpans) {
            editable.removeSpan(span);
        }

        int newlineIndex = editable.toString().indexOf('\n');
        int firstLineEnd = newlineIndex >= 0 ? newlineIndex : editable.length();
        int titleEnd = firstLineEnd;

        while (titleEnd > 0 && Character.isWhitespace(editable.charAt(titleEnd - 1))
                && editable.charAt(titleEnd - 1) != '\n') {
            titleEnd--;
        }

        if (titleEnd > 0) {
            editable.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), 0, titleEnd,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            editable.setSpan(new RelativeSizeSpan(1.24f), 0, titleEnd,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        int safeStart = Math.max(0, Math.min(selectionStart, editable.length()));
        int safeEnd = Math.max(0, Math.min(selectionEnd, editable.length()));
        noteInput.setSelection(safeStart, safeEnd);
        isApplyingFormatting = false;
    }

    private void populateFromIntent() {
        editingNoteId = getIntent().getLongExtra(EXTRA_NOTE_ID, -1L);
        if (editingNoteId < 0L) {
            editorTitleView.setText(isStickerLabMode()
                    ? R.string.sticker_lab_header_title
                    : R.string.editor_header_title);
            dateLabelView.setText(formatDateLabel(System.currentTimeMillis()));
            deleteButton.setVisibility(View.GONE);
            updateMetaValues();
            maybeApplyInitialSticker();
            return;
        }

        NoteItem noteItem = noteDatabaseHelper.getNoteById(editingNoteId);
        if (noteItem == null) {
            editingNoteId = -1L;
            editorTitleView.setText(R.string.editor_header_title);
            dateLabelView.setText(formatDateLabel(System.currentTimeMillis()));
            deleteButton.setVisibility(View.GONE);
            updateMetaValues();
            return;
        }

        originalCreatedAt = noteItem.getCreatedAt();
        initialStickerItems.clear();
        initialStickerItems.addAll(noteItem.getStickers());
        noteInputView.setText(noteItem.getRawContent());
        noteInputView.setSelection(noteInputView.length());
        tagInputView.setText(safeText(noteItem.getTag()));
        selectedWeatherIndex = clampIndex(noteItem.getWeatherIndex(), weatherIconRes.length);
        selectedMoodIndex = clampIndex(noteItem.getMoodIndex(), moodIconRes.length);
        editorTitleView.setText(R.string.editor_edit_title);
        dateLabelView.setText(formatDateLabel(originalCreatedAt));
        deleteButton.setVisibility(View.VISIBLE);
        updateMetaValues();
        notePreviewView.setTextContent(noteInputView.getText() == null ? "" : noteInputView.getText().toString());
        updatePreviewSelection();
    }

    private void maybeApplyInitialSticker() {
        if (hasAppliedInitialSticker) {
            return;
        }
        String initialStickerPath = getIntent().getStringExtra(EXTRA_INITIAL_STICKER_PATH);
        if (TextUtils.isEmpty(initialStickerPath)) {
            return;
        }
        hasAppliedInitialSticker = true;
        stickerBoardLayout.post(() -> addStickerFromLocalPath(
                initialStickerPath,
                NoteStickerItem.CUTOUT_MODE_CUTOUT
        ));
    }

    private void showDeleteDialog() {
        if (editingNoteId < 0L) {
            return;
        }

        View dialogView = getLayoutInflater().inflate(R.layout.dialog_profile_info, null, false);
        TextView titleView = dialogView.findViewById(R.id.tv_profile_info_title);
        TextView subtitleView = dialogView.findViewById(R.id.tv_profile_info_subtitle);
        LinearLayout contentLayout = dialogView.findViewById(R.id.layout_profile_info_content);
        TextView primaryButton = dialogView.findViewById(R.id.btn_profile_info_primary);
        TextView secondaryButton = dialogView.findViewById(R.id.btn_profile_info_secondary);

        titleView.setText(R.string.editor_delete_dialog_title);
        subtitleView.setText(R.string.editor_delete_dialog_subtitle);

        TextView summaryView = new TextView(this);
        summaryView.setBackgroundResource(R.drawable.bg_profile_stat_card);
        int padding = dpToPx(14);
        summaryView.setPadding(padding, padding, padding, padding);
        summaryView.setText(R.string.editor_delete_dialog_body);
        summaryView.setTextColor(getColor(R.color.screen_subtitle));
        summaryView.setTextSize(14f);
        LinearLayout.LayoutParams summaryParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        summaryParams.bottomMargin = dpToPx(10);
        summaryView.setLayoutParams(summaryParams);
        contentLayout.addView(summaryView);

        primaryButton.setText(R.string.editor_delete_action);
        secondaryButton.setVisibility(View.VISIBLE);
        secondaryButton.setText(R.string.profile_dialog_close);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        secondaryButton.setOnClickListener(v -> dialog.dismiss());
        primaryButton.setOnClickListener(v -> {
            noteDatabaseHelper.deleteNote(editingNoteId);
            setResult(RESULT_OK);
            dialog.dismiss();
            finish();
        });

        dialog.show();
        animateDialogSurface(dialogView);
    }

    private void animateDialogSurface(View dialogView) {
        dialogView.setAlpha(0f);
        dialogView.setTranslationY(dpToPx(20));
        dialogView.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(220L)
                .start();
    }

    private void applyMetaExpandedState() {
        metaDetailPanel.setVisibility(isMetaExpanded ? View.VISIBLE : View.GONE);
        metaToggleIconView.setRotation(isMetaExpanded ? 90f : 0f);
    }

    private String formatDateLabel(long timestamp) {
        return DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault())
                .format(new Date(timestamp));
    }

    @NonNull
    private String safeText(@Nullable String value) {
        return value == null ? "" : value;
    }

    private int clampIndex(int index, int size) {
        if (size <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(index, size - 1));
    }

    private float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private void toast(int stringRes) {
        Toast.makeText(this, stringRes, Toast.LENGTH_SHORT).show();
    }

    private void updatePreviewSelection() {
        if (notePreviewView == null || noteInputView == null) {
            return;
        }
        int start = Math.max(0, noteInputView.getSelectionStart());
        int end = Math.max(0, noteInputView.getSelectionEnd());
        notePreviewView.setSelectionState(start, end, noteInputView.hasFocus());
    }

    private void moveCaretToPreviewPosition(float x, float y) {
        if (noteInputView == null || notePreviewView == null) {
            return;
        }
        int target = notePreviewView.getOffsetForPosition(x, y);
        int safeTarget = Math.max(0, Math.min(target, noteInputView.length()));
        noteInputView.requestFocus();
        noteInputView.setSelection(safeTarget);
        updatePreviewSelection();

        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(noteInputView, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void bindWindowInsets() {
        if (editorSheetShell == null) {
            return;
        }
        ViewCompat.setOnApplyWindowInsetsListener(editorSheetShell, (v, insets) -> {
            int imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            int systemBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom;
            int extraBottom = Math.max(0, imeBottom - systemBottom);
            ViewGroup.MarginLayoutParams layoutParams = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
            int targetBottomMargin = editorSheetBaseBottomMargin + extraBottom;
            if (layoutParams.bottomMargin != targetBottomMargin) {
                layoutParams.bottomMargin = targetBottomMargin;
                v.setLayoutParams(layoutParams);
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(editorSheetShell);
    }

    private void driveEditorScroll(int requestedScrollY) {
        if (noteInputView == null || notePreviewView == null) {
            return;
        }
        int inputMaxScroll = 0;
        if (noteInputView.getLayout() != null) {
            inputMaxScroll = Math.max(0,
                    noteInputView.getLayout().getHeight() - noteInputView.getHeight());
        }
        int inputScrollY = Math.max(0, Math.min(requestedScrollY, inputMaxScroll));
        if (noteInputView.getScrollY() != inputScrollY) {
            noteInputView.scrollTo(0, inputScrollY);
        }
        syncPreviewScroll(inputScrollY);
    }

    private void syncPreviewScroll(int requestedScrollY) {
        if (notePreviewView == null) {
            return;
        }
        int previewMaxScroll = Math.max(0,
                notePreviewView.getContentHeightPx() - notePreviewView.getHeight());
        int previewScrollY = Math.max(0, Math.min(requestedScrollY, previewMaxScroll));
        notePreviewView.setScrollOffsetY(previewScrollY);
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    protected boolean isStickerLabMode() {
        return false;
    }

    private interface OnMetaOptionSelected {
        void onSelected(int index);
    }

    private abstract static class SimpleTextWatcher implements TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }
    }
}
