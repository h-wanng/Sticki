package dev.wang.sticki.data;

import java.util.ArrayList;
import java.util.List;

public class NoteItem {

    private long id;
    private String title;
    private String body;
    private String rawContent;
    private String tag;
    private int weatherIndex;
    private int moodIndex;
    private long createdAt;
    private long updatedAt;
    private List<NoteStickerItem> stickers = new ArrayList<>();

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public String getRawContent() {
        return rawContent;
    }

    public void setRawContent(String rawContent) {
        this.rawContent = rawContent;
    }

    public String getTag() {
        return tag;
    }

    public void setTag(String tag) {
        this.tag = tag;
    }

    public int getWeatherIndex() {
        return weatherIndex;
    }

    public void setWeatherIndex(int weatherIndex) {
        this.weatherIndex = weatherIndex;
    }

    public int getMoodIndex() {
        return moodIndex;
    }

    public void setMoodIndex(int moodIndex) {
        this.moodIndex = moodIndex;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }

    public List<NoteStickerItem> getStickers() {
        return stickers;
    }

    public void setStickers(List<NoteStickerItem> stickers) {
        this.stickers = stickers == null ? new ArrayList<>() : new ArrayList<>(stickers);
    }
}
