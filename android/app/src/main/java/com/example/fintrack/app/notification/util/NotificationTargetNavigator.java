package com.example.fintrack.app.notification.util;

import android.content.Context;
import android.content.Intent;

import com.example.fintrack.app.budget.ui.BudgetDetailActivity;
import com.example.fintrack.app.budget.ui.BudgetListActivity;
import com.example.fintrack.app.transaction.ui.TransactionFormActivity;

import java.util.Map;

/**
 * Resolves authenticated typed notification targets ({@code TRANSACTION_CREATE}, {@code BUDGET_DETAIL})
 * into an Android {@link Intent}.
 */
public final class NotificationTargetNavigator {
    private NotificationTargetNavigator() { }

    public static Intent intentFor(Context context, Map<String, Object> target) {
        if (context == null || target == null) return null;
        String screen = stringValue(target.get("screen"));
        if ("TRANSACTION_CREATE".equals(screen)) {
            Intent intent = new Intent(context, TransactionFormActivity.class);
            String localDate = stringValue(target.get("localDate"));
            if (localDate != null) intent.putExtra(TransactionFormActivity.EXTRA_PREFILL_LOCAL_DATE, localDate);
            return intent;
        }
        if ("BUDGET_DETAIL".equals(screen)) {
            String month = stringValue(target.get("month"));
            if (month != null) {
                return new Intent(context, BudgetDetailActivity.class)
                        .putExtra(BudgetDetailActivity.EXTRA_TARGET_MONTH, month);
            }
            return new Intent(context, BudgetListActivity.class);
        }
        return null;
    }

    private static String stringValue(Object raw) {
        if (raw == null) return null;
        String s = String.valueOf(raw).trim();
        return s.isEmpty() ? null : s;
    }
}
