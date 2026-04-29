package dev.wang.sticki.util;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import dev.wang.sticki.data.NoteStickerItem;

public final class NoteStickerJsonUtils {

    private NoteStickerJsonUtils() {
    }

    @NonNull
    public static String toJson(List<NoteStickerItem> stickers) {
        return toJsonArray(stickers).toString();
    }

    @NonNull
    public static JSONArray toJsonArray(List<NoteStickerItem> stickers) {
        JSONArray array = new JSONArray();
        if (stickers == null) {
            return array;
        }
        for (NoteStickerItem sticker : stickers) {
            if (sticker == null) {
                continue;
            }
            JSONObject object = new JSONObject();
            try {
                object.put("id", sticker.getId());
                object.put("localPath", sticker.getLocalPath());
                object.put("cutoutMode", sticker.getCutoutMode());
                object.put("x", sticker.getX());
                object.put("y", sticker.getY());
                object.put("width", sticker.getWidth());
                object.put("height", sticker.getHeight());
                object.put("rotationDegrees", sticker.getRotationDegrees());
                object.put("scale", sticker.getScale());
                object.put("zIndex", sticker.getZIndex());
                array.put(object);
            } catch (Exception ignored) {
            }
        }
        return array;
    }

    @NonNull
    public static List<NoteStickerItem> fromJson(String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return fromJsonArray(new JSONArray(rawJson));
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    @NonNull
    public static List<NoteStickerItem> fromJsonArray(JSONArray array) {
        List<NoteStickerItem> stickers = new ArrayList<>();
        if (array == null) {
            return stickers;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject object = array.optJSONObject(i);
            if (object == null) {
                continue;
            }
            NoteStickerItem item = new NoteStickerItem();
            item.setId(object.optString("id", ""));
            item.setLocalPath(object.optString("localPath", ""));
            item.setCutoutMode(object.optString(
                    "cutoutMode",
                    NoteStickerItem.CUTOUT_MODE_RECTANGULAR_FALLBACK
            ));
            item.setX((float) object.optDouble("x", 0f));
            item.setY((float) object.optDouble("y", 0f));
            item.setWidth((float) object.optDouble("width", 0f));
            item.setHeight((float) object.optDouble("height", 0f));
            item.setRotationDegrees((float) object.optDouble("rotationDegrees", 0f));
            item.setScale((float) object.optDouble("scale", 1f));
            item.setZIndex(object.optInt("zIndex", i));
            stickers.add(item);
        }
        return stickers;
    }
}
