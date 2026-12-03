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

    public static final class BudgetRoute {
        public final String monthlyBudgetId;
        public final String budgetId;
        public final String month;

        BudgetRoute(String monthlyBudgetId, String budgetId, String month) {
            this.monthlyBudgetId = monthlyBudgetId;
            this.budgetId = budgetId;
            this.month = month;
        }
    }

    public static BudgetRoute resolveBudgetRoute(Map<String, Object> target) {
        if (target == null) return null;
        String screen = stringValue(target.get("screen"));
        if (!"BUDGET_DETAIL".equals(screen)) return null;
        return new BudgetRoute(
                stringValue(target.get("monthlyBudgetId")),
                stringValue(target.get("budgetId")),
                stringValue(target.get("month")));
    }

    public static Intent intentFor(Context context, Map<String, Object> target) {
        if (context == null || target == null) return null;
        String screen = stringValue(target.get("screen"));
        if ("TRANSACTION_CREATE".equals(screen)) {
            Intent intent = new Intent(context, TransactionFormActivity.class);
            String localDate = stringValue(target.get("localDate"));
            if (localDate != null) intent.putExtra(TransactionFormActivity.EXTRA_PREFILL_LOCAL_DATE, localDate);
            return intent;
        }
        BudgetRoute route = resolveBudgetRoute(target);
        if (route != null) {
            if (route.monthlyBudgetId != null || route.budgetId != null || route.month != null) {
                Intent intent = new Intent(context, BudgetDetailActivity.class);
                if (route.monthlyBudgetId != null) intent.putExtra(BudgetDetailActivity.EXTRA_MONTHLY_ID, route.monthlyBudgetId);
                if (route.budgetId != null) intent.putExtra(BudgetDetailActivity.EXTRA_BUDGET_ID, route.budgetId);
                if (route.month != null) intent.putExtra(BudgetDetailActivity.EXTRA_TARGET_MONTH, route.month);
                return intent;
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
