package com.example.fintrack.app.budget.ui;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import com.example.fintrack.app.finance.ui.FinanceUi;

/** Standalone wrapper for BudgetListFragment. */
public final class BudgetListActivity extends AppCompatActivity {
    public static final String EXTRA_MONTH = "month";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FinanceUi.insets(findViewById(android.R.id.content));
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(android.R.id.content, new BudgetListFragment())
                    .commit();
        }
    }
}
