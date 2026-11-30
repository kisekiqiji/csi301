package com.xjtlu.campusspace;

import android.app.Application;
import android.content.Context;

import com.xjtlu.campusspace.core.DemoClock;
import com.xjtlu.campusspace.i18n.AppLanguage;
import com.xjtlu.campusspace.i18n.L10n;

/** Restores the persisted demo clock before any screen or repository reads the time. */
public class CampusSpaceApp extends Application {
    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLanguage.wrap(base));
    }

    @Override public void onCreate() {
        super.onCreate();
        L10n.install(this);
        DemoClock.restore(this);
    }
}
