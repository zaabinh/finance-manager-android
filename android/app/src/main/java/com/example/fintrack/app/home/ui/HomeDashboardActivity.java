package com.example.fintrack.app.home.ui;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import com.example.fintrack.app.finance.ui.FinanceUi;

/** Standalone wrapper for HomeDashboardFragment (used by direct intent callers and instrumentation tests). */
public class HomeDashboardActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FinanceUi.insets(findViewById(android.R.id.content));
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(android.R.id.content, new HomeDashboardFragment())
                    .commit();
        }
    }
}
