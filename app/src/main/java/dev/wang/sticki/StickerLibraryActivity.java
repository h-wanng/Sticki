package dev.wang.sticki;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import dev.wang.sticki.util.AppLocaleManager;
import dev.wang.sticki.util.StickerAssetStore;

public class StickerLibraryActivity extends AppCompatActivity {

    public static final String EXTRA_PICK_MODE = "extra_pick_mode";
    public static final String EXTRA_SELECTED_STICKER_PATH = "extra_selected_sticker_path";

    private RecyclerView stickerRecyclerView;
    private View emptyView;
    private View progressOverlay;
    private TextView progressTextView;
    private TextView subtitleView;

    private final List<File> stickerFiles = new ArrayList<>();
    private StickerLibraryAdapter adapter;
    private String pendingCameraOutputPath;
    private boolean isOperationInFlight;
    private boolean pickMode;

    private final ActivityResultLauncher<String> galleryLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), this::handleGallerySelection);

    private final ActivityResultLauncher<Uri> cameraLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), this::handleCameraResult);

    private final ActivityResultLauncher<Intent> cutoutLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                    return;
                }
                String stickerPath = result.getData().getStringExtra(StickerCutoutActivity.EXTRA_RESULT_STICKER_PATH);
                if (TextUtils.isEmpty(stickerPath)) {
                    toast(R.string.sticker_library_generate_failed);
                    return;
                }
                toast(R.string.sticker_library_generate_success);
                if (pickMode) {
                    returnSelectedSticker(stickerPath);
                } else {
                    refreshStickerGrid();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppLocaleManager.applyStoredLocale(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sticker_library);

        pickMode = getIntent().getBooleanExtra(EXTRA_PICK_MODE, false);

        TextView titleView = findViewById(R.id.tv_sticker_library_title);
        subtitleView = findViewById(R.id.tv_sticker_library_subtitle);
        stickerRecyclerView = findViewById(R.id.rv_sticker_library);
        emptyView = findViewById(R.id.layout_sticker_library_empty);
        progressOverlay = findViewById(R.id.layout_sticker_library_progress);
        progressTextView = findViewById(R.id.tv_sticker_library_progress);
        TextView closeButton = findViewById(R.id.btn_sticker_library_close);
        TextView addFromGalleryButton = findViewById(R.id.btn_sticker_library_add_gallery);
        TextView addFromCameraButton = findViewById(R.id.btn_sticker_library_add_camera);

        titleView.setText(pickMode
                ? R.string.sticker_library_pick_title
                : R.string.sticker_library_title);
        subtitleView.setText(pickMode
                ? R.string.sticker_library_pick_subtitle
                : R.string.sticker_library_subtitle);

        adapter = new StickerLibraryAdapter(stickerFiles, file -> {
            if (pickMode) {
                returnSelectedSticker(file.getAbsolutePath());
            } else {
                showStickerActionDialog(file);
            }
        });
        stickerRecyclerView.setLayoutManager(new GridLayoutManager(this, 3));
        stickerRecyclerView.setAdapter(adapter);

        closeButton.setOnClickListener(v -> finish());
        addFromGalleryButton.setOnClickListener(v -> {
            if (isOperationInFlight) {
                return;
            }
            galleryLauncher.launch("image/*");
        });
        addFromCameraButton.setOnClickListener(v -> {
            if (isOperationInFlight) {
                return;
            }
            launchCameraCapture();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStickerGrid();
    }

    private void refreshStickerGrid() {
        stickerFiles.clear();
        stickerFiles.addAll(StickerAssetStore.listLibraryStickerFiles(this));
        adapter.notifyDataSetChanged();
        emptyView.setVisibility(stickerFiles.isEmpty() ? View.VISIBLE : View.GONE);
        subtitleView.setText(getString(
                pickMode ? R.string.sticker_library_pick_subtitle_count : R.string.sticker_library_subtitle_count,
                stickerFiles.size()
        ));
    }

    private void launchCameraCapture() {
        try {
            File outputFile = StickerAssetStore.createCameraOutputFile(this);
            pendingCameraOutputPath = outputFile.getAbsolutePath();
            Uri outputUri = FileProvider.getUriForFile(
                    this,
                    getPackageName() + ".fileprovider",
                    outputFile
            );
            cameraLauncher.launch(outputUri);
        } catch (Exception exception) {
            pendingCameraOutputPath = null;
            toast(R.string.sticker_library_generate_failed);
        }
    }

    private void handleGallerySelection(@Nullable Uri uri) {
        if (uri == null) {
            return;
        }
        try {
            String inputPath = StickerAssetStore.copyIntoCutoutInputStorage(this, uri);
            launchCutout(inputPath, true);
        } catch (Exception exception) {
            toast(R.string.sticker_library_generate_failed);
        }
    }

    private void handleCameraResult(boolean success) {
        if (!success || TextUtils.isEmpty(pendingCameraOutputPath)) {
            cleanupPendingCameraOutput(true);
            return;
        }
        String inputPath = pendingCameraOutputPath;
        pendingCameraOutputPath = null;
        launchCutout(inputPath, true);
    }

    private void cleanupPendingCameraOutput(boolean deleteFile) {
        if (deleteFile && !TextUtils.isEmpty(pendingCameraOutputPath)) {
            StickerAssetStore.deleteIfExists(pendingCameraOutputPath);
        }
        pendingCameraOutputPath = null;
    }

    private void launchCutout(@NonNull String inputPath, boolean deleteInputAfter) {
        Intent intent = new Intent(this, StickerCutoutActivity.class);
        intent.putExtra(StickerCutoutActivity.EXTRA_INPUT_PATH, inputPath);
        intent.putExtra(StickerCutoutActivity.EXTRA_DELETE_INPUT_AFTER, deleteInputAfter);
        cutoutLauncher.launch(intent);
    }

    private void showStickerActionDialog(@NonNull File stickerFile) {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_profile_info, null, false);
        TextView titleView = dialogView.findViewById(R.id.tv_profile_info_title);
        TextView subtitleView = dialogView.findViewById(R.id.tv_profile_info_subtitle);
        LinearLayout contentLayout = dialogView.findViewById(R.id.layout_profile_info_content);
        TextView primaryButton = dialogView.findViewById(R.id.btn_profile_info_primary);
        TextView secondaryButton = dialogView.findViewById(R.id.btn_profile_info_secondary);

        titleView.setText(R.string.sticker_library_actions_title);
        subtitleView.setText(getString(
                R.string.sticker_library_actions_subtitle,
                formatTimestamp(stickerFile.lastModified())
        ));
        contentLayout.addView(createActionRow(
                R.string.sticker_library_action_test,
                R.string.sticker_library_action_test_subtitle,
                v -> {
                    launchStickerTest(stickerFile.getAbsolutePath());
                }
        ));
        contentLayout.addView(createActionRow(
                R.string.sticker_library_action_delete,
                R.string.sticker_library_action_delete_subtitle,
                v -> {
                    showDeleteConfirmation(stickerFile);
                }
        ));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        primaryButton.setText(R.string.profile_dialog_close);
        secondaryButton.setVisibility(View.GONE);
        primaryButton.setOnClickListener(v -> dialog.dismiss());

        contentLayout.setTag(dialog);
        dialog.show();
        animateDialogSurface(dialogView);
    }

    private View createActionRow(int titleRes, int subtitleRes, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundResource(R.drawable.bg_profile_stat_card);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            Object parentTag = ((View) v.getParent()).getTag();
            if (parentTag instanceof AlertDialog) {
                ((AlertDialog) parentTag).dismiss();
            }
            listener.onClick(v);
        });

        int padding = dpToPx(14);
        row.setPadding(padding, padding, padding, padding);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.bottomMargin = dpToPx(10);
        row.setLayoutParams(params);

        TextView titleView = new TextView(this);
        titleView.setText(titleRes);
        titleView.setTextColor(getColor(R.color.screen_title));
        titleView.setTextSize(15f);
        titleView.setTypeface(titleView.getTypeface(), android.graphics.Typeface.BOLD);
        row.addView(titleView);

        TextView subtitleView = new TextView(this);
        subtitleView.setText(subtitleRes);
        subtitleView.setTextColor(getColor(R.color.screen_subtitle));
        subtitleView.setTextSize(13f);
        subtitleView.setLineSpacing(0f, 1.08f);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        subtitleParams.topMargin = dpToPx(6);
        subtitleView.setLayoutParams(subtitleParams);
        row.addView(subtitleView);
        return row;
    }

    private void showDeleteConfirmation(@NonNull File stickerFile) {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_profile_info, null, false);
        TextView titleView = dialogView.findViewById(R.id.tv_profile_info_title);
        TextView subtitleView = dialogView.findViewById(R.id.tv_profile_info_subtitle);
        LinearLayout contentLayout = dialogView.findViewById(R.id.layout_profile_info_content);
        TextView primaryButton = dialogView.findViewById(R.id.btn_profile_info_primary);
        TextView secondaryButton = dialogView.findViewById(R.id.btn_profile_info_secondary);

        titleView.setText(R.string.sticker_library_delete_title);
        subtitleView.setText(R.string.sticker_library_delete_subtitle);

        TextView detailView = new TextView(this);
        detailView.setBackgroundResource(R.drawable.bg_profile_stat_card);
        int padding = dpToPx(14);
        detailView.setPadding(padding, padding, padding, padding);
        detailView.setText(stickerFile.getName());
        detailView.setTextColor(getColor(R.color.screen_subtitle));
        detailView.setTextSize(14f);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        detailParams.bottomMargin = dpToPx(10);
        detailView.setLayoutParams(detailParams);
        contentLayout.addView(detailView);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        primaryButton.setText(R.string.sticker_library_action_delete);
        secondaryButton.setVisibility(View.VISIBLE);
        secondaryButton.setText(R.string.profile_dialog_close);
        secondaryButton.setOnClickListener(v -> dialog.dismiss());
        primaryButton.setOnClickListener(v -> {
            boolean deleted = StickerAssetStore.deleteLibrarySticker(stickerFile.getAbsolutePath());
            toast(deleted ? R.string.sticker_library_delete_success : R.string.sticker_library_delete_failed);
            dialog.dismiss();
            refreshStickerGrid();
        });
        dialog.show();
        animateDialogSurface(dialogView);
    }

    private void launchStickerTest(@NonNull String stickerPath) {
        Intent intent = new Intent(this, StickerLabActivity.class);
        intent.putExtra(NoteEditorActivity.EXTRA_INITIAL_STICKER_PATH, stickerPath);
        startActivity(intent);
    }

    private void returnSelectedSticker(@NonNull String stickerPath) {
        Intent result = new Intent();
        result.putExtra(EXTRA_SELECTED_STICKER_PATH, stickerPath);
        setResult(RESULT_OK, result);
        finish();
    }

    private void setOperationInFlight(boolean inFlight, int progressMessageRes) {
        isOperationInFlight = inFlight;
        progressOverlay.setVisibility(inFlight ? View.VISIBLE : View.GONE);
        if (inFlight && progressMessageRes != 0) {
            progressTextView.setText(progressMessageRes);
        }
    }

    private String formatTimestamp(long timestamp) {
        return DateFormat.getDateTimeInstance(
                DateFormat.MEDIUM,
                DateFormat.SHORT,
                Locale.getDefault()
        ).format(new Date(timestamp));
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

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private void toast(int stringRes) {
        Toast.makeText(this, stringRes, Toast.LENGTH_SHORT).show();
    }

    private static Bitmap decodePreviewBitmap(String localPath) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(localPath, bounds);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        options.inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, 320, 320);
        return BitmapFactory.decodeFile(localPath, options);
    }

    private static int calculateInSampleSize(int width, int height, int reqWidth, int reqHeight) {
        int inSampleSize = 1;
        if (height > reqHeight || width > reqWidth) {
            int halfHeight = height / 2;
            int halfWidth = width / 2;
            while ((halfHeight / inSampleSize) >= reqHeight
                    && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2;
            }
        }
        return Math.max(1, inSampleSize);
    }

    private interface StickerClickListener {
        void onStickerClicked(File file);
    }

    private static final class StickerLibraryAdapter
            extends RecyclerView.Adapter<StickerLibraryAdapter.StickerViewHolder> {

        private final List<File> files;
        private final StickerClickListener clickListener;

        private StickerLibraryAdapter(List<File> files, StickerClickListener clickListener) {
            this.files = files;
            this.clickListener = clickListener;
        }

        @NonNull
        @Override
        public StickerViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_sticker_library, parent, false);
            return new StickerViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull StickerViewHolder holder, int position) {
            File file = files.get(position);
            holder.bind(file, clickListener);
        }

        @Override
        public int getItemCount() {
            return files.size();
        }

        private static final class StickerViewHolder extends RecyclerView.ViewHolder {

            private final View cardView;
            private final android.widget.ImageView previewView;
            private final TextView labelView;

            private StickerViewHolder(@NonNull View itemView) {
                super(itemView);
                cardView = itemView.findViewById(R.id.layout_sticker_item_card);
                previewView = itemView.findViewById(R.id.iv_sticker_item_preview);
                labelView = itemView.findViewById(R.id.tv_sticker_item_label);
            }

            private void bind(File file, StickerClickListener clickListener) {
                Bitmap previewBitmap = decodePreviewBitmap(file.getAbsolutePath());
                previewView.setImageBitmap(previewBitmap);
                labelView.setText(file.getName().replace("sticker-library-", "").replace(".png", ""));
                cardView.setOnClickListener(v -> clickListener.onStickerClicked(file));
            }
        }
    }
}
