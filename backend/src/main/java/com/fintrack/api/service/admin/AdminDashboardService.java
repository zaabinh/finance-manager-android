
package com.fintrack.api.service.admin;

import com.fintrack.api.dto.response.admin.AdminDashboardResponse;
import com.fintrack.api.dto.response.admin.AdminDashboardResponse.Statistics;
import com.fintrack.api.dto.response.admin.AdminDashboardResponse.TransactionChartData;
import com.fintrack.api.dto.response.admin.AdminDashboardResponse.OcrStatistics;
import com.fintrack.api.dto.response.admin.AdminDashboardResponse.RecentUser;
import com.fintrack.api.dto.response.admin.AdminDashboardResponse.GrowthMetric;
import com.fintrack.api.dto.response.admin.AdminDashboardResponse.MonthlyGrowth;
import com.fintrack.api.repository.admin.AdminDashboardRepository;
import com.fintrack.api.dto.response.admin.AdminDashboardResponse.AiUsageStatistics;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!test")
public class AdminDashboardService {

    private static final ZoneId DASHBOARD_ZONE =
            ZoneId.of("Asia/Ho_Chi_Minh");

    private final AdminDashboardRepository repository;
    private final Clock clock;

    public AdminDashboardService(
            AdminDashboardRepository repository,
            Clock clock
    ) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(
            readOnly = true,
            isolation = Isolation.REPEATABLE_READ
    )
    public AdminDashboardResponse getDashboard(String period) {

        Instant now = clock.instant();

        LocalDate today = now
                .atZone(DASHBOARD_ZONE)
                .toLocalDate();

        LocalDate startDate =
                resolveStartDate(today, period);

        Instant start = startDate
                .atStartOfDay(DASHBOARD_ZONE)
                .toInstant();

        Instant end = today.plusDays(1)
                .atStartOfDay(DASHBOARD_ZONE)
                .toInstant();

        Statistics statistics =
                repository.getStatistics();

        MonthlyGrowth monthlyGrowth =
                getMonthlyGrowth(now);

        List<TransactionChartData> rawTransactions =
                repository.getTransactionChart(start, end);

        List<TransactionChartData> transactions =
                aggregateTransactions(
                        rawTransactions,
                        startDate,
                        today,
                        period
                );

        List<AiUsageStatistics> aiUsage =
        repository.getAiUsageStatistics(start, end);
        OcrStatistics ocr = aiUsage.stream()
        .filter(item -> "OCR".equals(item.feature()))
        .findFirst()
        .map(item -> new OcrStatistics(
                true,
                item.total(),
                item.successful(),
                item.noResult() + item.failed()
        ))
        .orElse(new OcrStatistics(
                false, null, null, null
        ));

        List<RecentUser> recentUsers =
                repository.getRecentUsers();

        return new AdminDashboardResponse(
                statistics,
                monthlyGrowth,
                transactions,
                ocr,
                aiUsage,
                recentUsers,
                now
        );
    }

    private LocalDate resolveStartDate(
            LocalDate today,
            String period
    ) {
        return switch (period) {
            case "7d" -> today.minusDays(6);

            case "30d" -> today.minusDays(29);

            case "3m" -> today.minusMonths(3).plusDays(1);

            case "1y" -> today.withDayOfMonth(1)
                    .minusMonths(11);

            default -> throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    ErrorCode.BAD_REQUEST,
                    "Invalid dashboard period"
            );
        };
    }

    private LocalDate resolveBucketDate(
            LocalDate date,
            LocalDate startDate,
            String period
    ) {
        return switch (period) {
            case "3m" -> {
                long days = ChronoUnit.DAYS.between(
                        startDate,
                        date
                );

                yield startDate.plusWeeks(days / 7);
            }

            case "1y" -> date.withDayOfMonth(1);

            default -> date;
        };
    }

    private LocalDate nextBucketDate(
            LocalDate date,
            String period
    ) {
        return switch (period) {
            case "3m" -> date.plusWeeks(1);
            case "1y" -> date.plusMonths(1);
            default -> date.plusDays(1);
        };
    }

    private List<TransactionChartData> aggregateTransactions(
            List<TransactionChartData> rawTransactions,
            LocalDate startDate,
            LocalDate today,
            String period
    ) {
        Map<LocalDate, Long> counts = new HashMap<>();

        for (TransactionChartData item : rawTransactions) {

            LocalDate bucketDate = resolveBucketDate(
                    item.date(),
                    startDate,
                    period
            );

            counts.merge(
                    bucketDate,
                    item.count(),
                    Long::sum
            );
        }

        List<TransactionChartData> result =
                new ArrayList<>();

        LocalDate date = startDate;

        while (!date.isAfter(today)) {

            result.add(new TransactionChartData(
                    date,
                    counts.getOrDefault(date, 0L)
            ));

            date = nextBucketDate(date, period);
        }

        return result;
    }

    private GrowthMetric calculateGrowth(
            long current,
            long previous
    ) {
        Double percentage = previous == 0
                ? null
                : ((current - (double) previous)
                    / previous) * 100.0;

        return new GrowthMetric(
                current,
                previous,
                percentage
        );
    }

    private MonthlyGrowth getMonthlyGrowth(Instant now) {

        LocalDate today = now
                .atZone(DASHBOARD_ZONE)
                .toLocalDate();

        LocalDate currentMonth =
                today.withDayOfMonth(1);

        LocalDate previousMonth =
                currentMonth.minusMonths(1);

        Instant currentStart = currentMonth
                .atStartOfDay(DASHBOARD_ZONE)
                .toInstant();

        Instant previousStart = previousMonth
                .atStartOfDay(DASHBOARD_ZONE)
                .toInstant();

        Instant previousEnd =
                today.getDayOfMonth() >
                        previousMonth.lengthOfMonth()
                ? currentStart
                : now.atZone(DASHBOARD_ZONE)
                        .minusMonths(1)
                        .toInstant();

        Statistics current =
                repository.getMonthlyActivity(
                        currentStart,
                        now
                );

        Statistics previous =
                repository.getMonthlyActivity(
                        previousStart,
                        previousEnd
                );

        return new MonthlyGrowth(
                calculateGrowth(
                        current.totalUsers(),
                        previous.totalUsers()
                ),
                calculateGrowth(
                        current.totalTransactions(),
                        previous.totalTransactions()
                ),
                calculateGrowth(
                        current.totalWallets(),
                        previous.totalWallets()
                ),
                calculateGrowth(
                        current.totalCategories(),
                        previous.totalCategories()
                )
        );
    }
}
