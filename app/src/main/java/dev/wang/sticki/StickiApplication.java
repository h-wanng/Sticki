package dev.wang.sticki;

import android.app.Application;

import dev.wang.sticki.util.AppLocaleManager;

public class StickiApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        AppLocaleManager.applyStoredLocale(this);
    }
}
