package dev.wang.sticki.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import java.util.Locale;

public final class AppLocaleManager {

    private static final String SETTINGS_PREFS = "app_settings";
    private static final String KEY_APP_LANGUAGE = "app_language";

    public static final String LANGUAGE_ENGLISH = "en";
    public static final String LANGUAGE_SIMPLIFIED_CHINESE = "zh-CN";

    private AppLocaleManager() {
    }

    public static void applyStoredLocale(Context context) {
        String languageTag = getStoredLanguageTag(context);
        LocaleListCompat locales = languageTag.isEmpty()
                ? LocaleListCompat.getEmptyLocaleList()
                : LocaleListCompat.forLanguageTags(languageTag);
        if (!locales.toLanguageTags().equals(AppCompatDelegate.getApplicationLocales().toLanguageTags())) {
            AppCompatDelegate.setApplicationLocales(locales);
        }
    }

    public static void setAppLanguage(Context context, String languageTag) {
        getPreferences(context).edit()
                .putString(KEY_APP_LANGUAGE, languageTag == null ? "" : languageTag)
                .apply();
        applyStoredLocale(context);
    }

    public static String getStoredLanguageTag(Context context) {
        return getPreferences(context).getString(KEY_APP_LANGUAGE, "");
    }

    public static String getResolvedLanguageTag(Context context) {
        String storedTag = getStoredLanguageTag(context);
        if (!storedTag.isEmpty()) {
            return storedTag;
        }
        Locale currentLocale = Locale.getDefault();
        return currentLocale == null ? LANGUAGE_ENGLISH : currentLocale.toLanguageTag();
    }

    public static boolean isChineseSelected(Context context) {
        return getResolvedLanguageTag(context).startsWith("zh");
    }

    private static SharedPreferences getPreferences(Context context) {
        return context.getApplicationContext().getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE);
    }
}
