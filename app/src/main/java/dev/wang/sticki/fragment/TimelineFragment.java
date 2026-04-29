package dev.wang.sticki.fragment;

import android.content.Intent;
import android.view.Gravity;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.constraintlayout.widget.ConstraintLayout;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import dev.wang.sticki.NoteEditorActivity;
import dev.wang.sticki.R;
import dev.wang.sticki.data.NoteDatabaseHelper;
import dev.wang.sticki.data.NoteItem;

public class TimelineFragment extends Fragment {

    private final Set<LocalDate> noteDates = new HashSet<>();

    private YearMonth currentMonth;
    private TextView monthTitleView;
    private GridLayout calendarGrid;
    private NoteDatabaseHelper noteDatabaseHelper;
    private ConstraintLayout dayNotesPanel;
    private LinearLayout dayNotesList;
    private TextView dayNotesTitleView;
    private TextView dayNotesSubtitleView;
    private View dayNotesDismissOverlay;
    private LocalDate selectedDate;

    public TimelineFragment() {
    }

    public static TimelineFragment newInstance(String param1, String param2) {
        return new TimelineFragment();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        currentMonth = YearMonth.now();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_timeline, container, false);
        noteDatabaseHelper = new NoteDatabaseHelper(requireContext());
        monthTitleView = view.findViewById(R.id.tv_month_title);
        calendarGrid = view.findViewById(R.id.calendar_grid);
        dayNotesDismissOverlay = view.findViewById(R.id.day_notes_dismiss_overlay);
        dayNotesPanel = view.findViewById(R.id.day_notes_panel);
        dayNotesList = view.findViewById(R.id.day_notes_list);
        dayNotesTitleView = view.findViewById(R.id.tv_day_notes_title);
        dayNotesSubtitleView = view.findViewById(R.id.tv_day_notes_subtitle);
        ImageButton previousButton = view.findViewById(R.id.btn_prev_month);
        ImageButton nextButton = view.findViewById(R.id.btn_next_month);
        TextView closeDayNotesButton = view.findViewById(R.id.btn_close_day_notes);

        bindTapMotion(previousButton);
        bindTapMotion(nextButton);
        bindTapMotion(closeDayNotesButton);

        previousButton.setOnClickListener(v -> {
            currentMonth = currentMonth.minusMonths(1);
            hideDayNotesPanel();
            renderCalendar();
        });

        nextButton.setOnClickListener(v -> {
            currentMonth = currentMonth.plusMonths(1);
            hideDayNotesPanel();
            renderCalendar();
        });
        closeDayNotesButton.setOnClickListener(v -> hideDayNotesPanel());
        dayNotesDismissOverlay.setOnClickListener(v -> hideDayNotesPanel());

        refreshNoteDates();
        renderCalendar();
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshNoteDates();
        renderCalendar();
        if (selectedDate != null
                && dayNotesPanel != null
                && YearMonth.from(selectedDate).equals(currentMonth)) {
            showDayNotes(selectedDate);
        }
    }

    private void refreshNoteDates() {
        noteDates.clear();
        if (noteDatabaseHelper != null) {
            noteDates.addAll(noteDatabaseHelper.getNoteDates());
        }
    }

    private void renderCalendar() {
        if (monthTitleView == null || calendarGrid == null) {
            return;
        }

        monthTitleView.setText(formatMonthTitle(currentMonth));
        calendarGrid.removeAllViews();

        LocalDate firstDayOfMonth = currentMonth.atDay(1);
        int firstDayColumn = getColumnIndex(firstDayOfMonth.getDayOfWeek());
        int daysInMonth = currentMonth.lengthOfMonth();
        LocalDate today = LocalDate.now();
        YearMonth previousMonth = currentMonth.minusMonths(1);
        YearMonth nextMonth = currentMonth.plusMonths(1);

        for (int i = 0; i < firstDayColumn; i++) {
            int day = previousMonth.lengthOfMonth() - firstDayColumn + i + 1;
            calendarGrid.addView(createDayCell(previousMonth.atDay(day), today, false));
        }

        for (int day = 1; day <= daysInMonth; day++) {
            LocalDate date = currentMonth.atDay(day);
            calendarGrid.addView(createDayCell(date, today, true));
        }

        int totalCells = firstDayColumn + daysInMonth;
        int remainder = totalCells % 7;
        if (remainder != 0) {
            int trailing = 7 - remainder;
            for (int i = 0; i < trailing; i++) {
                calendarGrid.addView(createDayCell(nextMonth.atDay(i + 1), today, false));
            }
        }
    }

    private View createDayCell(LocalDate date, LocalDate today, boolean isCurrentMonth) {
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        View cell = inflater.inflate(R.layout.item_calendar_day, calendarGrid, false);
        TextView dayNumberView = cell.findViewById(R.id.tv_day_number);
        View noteMarker = cell.findViewById(R.id.view_note_marker);

        dayNumberView.setText(String.valueOf(date.getDayOfMonth()));
        if (isCurrentMonth && noteDates.contains(date)) {
            noteMarker.setVisibility(View.VISIBLE);
            applyMarkerStyle(noteMarker, date);
        } else {
            noteMarker.setVisibility(View.GONE);
        }

        if (isCurrentMonth) {
            cell.setClickable(true);
            cell.setFocusable(true);
            cell.setOnClickListener(v -> showDayNotes(date));
        } else {
            cell.setClickable(false);
            cell.setFocusable(false);
            cell.setOnClickListener(null);
        }

        if (isCurrentMonth && date.equals(today)) {
            cell.setBackgroundResource(R.drawable.bg_calendar_day_today);
            dayNumberView.setTextColor(ContextCompat.getColor(requireContext(), R.color.screen_title));
        } else if (isCurrentMonth) {
            cell.setBackgroundResource(R.drawable.bg_calendar_day);
            dayNumberView.setTextColor(ContextCompat.getColor(requireContext(), R.color.screen_subtitle));
        } else {
            cell.setBackgroundResource(R.drawable.bg_calendar_day);
            dayNumberView.setTextColor(ContextCompat.getColor(requireContext(), R.color.calendar_adjacent_day));
            dayNumberView.setAlpha(0.72f);
        }

        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
        params.width = 0;
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        params.setMargins(dpToPx(2), dpToPx(3), dpToPx(2), dpToPx(3));
        cell.setLayoutParams(params);
        return cell;
    }

    private void showDayNotes(LocalDate date) {
        if (dayNotesPanel == null || dayNotesList == null || noteDatabaseHelper == null) {
            return;
        }

        selectedDate = date;
        boolean wasHidden = dayNotesPanel.getVisibility() != View.VISIBLE;
        List<NoteItem> notes = noteDatabaseHelper.getNotesForDate(date);
        dayNotesDismissOverlay.setVisibility(View.VISIBLE);
        dayNotesPanel.setVisibility(View.VISIBLE);
        dayNotesTitleView.setText(formatDayPanelTitle(date));
        if (notes.isEmpty()) {
            dayNotesSubtitleView.setVisibility(View.GONE);
        } else if (notes.size() == 1) {
            dayNotesSubtitleView.setVisibility(View.VISIBLE);
            dayNotesSubtitleView.setText(getString(R.string.timeline_day_notes_count_single));
        } else {
            dayNotesSubtitleView.setVisibility(View.VISIBLE);
            dayNotesSubtitleView.setText(getString(R.string.timeline_day_notes_count, notes.size()));
        }

        dayNotesList.removeAllViews();
        if (notes.isEmpty()) {
            TextView emptyView = new TextView(requireContext());
            emptyView.setText(R.string.timeline_day_notes_empty_brief);
            emptyView.setTextColor(ContextCompat.getColor(requireContext(), R.color.screen_subtitle));
            emptyView.setTextSize(14f);
            emptyView.setGravity(Gravity.CENTER_HORIZONTAL);
            emptyView.setPadding(0, dpToPx(18), 0, dpToPx(18));
            dayNotesList.addView(emptyView);
            animateDayNotesPanel(wasHidden);
            animateListContent(emptyView, 0);
            return;
        }

        LayoutInflater inflater = LayoutInflater.from(requireContext());
        animateDayNotesPanel(wasHidden);
        for (NoteItem note : notes) {
            View itemView = inflater.inflate(R.layout.item_timeline_note_entry, dayNotesList, false);
            bindDayNoteItem(itemView, note);
            itemView.setOnClickListener(v -> openNoteEditor(note.getId()));
            bindSwipeDelete(itemView, note);
            dayNotesList.addView(itemView);
            animateListContent(itemView, dayNotesList.getChildCount() - 1);
        }
    }

    private void bindDayNoteItem(View itemView, NoteItem noteItem) {
        TextView timeView = itemView.findViewById(R.id.tv_note_entry_time);
        TextView titleView = itemView.findViewById(R.id.tv_note_entry_title);
        TextView bodyView = itemView.findViewById(R.id.tv_note_entry_body);
        TextView tagView = itemView.findViewById(R.id.tv_note_entry_tag);
        TextView stickerChipView = itemView.findViewById(R.id.tv_note_entry_sticker_chip);

        String title = safeTrim(noteItem.getTitle());
        String body = safeTrim(noteItem.getBody());
        String rawContent = safeTrim(noteItem.getRawContent());
        String tag = safeTrim(noteItem.getTag());

        timeView.setText(Instant.ofEpochMilli(noteItem.getCreatedAt())
                .atZone(ZoneId.systemDefault())
                .toLocalTime()
                .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault())));

        if (title.isEmpty()) {
            title = rawContent;
        }
        titleView.setText(title.isEmpty() ? getString(R.string.sticky_placeholder_text) : title);

        if (body.isEmpty()) {
            bodyView.setVisibility(View.GONE);
        } else {
            bodyView.setVisibility(View.VISIBLE);
            bodyView.setText(body);
        }

        if (tag.isEmpty()) {
            tagView.setVisibility(View.GONE);
        } else {
            tagView.setVisibility(View.VISIBLE);
            tagView.setText(formatTag(tag));
        }

        if (noteItem.getStickers().isEmpty()) {
            stickerChipView.setVisibility(View.GONE);
        } else {
            stickerChipView.setVisibility(View.VISIBLE);
        }
    }

    private void bindSwipeDelete(View itemView, NoteItem noteItem) {
        int touchSlop = ViewConfiguration.get(requireContext()).getScaledTouchSlop();
        itemView.setOnTouchListener(new View.OnTouchListener() {
            float downX;
            float downY;
            boolean swiping;
            long downTime;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getRawX();
                        downY = event.getRawY();
                        swiping = false;
                        downTime = event.getEventTime();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - downX;
                        float dy = event.getRawY() - downY;
                        if (!swiping && dx < -touchSlop && Math.abs(dx) > Math.abs(dy)) {
                            swiping = true;
                        }
                        if (swiping) {
                            float clampedDx = Math.max(dx, -v.getWidth() * 0.45f);
                            v.setTranslationX(Math.min(0f, clampedDx));
                            float progress = Math.min(1f, Math.abs(clampedDx) / Math.max(1f, v.getWidth() * 0.4f));
                            v.setAlpha(1f - progress * 0.22f);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (swiping) {
                            if (Math.abs(v.getTranslationX()) >= v.getWidth() * 0.28f) {
                                showTimelineDeleteDialog(noteItem, v);
                            } else {
                                resetSwipedItem(v);
                            }
                            return true;
                        }
                        if (!noteItem.getStickers().isEmpty()
                                && event.getEventTime() - downTime >= ViewConfiguration.getLongPressTimeout()) {
                            openNoteEditor(noteItem.getId());
                            return true;
                        }
                        v.performClick();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        resetSwipedItem(v);
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void resetSwipedItem(View view) {
        view.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(160L)
                .start();
    }

    private void showTimelineDeleteDialog(NoteItem noteItem, View swipedItemView) {
        View dialogView = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_profile_info, null, false);
        TextView titleView = dialogView.findViewById(R.id.tv_profile_info_title);
        TextView subtitleView = dialogView.findViewById(R.id.tv_profile_info_subtitle);
        LinearLayout contentLayout = dialogView.findViewById(R.id.layout_profile_info_content);
        TextView primaryButton = dialogView.findViewById(R.id.btn_profile_info_primary);
        TextView secondaryButton = dialogView.findViewById(R.id.btn_profile_info_secondary);

        titleView.setText(R.string.editor_delete_dialog_title);
        subtitleView.setText(R.string.editor_delete_dialog_subtitle);
        contentLayout.addView(createDeleteSummaryRow());
        primaryButton.setText(R.string.editor_delete_action);
        secondaryButton.setVisibility(View.VISIBLE);
        secondaryButton.setText(R.string.profile_dialog_close);

        AlertDialog dialog = buildInfoDialog(dialogView);
        secondaryButton.setOnClickListener(v -> {
            resetSwipedItem(swipedItemView);
            dialog.dismiss();
        });
        primaryButton.setOnClickListener(v -> {
            deleteNoteFromTimeline(noteItem);
            dialog.dismiss();
        });
        dialog.setOnCancelListener(dialogInterface -> resetSwipedItem(swipedItemView));
        dialog.show();
        animateDialogSurface(dialogView);
    }

    private void deleteNoteFromTimeline(NoteItem noteItem) {
        if (noteDatabaseHelper == null || noteItem == null) {
            return;
        }
        noteDatabaseHelper.deleteNote(noteItem.getId());
        refreshNoteDates();
        renderCalendar();
        if (selectedDate != null && YearMonth.from(selectedDate).equals(currentMonth)) {
            showDayNotes(selectedDate);
        } else {
            hideDayNotesPanel();
        }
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

    private View createDeleteSummaryRow() {
        TextView textView = new TextView(requireContext());
        textView.setBackgroundResource(R.drawable.bg_profile_stat_card);
        int padding = dpToPx(14);
        textView.setPadding(padding, padding, padding, padding);
        textView.setText(R.string.editor_delete_dialog_body);
        textView.setTextColor(ContextCompat.getColor(requireContext(), R.color.screen_subtitle));
        textView.setTextSize(14f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        params.bottomMargin = dpToPx(10);
        textView.setLayoutParams(params);
        return textView;
    }

    private void hideDayNotesPanel() {
        if (dayNotesPanel != null) {
            selectedDate = null;
            if (dayNotesDismissOverlay != null) {
                dayNotesDismissOverlay.setVisibility(View.GONE);
            }
            dayNotesPanel.animate().cancel();
            dayNotesPanel.animate()
                    .alpha(0f)
                    .translationY(dpToPx(10))
                    .setDuration(170L)
                    .withEndAction(() -> {
                        dayNotesPanel.setVisibility(View.GONE);
                        dayNotesPanel.setAlpha(1f);
                        dayNotesPanel.setTranslationY(0f);
                    })
                    .start();
        }
    }

    private void animateDayNotesPanel(boolean wasHidden) {
        dayNotesPanel.animate().cancel();
        if (wasHidden) {
            dayNotesPanel.setAlpha(0f);
            dayNotesPanel.setTranslationY(dpToPx(18));
        } else {
            dayNotesPanel.setAlpha(1f);
            dayNotesPanel.setTranslationY(0f);
        }
        dayNotesPanel.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(wasHidden ? 220L : 160L)
                .start();
    }

    private void animateListContent(View view, int index) {
        view.setAlpha(0f);
        view.setTranslationY(dpToPx(12));
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(Math.min(index, 4) * 24L)
                .setDuration(180L)
                .start();
    }

    private void bindTapMotion(View view) {
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90L).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140L).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    private void openNoteEditor(long noteId) {
        if (noteId < 0L) {
            return;
        }
        Intent intent = new Intent(requireContext(), NoteEditorActivity.class);
        intent.putExtra(NoteEditorActivity.EXTRA_NOTE_ID, noteId);
        startActivity(intent);
    }

    private String safeTrim(String text) {
        return text == null ? "" : text.trim();
    }

    private String formatTag(String tag) {
        String trimmedTag = safeTrim(tag);
        if (trimmedTag.isEmpty()) {
            return "";
        }
        return trimmedTag.startsWith("#") ? trimmedTag : "#" + trimmedTag;
    }

    private void applyMarkerStyle(View noteMarker, LocalDate date) {
        int baseHash = Math.abs((int) (date.toEpochDay() * 31L));
        int[] markerBackgrounds = new int[]{
                R.drawable.bg_calendar_note_marker,
                R.drawable.bg_calendar_note_marker_soft,
                R.drawable.bg_calendar_note_marker_warm
        };

        int size = dpToPx(12 + (baseHash % 3));
        int marginEnd = dpToPx(0);
        int marginTop = dpToPx(0);

        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) noteMarker.getLayoutParams();
        params.width = size;
        params.height = size;
        params.gravity = android.view.Gravity.END | android.view.Gravity.TOP;
        params.setMargins(0, marginTop, marginEnd, 0);
        noteMarker.setLayoutParams(params);

        float rotation = -10f + (baseHash % 21);
        float translationX = dpToPx(6f) + ((baseHash / 5) % 2);
        float translationY = -dpToPx(8f) + ((baseHash / 11) % 2);
        float scale = 0.96f + ((baseHash % 4) * 0.02f);

        noteMarker.setBackgroundResource(markerBackgrounds[baseHash % markerBackgrounds.length]);
        noteMarker.setPivotX(size * 0.5f);
        noteMarker.setPivotY(size * 0.5f);
        noteMarker.setRotation(rotation);
        noteMarker.setTranslationX(translationX);
        noteMarker.setTranslationY(translationY);
        noteMarker.setScaleX(scale);
        noteMarker.setScaleY(scale);
        noteMarker.setAlpha(0.96f);
    }

    private int getColumnIndex(DayOfWeek dayOfWeek) {
        return dayOfWeek.getValue() % 7;
    }

    private String formatMonthTitle(YearMonth month) {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern(
                isChineseLocale() ? "yyyy年M月" : "MMMM yyyy",
                Locale.getDefault()
        );
        return formatter.format(month);
    }

    private String formatDayPanelTitle(LocalDate date) {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern(
                isChineseLocale() ? "M月d日" : "MMMM d",
                Locale.getDefault()
        );
        return formatter.format(date);
    }

    private boolean isChineseLocale() {
        return Locale.getDefault().getLanguage().equals(Locale.SIMPLIFIED_CHINESE.getLanguage());
    }

    private int dpToPx(int dp) {
        return Math.round(dp * requireContext().getResources().getDisplayMetrics().density);
    }

    private float dpToPx(float dp) {
        return dp * requireContext().getResources().getDisplayMetrics().density;
    }
}
