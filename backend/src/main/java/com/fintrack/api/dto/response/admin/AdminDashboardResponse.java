
package com.fintrack.api.dto.response.admin;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record AdminDashboardResponse(
        Statistics statistics,
        MonthlyGrowth monthlyGrowth,
        List<TransactionChartData> transactions,
        OcrStatistics ocr,
        List<AiUsageStatistics> aiUsage,
        List<RecentUser> recentUsers,
        Instant updatedAt
) {

    public record Statistics(
            long totalUsers,
            long totalTransactions,
            long totalWallets,
            long totalCategories
    ) {}

    public record GrowthMetric(
            long current,
            long previous,
            Double percentage
    ) {}

    public record MonthlyGrowth(
            GrowthMetric users,
            GrowthMetric transactions,
            GrowthMetric wallets,
            GrowthMetric categories
    ) {}

    public record TransactionChartData(
            LocalDate date,
            long count
    ) {}

    public record OcrStatistics(
            boolean available,
            Long total,
            Long successful,
            Long failed
    ) {}

    public record AiUsageStatistics(
        String feature,
        long total,
        long successful,
        long noResult,
        long failed
) {}

    public record RecentUser(
            UUID id,
            String username,
            String displayName,
            String email,
            String status,
            Instant createdAt
    ) {}
}
