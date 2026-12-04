package com.example.fintrack.app.core.ui;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatDelegate;
import com.example.fintrack.R;

/**
 * Lưu và áp dụng chế độ giao diện (Theo hệ thống / Sáng / Tối) bằng AppCompatDelegate.
 */
public final class ThemePreference {
    private static final String PREFS_NAME = "fintrack_ui_prefs";
    private static final String KEY_THEME_MODE = "theme_mode";

    public static final String MODE_SYSTEM = "system";
    public static final String MODE_LIGHT = "light";
    public static final String MODE_DARK = "dark";

    private ThemePreference() { }

    public static String getMode(Context context) {
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String saved = prefs.getString(KEY_THEME_MODE, MODE_SYSTEM);
        if (MODE_LIGHT.equals(saved) || MODE_DARK.equals(saved)) {
            return saved;
        }
        return MODE_SYSTEM;
    }

    public static void setMode(Context context, String mode) {
        String normalized = normalize(mode);
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_THEME_MODE, normalized)
                .apply();
        applyMode(normalized);
    }

    public static void applySaved(Context context) {
        applyMode(getMode(context));
    }

    @StringRes
    public static int labelRes(String mode) {
        if (MODE_LIGHT.equals(mode)) return R.string.theme_mode_light;
        if (MODE_DARK.equals(mode)) return R.string.theme_mode_dark;
        return R.string.theme_mode_system;
    }

    private static String normalize(String mode) {
        if (MODE_LIGHT.equals(mode)) return MODE_LIGHT;
        if (MODE_DARK.equals(mode)) return MODE_DARK;
        return MODE_SYSTEM;
    }

    private static void applyMode(String mode) {
        int nightMode;
        if (MODE_LIGHT.equals(mode)) {
            nightMode = AppCompatDelegate.MODE_NIGHT_NO;
        } else if (MODE_DARK.equals(mode)) {
            nightMode = AppCompatDelegate.MODE_NIGHT_YES;
        } else {
            nightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
        AppCompatDelegate.setDefaultNightMode(nightMode);
    }
}
