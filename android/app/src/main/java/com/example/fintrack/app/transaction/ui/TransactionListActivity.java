package com.example.fintrack.app.transaction.ui;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import com.example.fintrack.app.finance.ui.FinanceUi;

/** Standalone wrapper for TransactionListFragment (preserves deep-link extras and tests). */
public final class TransactionListActivity extends AppCompatActivity {
    public static final String EXTRA_MONTH = "month";
    public static final String EXTRA_CATEGORY_ID = "category_id";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FinanceUi.insets(findViewById(android.R.id.content));
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(android.R.id.content, new TransactionListFragment())
                    .commit();
        }
    }
}
