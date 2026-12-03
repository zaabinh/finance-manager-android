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
            String budgetId = firstNonNull(
                    stringValue(target.get("budgetId")),
                    stringValue(target.get("monthlyBudgetId")));
            String month = stringValue(target.get("month"));
            if (budgetId != null || month != null) {
                Intent intent = new Intent(context, BudgetDetailActivity.class);
                if (budgetId != null) intent.putExtra(BudgetDetailActivity.EXTRA_MONTHLY_ID, budgetId);
                if (month != null) intent.putExtra(BudgetDetailActivity.EXTRA_TARGET_MONTH, month);
                return intent;
            }
            return new Intent(context, BudgetListActivity.class);
        }
        return null;
    }

    private static String firstNonNull(String first, String second) {
        return first != null ? first : second;
    }

    private static String stringValue(Object raw) {
        if (raw == null) return null;
        String s = String.valueOf(raw).trim();
        return s.isEmpty() ? null : s;
    }
}
