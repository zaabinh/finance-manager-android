package com.example.fintrack.app;

import android.app.Application;
import android.content.Context;

import androidx.annotation.VisibleForTesting;

import com.example.fintrack.app.core.di.AppContainer;
import com.example.fintrack.app.core.ui.ThemePreference;

/** Owns the single AppContainer of the process. */
public class FintrackApplication extends Application {
    private volatile AppContainer container;

    @Override
    public void onCreate() {
        super.onCreate();
        ThemePreference.applySaved(this);
        container = new AppContainer(this);
        container.pushNotifications().start();
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(android.app.Activity activity) { container.pushNotifications().refreshRegistration(); }
            @Override public void onActivityCreated(android.app.Activity activity, android.os.Bundle state) { }
            @Override public void onActivityStarted(android.app.Activity activity) { }
            @Override public void onActivityPaused(android.app.Activity activity) { }
            @Override public void onActivityStopped(android.app.Activity activity) { }
            @Override public void onActivitySaveInstanceState(android.app.Activity activity, android.os.Bundle state) { }
            @Override public void onActivityDestroyed(android.app.Activity activity) { }
        });
    }

    public AppContainer container() {
        return container;
    }

    public static AppContainer container(Context context) {
        return ((FintrackApplication) context.getApplicationContext()).container();
    }

    /** Instrumentation tests swap in a container with fake dependencies before launching a screen. */
    @VisibleForTesting
    public void replaceContainer(AppContainer container) {
        this.container = container;
    }
}
