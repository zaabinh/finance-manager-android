package com.example.fintrack.app.analytics.util;

import com.example.fintrack.app.finance.ui.FinanceUi;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class AnalyticsFormat {
    private AnalyticsFormat() { }

    public static String money(long amount) {
        return FinanceUi.money(amount);
    }

    public static String signedMoney(long amount) {
        return (amount > 0 ? "+" : "") + money(amount);
    }

    public static String percent(BigDecimal value) {
        if (value == null) return "—";

        return value.setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString()
                .replace('.', ',') + "%";
    }

    public static String signedPercent(BigDecimal value) {
        if (value == null) return "—";
        return (value.signum() > 0 ? "+" : "") + percent(value);
    }

    public static int progress(BigDecimal value) {
        if (value == null || value.signum() < 0) return 0;
        return value.min(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.HALF_UP)
                .intValue();
    }
}