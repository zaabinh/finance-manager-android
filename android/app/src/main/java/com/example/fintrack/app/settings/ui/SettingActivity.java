package com.example.fintrack.app.settings.ui;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import com.example.fintrack.app.finance.ui.FinanceUi;

/** Standalone wrapper for SettingFragment. */
public class SettingActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FinanceUi.insets(findViewById(android.R.id.content));
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(android.R.id.content, new SettingFragment())
                    .commit();
        }
    }
}
