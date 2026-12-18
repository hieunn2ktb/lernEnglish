package com.hieunn.learnenglish;

import android.app.Application;

public class LearnEnglishApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        ThemeManager.applySavedTheme(this);
    }
}
