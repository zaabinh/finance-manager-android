package com.example.fintrack.app.home.remote;

import java.util.List;

/** Backend DashboardResponse contract (GET /api/v1/dashboard); integer VND minor units. */
public class DashboardResponse {
    public String month;
    public String timeZone;
    public Assets assets;
    public MonthlyFlow monthlyFlow;
    public Budget budget;
    public List<RecentTransaction> recentTransactions;

    public static class Assets {
        public long totalMinor, availableMinor, savingsMinor, walletCount;
    }

    public static class MonthlyFlow {
        public long incomeMinor, expenseMinor, netSavingsMinor;
    }

    /** Aggregate of the month's category budgets; worstStatus is SAFE | WARNING | EXCEEDED | NONE. */
    public static class Budget {
        public int count, progressPercent, warningCount, exceededCount;
        public long limitMinor, spentMinor, remainingMinor;
        public String worstStatus;
    }

    public static class RecentTransaction {
        public String transactionId;
        public String transactionType;
        public long amountMinor;
        public String occurredAt;
        public WalletRef wallet;
        public CategoryRef category;
    }

    public static class WalletRef {
        public String walletId;
        public String name;
        public boolean archived;
    }

    public static class CategoryRef {
        public String categoryId;
        public String name;
        public String iconKey;
        public String colorHex;
        public boolean archived;
    }
}
