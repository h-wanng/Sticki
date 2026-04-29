package dev.wang.sticki.fragment;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Toast;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.FileProvider;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;

import java.io.BufferedReader;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.text.DateFormat;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import dev.wang.sticki.R;
import dev.wang.sticki.StickerLibraryActivity;
import dev.wang.sticki.data.NoteDatabaseHelper;
import dev.wang.sticki.data.NoteItem;
import dev.wang.sticki.util.NoteStickerJsonUtils;
import dev.wang.sticki.util.AppLocaleManager;
import dev.wang.sticki.util.StickerAssetStore;

public class ProfileFragment extends Fragment {

    private static final String PROFILE_PREFS = "profile_prefs";
    private static final String KEY_PROFILE_NAME = "profile_name";
    private static final String KEY_PROFILE_SIGNATURE = "profile_signature";
    private static final String KEY_PROFILE_AVATAR = "profile_avatar";
    private static final String KEY_HOME_PREVIEW_VISIBLE = "home_note_preview_visible";

    private NoteDatabaseHelper noteDatabaseHelper;
    private SharedPreferences profilePrefs;

    private TextView avatarInitialView;
    private TextView editProfileButton;
    private TextView profileNameView;
    private TextView profileSignatureView;
    private TextView streakValueView;
    private TextView streakSupportView;
    private TextView totalNotesValueView;
    private TextView monthNewValueView;
    private TextView activeDaysValueView;
    private TextView updatedValueView;
    private TextView topTagValueView;
    private TextView recordTimeValueView;
    private TextView homePreviewValueView;
    private TextView languageValueView;
    private TextView stickerCountValueView;
    private View manageHomePreviewRow;
    private View manageStickersRow;
    private View manageLanguageRow;
    private View manageTagsRow;
    private View manageImportRow;
    private View manageExportRow;
    private View manageAboutRow;
    private View[] weekBars;

    private final ActivityResultLauncher<String[]> importDocumentLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleImportUri);

    public ProfileFragment() {
    }

    public static ProfileFragment newInstance(String param1, String param2) {
        return new ProfileFragment();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_profile, container, false);
        noteDatabaseHelper = new NoteDatabaseHelper(requireContext());
        profilePrefs = requireContext().getSharedPreferences(PROFILE_PREFS, 0);

        avatarInitialView = view.findViewById(R.id.tv_profile_avatar_initial);
        editProfileButton = view.findViewById(R.id.btn_profile_edit);
        profileNameView = view.findViewById(R.id.tv_profile_name);
        profileSignatureView = view.findViewById(R.id.tv_profile_signature);
        streakValueView = view.findViewById(R.id.tv_profile_streak_value);
        streakSupportView = view.findViewById(R.id.tv_profile_streak_support);
        totalNotesValueView = view.findViewById(R.id.tv_profile_total_notes_value);
        monthNewValueView = view.findViewById(R.id.tv_profile_month_new_value);
        activeDaysValueView = view.findViewById(R.id.tv_profile_active_days_value);
        updatedValueView = view.findViewById(R.id.tv_profile_updated_value);
        topTagValueView = view.findViewById(R.id.tv_profile_top_tag_value);
        recordTimeValueView = view.findViewById(R.id.tv_profile_record_time_value);
        homePreviewValueView = view.findViewById(R.id.tv_profile_manage_home_preview_value);
        languageValueView = view.findViewById(R.id.tv_profile_manage_language_value);
        stickerCountValueView = view.findViewById(R.id.tv_profile_manage_stickers_value);
        manageHomePreviewRow = view.findViewById(R.id.row_profile_manage_home_preview);
        manageStickersRow = view.findViewById(R.id.row_profile_manage_stickers);
        manageLanguageRow = view.findViewById(R.id.row_profile_manage_language);
        manageTagsRow = view.findViewById(R.id.row_profile_manage_tags);
        manageImportRow = view.findViewById(R.id.row_profile_manage_import);
        manageExportRow = view.findViewById(R.id.row_profile_manage_export);
        manageAboutRow = view.findViewById(R.id.row_profile_manage_about);
        weekBars = new View[]{
                view.findViewById(R.id.view_profile_week_sun),
                view.findViewById(R.id.view_profile_week_mon),
                view.findViewById(R.id.view_profile_week_tue),
                view.findViewById(R.id.view_profile_week_wed),
                view.findViewById(R.id.view_profile_week_thu),
                view.findViewById(R.id.view_profile_week_fri),
                view.findViewById(R.id.view_profile_week_sat)
        };

        editProfileButton.setOnClickListener(v -> showEditProfileDialog());
        manageHomePreviewRow.setOnClickListener(v -> showHomePreviewDialog());
        manageStickersRow.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), StickerLibraryActivity.class)));
        manageLanguageRow.setOnClickListener(v -> showLanguageDialog());
        manageTagsRow.setOnClickListener(v -> showTagsDialog());
        manageImportRow.setOnClickListener(v -> showImportDialog());
        manageExportRow.setOnClickListener(v -> showExportDialog());
        manageAboutRow.setOnClickListener(v -> showAboutDialog());
        bindProfileIdentity();
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        bindProfileIdentity();
        bindHomePreviewSetting();
        bindLanguageSetting();
        bindStickerLibrarySetting();
        bindProfileStats();
    }

    private void bindProfileIdentity() {
        String name = getStoredProfileName();
        String signature = getStoredProfileSignature();
        profileNameView.setText(name);
        profileSignatureView.setText(signature);
        avatarInitialView.setText(getStoredAvatarInitial());
    }

    private void bindHomePreviewSetting() {
        homePreviewValueView.setText(isHomePreviewVisible()
                ? R.string.profile_home_preview_visible
                : R.string.profile_home_preview_hidden);
    }

    private void bindLanguageSetting() {
        languageValueView.setText(AppLocaleManager.isChineseSelected(requireContext())
                ? R.string.profile_language_simplified_chinese
                : R.string.profile_language_english);
    }

    private void bindStickerLibrarySetting() {
        int stickerCount = StickerAssetStore.listLibraryStickerFiles(requireContext()).size();
        stickerCountValueView.setText(getString(R.string.profile_manage_stickers_value, stickerCount));
    }

    private void bindProfileStats() {
        List<NoteItem> notes = noteDatabaseHelper.getAllNotes();
        Set<LocalDate> noteDates = noteDatabaseHelper.getNoteDates();
        YearMonth currentMonth = YearMonth.now();
        LocalDate today = LocalDate.now();
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
        LocalDate weekEndExclusive = weekStart.plusDays(7);

        int notesThisMonth = 0;
        int notesThisWeek = 0;
        long latestUpdatedAt = -1L;
        Map<String, Integer> tagCounts = new HashMap<>();
        int[] weekdayCounts = new int[7];
        int[] hourBucketCounts = new int[12];

        for (NoteItem note : notes) {
            LocalDate createdDate = Instant.ofEpochMilli(note.getCreatedAt())
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate();
            LocalTime createdTime = Instant.ofEpochMilli(note.getCreatedAt())
                    .atZone(ZoneId.systemDefault())
                    .toLocalTime();

            if (YearMonth.from(createdDate).equals(currentMonth)) {
                notesThisMonth++;
            }
            if (!createdDate.isBefore(weekStart) && createdDate.isBefore(weekEndExclusive)) {
                notesThisWeek++;
                weekdayCounts[createdDate.getDayOfWeek().getValue() % 7]++;
            }

            latestUpdatedAt = Math.max(latestUpdatedAt, note.getUpdatedAt());

            String tag = normalizeTag(note.getTag());
            if (!tag.isEmpty()) {
                Integer existing = tagCounts.get(tag);
                tagCounts.put(tag, existing == null ? 1 : existing + 1);
            }

            hourBucketCounts[createdTime.getHour() / 2]++;
        }

        totalNotesValueView.setText(String.valueOf(notes.size()));
        monthNewValueView.setText(String.valueOf(notesThisMonth));
        activeDaysValueView.setText(String.valueOf(noteDates.size()));
        updatedValueView.setText(latestUpdatedAt > 0L
                ? formatUpdatedValue(latestUpdatedAt)
                : getString(R.string.profile_updated_empty));

        int streakDays = calculateCurrentStreak(noteDates, today);
        streakValueView.setText(getString(R.string.profile_streak_value_format, streakDays));
        if (notesThisWeek <= 0) {
            streakSupportView.setText(R.string.profile_streak_support_empty);
        } else if (notesThisWeek == 1) {
            streakSupportView.setText(R.string.profile_notes_this_week_single);
        } else {
            streakSupportView.setText(getString(R.string.profile_notes_this_week_format, notesThisWeek));
        }

        topTagValueView.setText(resolveTopTag(tagCounts));
        recordTimeValueView.setText(resolveRecordTime(hourBucketCounts));
        updateWeekBars(weekdayCounts);
    }

    private int calculateCurrentStreak(Set<LocalDate> noteDates, LocalDate today) {
        if (noteDates.isEmpty()) {
            return 0;
        }

        LocalDate cursor = noteDates.contains(today) ? today
                : noteDates.contains(today.minusDays(1)) ? today.minusDays(1)
                : null;
        if (cursor == null) {
            return 0;
        }

        int streak = 0;
        while (noteDates.contains(cursor)) {
            streak++;
            cursor = cursor.minusDays(1);
        }
        return streak;
    }

    private String resolveTopTag(Map<String, Integer> tagCounts) {
        String topTag = "";
        int topCount = 0;
        for (Map.Entry<String, Integer> entry : tagCounts.entrySet()) {
            if (entry.getValue() > topCount) {
                topTag = entry.getKey();
                topCount = entry.getValue();
            }
        }
        return topTag.isEmpty() ? getString(R.string.profile_top_tag_empty) : topTag;
    }

    private String resolveRecordTime(int[] hourBucketCounts) {
        int bestBucket = -1;
        int bestCount = 0;
        for (int i = 0; i < hourBucketCounts.length; i++) {
            if (hourBucketCounts[i] > bestCount) {
                bestCount = hourBucketCounts[i];
                bestBucket = i;
            }
        }

        if (bestBucket < 0 || bestCount <= 0) {
            return getString(R.string.profile_record_time_empty);
        }

        int startHour = bestBucket * 2;
        int endHour = (startHour + 2) % 24;
        return String.format(Locale.getDefault(), "%02d:00 - %02d:00", startHour, endHour);
    }

    private void updateWeekBars(int[] weekdayCounts) {
        int maxCount = 0;
        for (int count : weekdayCounts) {
            maxCount = Math.max(maxCount, count);
        }

        for (int i = 0; i < weekBars.length && i < weekdayCounts.length; i++) {
            View bar = weekBars[i];
            int count = weekdayCounts[i];
            int heightDp;
            if (count <= 0 || maxCount <= 0) {
                heightDp = 18;
                bar.setBackgroundResource(R.drawable.bg_profile_week_inactive);
            } else {
                float ratio = count / (float) maxCount;
                heightDp = 20 + Math.round(ratio * 18f);
                bar.setBackgroundResource(R.drawable.bg_profile_week_active);
            }

            ViewGroup.LayoutParams params = bar.getLayoutParams();
            params.height = dpToPx(heightDp);
            bar.setLayoutParams(params);
        }
    }

    private void showEditProfileDialog() {
        View dialogView = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_edit_profile, null, false);
        TextView avatarPreviewView = dialogView.findViewById(R.id.tv_dialog_avatar_preview);
        EditText avatarInput = dialogView.findViewById(R.id.et_profile_avatar);
        EditText nameInput = dialogView.findViewById(R.id.et_profile_name);
        EditText signatureInput = dialogView.findViewById(R.id.et_profile_signature);
        TextView cancelButton = dialogView.findViewById(R.id.btn_profile_cancel);
        TextView saveButton = dialogView.findViewById(R.id.btn_profile_save);

        String currentAvatar = getStoredAvatarInitial();
        avatarPreviewView.setText(currentAvatar);
        avatarInput.setText(currentAvatar);
        nameInput.setText(getStoredProfileName());
        signatureInput.setText(getStoredProfileSignature());

        avatarInput.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void afterTextChanged(Editable editable) {
                avatarPreviewView.setText(resolveAvatarCharacter(
                        editable == null ? "" : editable.toString(),
                        safeTrim(nameInput.getText() == null ? null : nameInput.getText().toString())
                ));
            }
        });
        nameInput.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void afterTextChanged(Editable editable) {
                avatarPreviewView.setText(resolveAvatarCharacter(
                        avatarInput.getText() == null ? "" : avatarInput.getText().toString(),
                        editable == null ? "" : editable.toString()
                ));
            }
        });

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setView(dialogView)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        cancelButton.setOnClickListener(v -> dialog.dismiss());
        saveButton.setOnClickListener(v -> {
            String savedName = safeTrim(nameInput.getText() == null ? null : nameInput.getText().toString());
            String savedSignature = safeTrim(signatureInput.getText() == null ? null : signatureInput.getText().toString());
            String savedAvatar = resolveAvatarCharacter(
                    avatarInput.getText() == null ? "" : avatarInput.getText().toString(),
                    savedName
            );

            profilePrefs.edit()
                    .putString(KEY_PROFILE_NAME, savedName.isEmpty()
                            ? getString(R.string.profile_name) : savedName)
                    .putString(KEY_PROFILE_SIGNATURE, savedSignature.isEmpty()
                            ? getString(R.string.profile_signature) : savedSignature)
                    .putString(KEY_PROFILE_AVATAR, savedAvatar)
                    .apply();
            bindProfileIdentity();
            dialog.dismiss();
        });
        dialog.show();
        animateDialogSurface(dialogView);
    }

    private void showTagsDialog() {
        Map<String, Integer> tagCounts = collectTagCounts(noteDatabaseHelper.getAllNotes());
        View dialogView = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_profile_info, null, false);
        TextView titleView = dialogView.findViewById(R.id.tv_profile_info_title);
        TextView subtitleView = dialogView.findViewById(R.id.tv_profile_info_subtitle);
        LinearLayout contentLayout = dialogView.findViewById(R.id.layout_profile_info_content);
        TextView primaryButton = dialogView.findViewById(R.id.btn_profile_info_primary);

        titleView.setText(R.string.profile_tags_dialog_title);
        subtitleView.setText(R.string.profile_tags_dialog_subtitle);
        primaryButton.setText(R.string.profile_dialog_close);

        if (tagCounts.isEmpty()) {
            contentLayout.addView(createInfoTextRow(getString(R.string.profile_tags_empty)));
        } else {
            for (Map.Entry<String, Integer> entry : sortTagCounts(tagCounts).entrySet()) {
                contentLayout.addView(createTagCountRow(entry.getKey(), entry.getValue()));
            }
        }

        AlertDialog dialog = buildInfoDialog(dialogView);
        primaryButton.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
        animateDialogSurface(dialogView);
    }

    private void showLanguageDialog() {
        View dialogView = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_profile_info, null, false);
        TextView titleView = dialogView.findViewById(R.id.tv_profile_info_title);
        TextView subtitleView = dialogView.findViewById(R.id.tv_profile_info_subtitle);
        LinearLayout contentLayout = dialogView.findViewById(R.id.layout_profile_info_content);
        TextView primaryButton = dialogView.findViewById(R.id.btn_profile_info_primary);

        titleView.setText(R.string.profile_language_dialog_title);
        subtitleView.setText(R.string.profile_language_dialog_subtitle);
        primaryButton.setText(R.string.profile_dialog_close);

        AlertDialog dialog = buildInfoDialog(dialogView);
        contentLayout.addView(createLanguageOptionRow(
                getString(R.string.profile_language_english),
                !AppLocaleManager.isChineseSelected(requireContext()),
                () -> updateLanguageSelection(AppLocaleManager.LANGUAGE_ENGLISH, dialog)
        ));
        contentLayout.addView(createLanguageOptionRow(
                getString(R.string.profile_language_simplified_chinese),
                AppLocaleManager.isChineseSelected(requireContext()),
                () -> updateLanguageSelection(AppLocaleManager.LANGUAGE_SIMPLIFIED_CHINESE, dialog)
        ));

        primaryButton.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
        animateDialogSurface(dialogView);
    }

    private void showHomePreviewDialog() {
        View dialogView = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_profile_info, null, false);
        TextView titleView = dialogView.findViewById(R.id.tv_profile_info_title);
        TextView subtitleView = dialogView.findViewById(R.id.tv_profile_info_subtitle);
        LinearLayout contentLayout = dialogView.findViewById(R.id.layout_profile_info_content);
        TextView primaryButton = dialogView.findViewById(R.id.btn_profile_info_primary);
        TextView secondaryButton = dialogView.findViewById(R.id.btn_profile_info_secondary);

        boolean previewVisible = isHomePreviewVisible();
        titleView.setText(R.string.profile_home_preview_dialog_title);
        subtitleView.setText(R.string.profile_home_preview_dialog_subtitle);
        contentLayout.addView(createHomePreviewSwitchRow(previewVisible));
        primaryButton.setText(R.string.profile_dialog_close);
        secondaryButton.setVisibility(View.GONE);

        AlertDialog dialog = buildInfoDialog(dialogView);
        primaryButton.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
        animateDialogSurface(dialogView);
    }

    private void showExportDialog() {
        View dialogView = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_profile_info, null, false);
        TextView titleView = dialogView.findViewById(R.id.tv_profile_info_title);
        TextView subtitleView = dialogView.findViewById(R.id.tv_profile_info_subtitle);
        LinearLayout contentLayout = dialogView.findViewById(R.id.layout_profile_info_content);
        TextView primaryButton = dialogView.findViewById(R.id.btn_profile_info_primary);
        TextView secondaryButton = dialogView.findViewById(R.id.btn_profile_info_secondary);

        titleView.setText(R.string.profile_export_dialog_title);
        subtitleView.setText(R.string.profile_export_dialog_subtitle);
        contentLayout.addView(createInfoTextRow(getString(R.string.profile_export_dialog_subtitle)));
        primaryButton.setText(R.string.profile_export_action);
        secondaryButton.setVisibility(View.VISIBLE);
        secondaryButton.setText(R.string.profile_dialog_close);

        AlertDialog dialog = buildInfoDialog(dialogView);
        secondaryButton.setOnClickListener(v -> dialog.dismiss());
        primaryButton.setOnClickListener(v -> {
            exportNotesAsJson();
            dialog.dismiss();
        });
        dialog.show();
        animateDialogSurface(dialogView);
    }

    private void showImportDialog() {
        View dialogView = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_profile_info, null, false);
        TextView titleView = dialogView.findViewById(R.id.tv_profile_info_title);
        TextView subtitleView = dialogView.findViewById(R.id.tv_profile_info_subtitle);
        LinearLayout contentLayout = dialogView.findViewById(R.id.layout_profile_info_content);
        TextView primaryButton = dialogView.findViewById(R.id.btn_profile_info_primary);
        TextView secondaryButton = dialogView.findViewById(R.id.btn_profile_info_secondary);

        titleView.setText(R.string.profile_import_dialog_title);
        subtitleView.setText(R.string.profile_import_dialog_subtitle);
        contentLayout.addView(createInfoTextRow(getString(R.string.profile_import_dialog_subtitle)));
        primaryButton.setText(R.string.profile_import_action);
        secondaryButton.setVisibility(View.VISIBLE);
        secondaryButton.setText(R.string.profile_dialog_close);

        AlertDialog dialog = buildInfoDialog(dialogView);
        secondaryButton.setOnClickListener(v -> dialog.dismiss());
        primaryButton.setOnClickListener(v -> {
            importDocumentLauncher.launch(new String[]{"application/json", "*/*"});
            dialog.dismiss();
        });
        dialog.show();
        animateDialogSurface(dialogView);
    }

    private void showAboutDialog() {
        View dialogView = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_profile_info, null, false);
        TextView titleView = dialogView.findViewById(R.id.tv_profile_info_title);
        TextView subtitleView = dialogView.findViewById(R.id.tv_profile_info_subtitle);
        LinearLayout contentLayout = dialogView.findViewById(R.id.layout_profile_info_content);
        TextView primaryButton = dialogView.findViewById(R.id.btn_profile_info_primary);
        TextView secondaryButton = dialogView.findViewById(R.id.btn_profile_info_secondary);

        titleView.setText(R.string.profile_about_dialog_title);
        subtitleView.setText(R.string.profile_about_dialog_subtitle);
        contentLayout.addView(createInfoTextRow(getString(R.string.profile_about_summary)));
        contentLayout.addView(createKeyValueRow(
                getString(R.string.profile_about_version_label),
                resolveAppVersion()
        ));
        contentLayout.addView(createKeyValueRow(
                getString(R.string.profile_total_notes_label),
                totalNotesValueView.getText().toString()
        ));

        primaryButton.setText(R.string.profile_dialog_close);
        secondaryButton.setVisibility(View.VISIBLE);
        secondaryButton.setText(R.string.profile_about_feedback);

        AlertDialog dialog = buildInfoDialog(dialogView);
        primaryButton.setOnClickListener(v -> dialog.dismiss());
        secondaryButton.setOnClickListener(v -> openFeedbackShare());
        dialog.show();
        animateDialogSurface(dialogView);
    }

    private String getStoredProfileName() {
        return profilePrefs.getString(KEY_PROFILE_NAME, getString(R.string.profile_name));
    }

    private String getStoredProfileSignature() {
        return profilePrefs.getString(KEY_PROFILE_SIGNATURE, getString(R.string.profile_signature));
    }

    private String getStoredAvatarInitial() {
        String storedAvatar = profilePrefs.getString(KEY_PROFILE_AVATAR, "");
        return resolveAvatarCharacter(storedAvatar, getStoredProfileName());
    }

    private boolean isHomePreviewVisible() {
        return profilePrefs.getBoolean(KEY_HOME_PREVIEW_VISIBLE, true);
    }

    private String resolveAvatarCharacter(String avatarInput, String name) {
        String trimmedAvatar = safeTrim(avatarInput);
        if (!trimmedAvatar.isEmpty()) {
            return String.valueOf(Character.toUpperCase(trimmedAvatar.charAt(0)));
        }
        String trimmedName = safeTrim(name);
        if (!trimmedName.isEmpty()) {
            return String.valueOf(Character.toUpperCase(trimmedName.charAt(0)));
        }
        return getString(R.string.profile_avatar_initial);
    }

    private String formatUpdatedValue(long updatedAt) {
        LocalDateTimeParts parts = toLocalDateTimeParts(updatedAt);
        LocalDate today = LocalDate.now();
        if (parts.date.equals(today)) {
            return getString(R.string.profile_updated_stacked_today, parts.timeText);
        }
        if (parts.date.equals(today.minusDays(1))) {
            return getString(R.string.profile_updated_stacked_yesterday, parts.timeText);
        }
        return getString(R.string.profile_updated_stacked_compact, parts.dateText, parts.timeText);
    }

    private LocalDateTimeParts toLocalDateTimeParts(long timestamp) {
        Instant instant = Instant.ofEpochMilli(timestamp);
        ZoneId zoneId = ZoneId.systemDefault();
        LocalDate date = instant.atZone(zoneId).toLocalDate();
        LocalTime time = instant.atZone(zoneId).toLocalTime();
        DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern(
                isChineseLocale() ? "M月d日" : "MMM d",
                Locale.getDefault()
        );
        DateTimeFormatter timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault());
        return new LocalDateTimeParts(
                date,
                dateFormatter.format(date),
                timeFormatter.format(time)
        );
    }

    private String normalizeTag(String tag) {
        String trimmedTag = safeTrim(tag);
        if (trimmedTag.isEmpty()) {
            return "";
        }
        return trimmedTag.startsWith("#") ? trimmedTag : "#" + trimmedTag;
    }

    private Map<String, Integer> collectTagCounts(List<NoteItem> notes) {
        Map<String, Integer> tagCounts = new HashMap<>();
        for (NoteItem note : notes) {
            String tag = normalizeTag(note.getTag());
            if (tag.isEmpty()) {
                continue;
            }
            Integer existing = tagCounts.get(tag);
            tagCounts.put(tag, existing == null ? 1 : existing + 1);
        }
        return tagCounts;
    }

    private Map<String, Integer> sortTagCounts(Map<String, Integer> tagCounts) {
        List<Map.Entry<String, Integer>> entries = new java.util.ArrayList<>(tagCounts.entrySet());
        entries.sort((left, right) -> {
            int countCompare = Integer.compare(right.getValue(), left.getValue());
            if (countCompare != 0) {
                return countCompare;
            }
            return left.getKey().compareToIgnoreCase(right.getKey());
        });

        Map<String, Integer> sorted = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : entries) {
            sorted.put(entry.getKey(), entry.getValue());
        }
        return sorted;
    }

    private AlertDialog buildInfoDialog(View dialogView) {
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setView(dialogView)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        return dialog;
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

    private View createInfoTextRow(String text) {
        TextView textView = new TextView(requireContext());
        textView.setBackgroundResource(R.drawable.bg_profile_stat_card);
        int padding = dpToPx(14);
        textView.setPadding(padding, padding, padding, padding);
        textView.setText(text);
        textView.setTextColor(requireContext().getColor(R.color.screen_subtitle));
        textView.setTextSize(14f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        params.bottomMargin = dpToPx(10);
        textView.setLayoutParams(params);
        return textView;
    }

    private View createTagCountRow(String tag, int count) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_profile_stat_card);
        int padding = dpToPx(14);
        row.setPadding(padding, padding, padding, padding);

        TextView tagView = new TextView(requireContext());
        tagView.setText(tag);
        tagView.setTextColor(requireContext().getColor(R.color.note_label));
        tagView.setTextSize(14f);
        tagView.setBackgroundResource(R.drawable.bg_note_footer_chip);
        tagView.setPadding(dpToPx(10), dpToPx(6), dpToPx(10), dpToPx(6));
        row.addView(tagView);

        TextView countView = new TextView(requireContext());
        countView.setText(count == 1
                ? getString(R.string.profile_tag_count_single)
                : getString(R.string.profile_tag_count_format, count));
        countView.setTextColor(requireContext().getColor(R.color.screen_subtitle));
        countView.setTextSize(13f);
        LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        countParams.leftMargin = dpToPx(10);
        countView.setLayoutParams(countParams);
        row.addView(countView);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        params.bottomMargin = dpToPx(10);
        row.setLayoutParams(params);
        return row;
    }

    private View createKeyValueRow(String label, String value) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_profile_stat_card);
        int padding = dpToPx(14);
        row.setPadding(padding, padding, padding, padding);

        TextView labelView = new TextView(requireContext());
        labelView.setText(label);
        labelView.setTextColor(requireContext().getColor(R.color.screen_subtitle));
        labelView.setTextSize(13f);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
        );
        labelView.setLayoutParams(labelParams);
        row.addView(labelView);

        TextView valueView = new TextView(requireContext());
        valueView.setText(value);
        valueView.setTextColor(requireContext().getColor(R.color.screen_title));
        valueView.setTextSize(14f);
        valueView.setTextAlignment(View.TEXT_ALIGNMENT_TEXT_END);
        row.addView(valueView);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        params.bottomMargin = dpToPx(10);
        row.setLayoutParams(params);
        return row;
    }

    private View createLanguageOptionRow(String label, boolean selected, Runnable onClick) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_profile_stat_card);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> onClick.run());
        int padding = dpToPx(14);
        row.setPadding(padding, padding, padding, padding);

        TextView labelView = new TextView(requireContext());
        labelView.setText(label);
        labelView.setTextColor(requireContext().getColor(R.color.screen_title));
        labelView.setTextSize(14f);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
        );
        labelView.setLayoutParams(labelParams);
        row.addView(labelView);

        if (selected) {
            TextView currentView = new TextView(requireContext());
            currentView.setText(R.string.profile_language_current);
            currentView.setTextColor(requireContext().getColor(R.color.screen_subtitle));
            currentView.setTextSize(12f);
            row.addView(currentView);
        }

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        params.bottomMargin = dpToPx(10);
        row.setLayoutParams(params);
        return row;
    }

    private View createHomePreviewSwitchRow(boolean previewVisible) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_profile_stat_card);
        int horizontalPadding = dpToPx(14);
        int verticalPadding = dpToPx(14);
        row.setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding);

        LinearLayout textColumn = new LinearLayout(requireContext());
        textColumn.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
        );
        textColumn.setLayoutParams(textParams);

        TextView titleView = new TextView(requireContext());
        titleView.setText(R.string.profile_home_preview_state_label);
        titleView.setTextColor(requireContext().getColor(R.color.screen_title));
        titleView.setTextSize(14f);
        titleView.setTypeface(titleView.getTypeface(), android.graphics.Typeface.BOLD);
        textColumn.addView(titleView);

        TextView summaryView = new TextView(requireContext());
        summaryView.setText(previewVisible
                ? R.string.profile_home_preview_summary_visible
                : R.string.profile_home_preview_summary_hidden);
        summaryView.setTextColor(requireContext().getColor(R.color.screen_subtitle));
        summaryView.setTextSize(13f);
        summaryView.setLineSpacing(0f, 1.08f);
        LinearLayout.LayoutParams summaryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        summaryParams.topMargin = dpToPx(6);
        summaryView.setLayoutParams(summaryParams);
        textColumn.addView(summaryView);
        row.addView(textColumn);

        SwitchCompat previewSwitch = new SwitchCompat(requireContext());
        previewSwitch.setChecked(previewVisible);
        previewSwitch.setShowText(false);
        previewSwitch.setSplitTrack(false);
        previewSwitch.setThumbTintList(new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[0]
                },
                new int[]{
                        requireContext().getColor(R.color.stage_surface),
                        requireContext().getColor(R.color.stage_surface)
                }
        ));
        previewSwitch.setTrackTintList(new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[0]
                },
                new int[]{
                        requireContext().getColor(R.color.note_end),
                        requireContext().getColor(R.color.action_stroke)
                }
        ));
        previewSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            profilePrefs.edit()
                    .putBoolean(KEY_HOME_PREVIEW_VISIBLE, isChecked)
                    .apply();
            bindHomePreviewSetting();
            summaryView.setText(isChecked
                    ? R.string.profile_home_preview_summary_visible
                    : R.string.profile_home_preview_summary_hidden);
        });

        LinearLayout.LayoutParams switchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        switchParams.leftMargin = dpToPx(14);
        previewSwitch.setLayoutParams(switchParams);
        row.addView(previewSwitch);

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        rowParams.bottomMargin = dpToPx(10);
        row.setLayoutParams(rowParams);
        return row;
    }

    private void updateLanguageSelection(String languageTag, AlertDialog dialog) {
        String resolvedTag = AppLocaleManager.getResolvedLanguageTag(requireContext());
        if (resolvedTag.equalsIgnoreCase(languageTag)) {
            dialog.dismiss();
            return;
        }
        AppLocaleManager.setAppLanguage(requireContext(), languageTag);
        bindLanguageSetting();
        dialog.dismiss();
        if (getActivity() != null) {
            getActivity().recreate();
        }
    }

    private boolean isChineseLocale() {
        return Locale.getDefault().getLanguage().equals(Locale.SIMPLIFIED_CHINESE.getLanguage());
    }

    private void exportNotesAsJson() {
        List<NoteItem> notes = noteDatabaseHelper.getAllNotes();
        if (notes.isEmpty()) {
            Toast.makeText(requireContext(), R.string.profile_export_empty, Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            JSONArray notesArray = new JSONArray();
            for (NoteItem note : notes) {
                JSONObject object = new JSONObject();
                object.put("id", note.getId());
                object.put("title", note.getTitle());
                object.put("body", note.getBody());
                object.put("rawContent", note.getRawContent());
                object.put("tag", note.getTag());
                object.put("weatherIndex", note.getWeatherIndex());
                object.put("moodIndex", note.getMoodIndex());
                object.put("stickers", NoteStickerJsonUtils.toJsonArray(note.getStickers()));
                object.put("createdAt", note.getCreatedAt());
                object.put("updatedAt", note.getUpdatedAt());
                notesArray.put(object);
            }

            JSONObject exportObject = new JSONObject();
            exportObject.put("app", "Sticki");
            exportObject.put("exportedAt", System.currentTimeMillis());
            exportObject.put("notes", notesArray);

            File exportDir = new File(requireContext().getCacheDir(), "exports");
            if (!exportDir.exists() && !exportDir.mkdirs()) {
                throw new IOException("Failed to create export directory");
            }

            String filename = "sticki-notes-" + System.currentTimeMillis() + ".json";
            File exportFile = new File(exportDir, filename);
            OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(exportFile));
            writer.write(exportObject.toString(2));
            writer.close();

            Uri uri = FileProvider.getUriForFile(
                    requireContext(),
                    requireContext().getPackageName() + ".fileprovider",
                    exportFile
            );

            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("application/json");
            shareIntent.putExtra(Intent.EXTRA_STREAM, uri);
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.profile_export_dialog_title));
            shareIntent.putExtra(Intent.EXTRA_TEXT, getString(R.string.profile_export_ready));
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            startActivity(Intent.createChooser(shareIntent, getString(R.string.profile_manage_export)));
        } catch (IOException | JSONException exception) {
            Toast.makeText(requireContext(), R.string.profile_export_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void handleImportUri(Uri uri) {
        if (uri == null) {
            return;
        }

        try {
            requireContext().getContentResolver().takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            );
        } catch (SecurityException ignored) {
        }

        try {
            int importedCount = importNotesFromUri(uri);
            if (importedCount > 0) {
                bindProfileStats();
                Toast.makeText(
                        requireContext(),
                        getString(R.string.profile_import_success, importedCount),
                        Toast.LENGTH_SHORT
                ).show();
            } else {
                Toast.makeText(requireContext(), R.string.profile_import_nothing_new, Toast.LENGTH_SHORT).show();
            }
        } catch (JSONException exception) {
            Toast.makeText(requireContext(), R.string.profile_import_invalid, Toast.LENGTH_SHORT).show();
        } catch (IOException exception) {
            Toast.makeText(requireContext(), R.string.profile_import_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private int importNotesFromUri(Uri uri) throws IOException, JSONException {
        InputStream inputStream = requireContext().getContentResolver().openInputStream(uri);
        if (inputStream == null) {
            throw new IOException("Unable to open import stream");
        }

        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line).append('\n');
            }
        }

        JSONObject rootObject = new JSONObject(builder.toString());
        JSONArray notesArray = rootObject.optJSONArray("notes");
        if (notesArray == null) {
            throw new JSONException("Missing notes array");
        }

        int importedCount = 0;
        for (int i = 0; i < notesArray.length(); i++) {
            JSONObject noteObject = notesArray.optJSONObject(i);
            if (noteObject == null) {
                continue;
            }

            NoteItem noteItem = readImportedNote(noteObject);
            if (noteItem == null) {
                continue;
            }
            if (noteDatabaseHelper.noteExists(noteItem.getRawContent(), noteItem.getCreatedAt())) {
                continue;
            }

            noteDatabaseHelper.insertNote(noteItem);
            importedCount++;
        }
        return importedCount;
    }

    private NoteItem readImportedNote(JSONObject noteObject) {
        String rawContent = noteObject.optString("rawContent", "").trim();
        String title = noteObject.optString("title", "").trim();
        String body = noteObject.optString("body", "").trim();

        if (rawContent.isEmpty()) {
            rawContent = buildRawContent(title, body);
        }
        long createdAt = noteObject.optLong("createdAt", 0L);
        long updatedAt = noteObject.optLong("updatedAt", createdAt);
        if (rawContent.isEmpty() || createdAt <= 0L) {
            return null;
        }

        NoteItem noteItem = new NoteItem();
        noteItem.setTitle(title);
        noteItem.setBody(body);
        noteItem.setRawContent(rawContent);
        noteItem.setTag(safeTrim(noteObject.optString("tag", "")));
        noteItem.setWeatherIndex(noteObject.optInt("weatherIndex", 0));
        noteItem.setMoodIndex(noteObject.optInt("moodIndex", 0));
        noteItem.setStickers(NoteStickerJsonUtils.fromJsonArray(noteObject.optJSONArray("stickers")));
        noteItem.setCreatedAt(createdAt);
        noteItem.setUpdatedAt(updatedAt > 0L ? updatedAt : createdAt);
        return noteItem;
    }

    private String buildRawContent(String title, String body) {
        String safeTitle = safeTrim(title);
        String safeBody = safeTrim(body);
        if (safeTitle.isEmpty()) {
            return safeBody;
        }
        if (safeBody.isEmpty()) {
            return safeTitle;
        }
        return safeTitle + "\n" + safeBody;
    }

    private String resolveAppVersion() {
        try {
            return requireContext()
                    .getPackageManager()
                    .getPackageInfo(requireContext().getPackageName(), 0)
                    .versionName;
        } catch (Exception ignored) {
            return "1.0";
        }
    }

    private void openFeedbackShare() {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.profile_about_feedback_subject));
        intent.putExtra(Intent.EXTRA_TEXT, getString(R.string.profile_about_feedback_text));
        try {
            startActivity(Intent.createChooser(intent, getString(R.string.profile_about_feedback)));
        } catch (ActivityNotFoundException ignored) {
            Toast.makeText(requireContext(), R.string.profile_about_feedback, Toast.LENGTH_SHORT).show();
        }
    }

    private String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }

    private int dpToPx(int dp) {
        return Math.round(dp * requireContext().getResources().getDisplayMetrics().density);
    }

    private abstract static class SimpleTextWatcher implements TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }
    }

    private static class LocalDateTimeParts {
        final LocalDate date;
        final String dateText;
        final String timeText;

        LocalDateTimeParts(LocalDate date, String dateText, String timeText) {
            this.date = date;
            this.dateText = dateText;
            this.timeText = timeText;
        }
    }
}
