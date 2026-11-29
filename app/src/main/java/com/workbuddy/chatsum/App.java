package com.workbuddy.chatsum;

import android.app.Application;

/** 进程启动时先装载语言词典，后续所有界面直接查表。 */
public class App extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            L.apply(this, L.resolve(Prefs.load(this).lang));
        } catch (Exception ignored) {
        }
    }
}
