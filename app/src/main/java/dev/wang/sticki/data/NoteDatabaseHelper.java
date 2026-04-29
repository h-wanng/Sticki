package dev.wang.sticki.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import androidx.annotation.Nullable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import dev.wang.sticki.util.NoteStickerJsonUtils;

public class NoteDatabaseHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "sticki_notes.db";
    private static final int DATABASE_VERSION = 2;

    private static final String TABLE_NOTES = "notes";

    private static final String COLUMN_ID = "_id";
    private static final String COLUMN_TITLE = "title";
    private static final String COLUMN_BODY = "body";
    private static final String COLUMN_RAW_CONTENT = "raw_content";
    private static final String COLUMN_TAG = "tag_value";
    private static final String COLUMN_WEATHER = "weather_index";
    private static final String COLUMN_MOOD = "mood_index";
    private static final String COLUMN_CREATED_AT = "created_at";
    private static final String COLUMN_UPDATED_AT = "updated_at";
    private static final String COLUMN_STICKERS_JSON = "stickers_json";

    public NoteDatabaseHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE_NOTES + " ("
                + COLUMN_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + COLUMN_TITLE + " TEXT, "
                + COLUMN_BODY + " TEXT, "
                + COLUMN_RAW_CONTENT + " TEXT NOT NULL, "
                + COLUMN_TAG + " TEXT, "
                + COLUMN_WEATHER + " INTEGER NOT NULL DEFAULT 0, "
                + COLUMN_MOOD + " INTEGER NOT NULL DEFAULT 0, "
                + COLUMN_STICKERS_JSON + " TEXT NOT NULL DEFAULT '[]', "
                + COLUMN_CREATED_AT + " INTEGER NOT NULL, "
                + COLUMN_UPDATED_AT + " INTEGER NOT NULL"
                + ")");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE " + TABLE_NOTES
                    + " ADD COLUMN " + COLUMN_STICKERS_JSON
                    + " TEXT NOT NULL DEFAULT '[]'");
        }
    }

    public long insertNote(NoteItem noteItem) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COLUMN_TITLE, noteItem.getTitle());
        values.put(COLUMN_BODY, noteItem.getBody());
        values.put(COLUMN_RAW_CONTENT, noteItem.getRawContent());
        values.put(COLUMN_TAG, noteItem.getTag());
        values.put(COLUMN_WEATHER, noteItem.getWeatherIndex());
        values.put(COLUMN_MOOD, noteItem.getMoodIndex());
        values.put(COLUMN_STICKERS_JSON, NoteStickerJsonUtils.toJson(noteItem.getStickers()));
        values.put(COLUMN_CREATED_AT, noteItem.getCreatedAt());
        values.put(COLUMN_UPDATED_AT, noteItem.getUpdatedAt());
        return db.insert(TABLE_NOTES, null, values);
    }

    public int updateNote(NoteItem noteItem) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COLUMN_TITLE, noteItem.getTitle());
        values.put(COLUMN_BODY, noteItem.getBody());
        values.put(COLUMN_RAW_CONTENT, noteItem.getRawContent());
        values.put(COLUMN_TAG, noteItem.getTag());
        values.put(COLUMN_WEATHER, noteItem.getWeatherIndex());
        values.put(COLUMN_MOOD, noteItem.getMoodIndex());
        values.put(COLUMN_STICKERS_JSON, NoteStickerJsonUtils.toJson(noteItem.getStickers()));
        values.put(COLUMN_CREATED_AT, noteItem.getCreatedAt());
        values.put(COLUMN_UPDATED_AT, noteItem.getUpdatedAt());
        return db.update(
                TABLE_NOTES,
                values,
                COLUMN_ID + " = ?",
                new String[]{String.valueOf(noteItem.getId())}
        );
    }

    public int deleteNote(long noteId) {
        SQLiteDatabase db = getWritableDatabase();
        return db.delete(
                TABLE_NOTES,
                COLUMN_ID + " = ?",
                new String[]{String.valueOf(noteId)}
        );
    }

    @Nullable
    public NoteItem getLatestNote() {
        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.query(
                TABLE_NOTES,
                null,
                null,
                null,
                null,
                null,
                COLUMN_UPDATED_AT + " DESC",
                "1"
        );

        try {
            if (cursor.moveToFirst()) {
                return readNote(cursor);
            }
            return null;
        } finally {
            cursor.close();
        }
    }

    @Nullable
    public NoteItem getNoteById(long noteId) {
        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.query(
                TABLE_NOTES,
                null,
                COLUMN_ID + " = ?",
                new String[]{String.valueOf(noteId)},
                null,
                null,
                null,
                "1"
        );

        try {
            if (cursor.moveToFirst()) {
                return readNote(cursor);
            }
            return null;
        } finally {
            cursor.close();
        }
    }

    public Set<LocalDate> getNoteDates() {
        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.query(
                TABLE_NOTES,
                new String[]{COLUMN_CREATED_AT},
                null,
                null,
                null,
                null,
                null
        );

        Set<LocalDate> dates = new HashSet<>();
        try {
            int createdIndex = cursor.getColumnIndexOrThrow(COLUMN_CREATED_AT);
            while (cursor.moveToNext()) {
                long createdAt = cursor.getLong(createdIndex);
                LocalDate localDate = Instant.ofEpochMilli(createdAt)
                        .atZone(ZoneId.systemDefault())
                        .toLocalDate();
                dates.add(localDate);
            }
        } finally {
            cursor.close();
        }
        return dates;
    }

    public List<NoteItem> getNotesForDate(LocalDate date) {
        SQLiteDatabase db = getReadableDatabase();
        ZoneId zoneId = ZoneId.systemDefault();
        long startOfDay = date.atStartOfDay(zoneId).toInstant().toEpochMilli();
        long endOfDay = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli();

        Cursor cursor = db.query(
                TABLE_NOTES,
                null,
                COLUMN_CREATED_AT + " >= ? AND " + COLUMN_CREATED_AT + " < ?",
                new String[]{String.valueOf(startOfDay), String.valueOf(endOfDay)},
                null,
                null,
                COLUMN_UPDATED_AT + " DESC"
        );

        List<NoteItem> notes = new ArrayList<>();
        try {
            while (cursor.moveToNext()) {
                notes.add(readNote(cursor));
            }
        } finally {
            cursor.close();
        }
        return notes;
    }

    public List<NoteItem> getAllNotes() {
        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.query(
                TABLE_NOTES,
                null,
                null,
                null,
                null,
                null,
                COLUMN_UPDATED_AT + " DESC"
        );

        List<NoteItem> notes = new ArrayList<>();
        try {
            while (cursor.moveToNext()) {
                notes.add(readNote(cursor));
            }
        } finally {
            cursor.close();
        }
        return notes;
    }

    public boolean noteExists(String rawContent, long createdAt) {
        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.query(
                TABLE_NOTES,
                new String[]{COLUMN_ID},
                COLUMN_RAW_CONTENT + " = ? AND " + COLUMN_CREATED_AT + " = ?",
                new String[]{rawContent == null ? "" : rawContent, String.valueOf(createdAt)},
                null,
                null,
                null,
                "1"
        );

        try {
            return cursor.moveToFirst();
        } finally {
            cursor.close();
        }
    }

    private NoteItem readNote(Cursor cursor) {
        NoteItem noteItem = new NoteItem();
        noteItem.setId(cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_ID)));
        noteItem.setTitle(cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_TITLE)));
        noteItem.setBody(cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_BODY)));
        noteItem.setRawContent(cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_RAW_CONTENT)));
        noteItem.setTag(cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_TAG)));
        noteItem.setWeatherIndex(cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_WEATHER)));
        noteItem.setMoodIndex(cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_MOOD)));
        noteItem.setStickers(NoteStickerJsonUtils.fromJson(
                cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_STICKERS_JSON))
        ));
        noteItem.setCreatedAt(cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_CREATED_AT)));
        noteItem.setUpdatedAt(cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_UPDATED_AT)));
        return noteItem;
    }
}
