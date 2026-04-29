package dev.wang.sticki.fragment;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;

import androidx.fragment.app.Fragment;

import dev.wang.sticki.NoteEditorActivity;
import dev.wang.sticki.R;
import dev.wang.sticki.data.NoteDatabaseHelper;
import dev.wang.sticki.data.NoteItem;
import dev.wang.sticki.view.StickyNoteStackView;

public class NotesFragment extends Fragment {

    private static final String PROFILE_PREFS = "profile_prefs";
    private static final String KEY_HOME_PREVIEW_VISIBLE = "home_note_preview_visible";

    private StickyNoteStackView stickyNoteStackView;
    private NoteDatabaseHelper noteDatabaseHelper;

    public NotesFragment() {
    }

    public static NotesFragment newInstance(String param1, String param2) {
        return new NotesFragment();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_notes, container, false);
        noteDatabaseHelper = new NoteDatabaseHelper(requireContext());
        stickyNoteStackView = view.findViewById(R.id.sticky_note_hero);

        ImageButton addButton = view.findViewById(R.id.btn_add_note);
        addButton.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), NoteEditorActivity.class)));

        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        bindLatestNotePreview();
    }

    private void bindLatestNotePreview() {
        if (stickyNoteStackView == null || noteDatabaseHelper == null) {
            return;
        }

        NoteItem latestNote = noteDatabaseHelper.getLatestNote();
        if (latestNote == null) {
            stickyNoteStackView.setTopNoteText(getString(R.string.sticky_placeholder_text));
            stickyNoteStackView.setContentBlurred(!isHomePreviewVisible());
            return;
        }

        String preview = buildPreviewText(latestNote);
        stickyNoteStackView.setTopNoteText(preview);
        stickyNoteStackView.setContentBlurred(!isHomePreviewVisible());
    }

    private String buildPreviewText(NoteItem noteItem) {
        String title = safeTrim(noteItem.getTitle());
        String body = safeTrim(noteItem.getBody());

        if (!title.isEmpty() && !body.isEmpty()) {
            return title + "\n" + body;
        }
        if (!title.isEmpty()) {
            return title;
        }
        if (!body.isEmpty()) {
            return body;
        }
        return getString(R.string.sticky_placeholder_text);
    }

    private String safeTrim(String text) {
        return text == null ? "" : text.trim();
    }

    private boolean isHomePreviewVisible() {
        SharedPreferences preferences = requireContext().getSharedPreferences(PROFILE_PREFS, 0);
        return preferences.getBoolean(KEY_HOME_PREVIEW_VISIBLE, true);
    }
}
