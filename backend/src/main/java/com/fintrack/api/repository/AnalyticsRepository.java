package com.fintrack.api.repository;

import com.fintrack.api.service.finance.FinanceSupport;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@Profile("!test")
public class AnalyticsRepository {
    private final JdbcTemplate jdbc;
    public AnalyticsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record CategoryTotal(UUID categoryId, long amountMinor) {}
    public record WeekTotal(int weekNumber, long amountMinor) {}

    public List<CategoryTotal> expenseByCategory(UUID userId, Instant start, Instant end) {
        return jdbc.query("""
                SELECT category_id, SUM(amount_minor) AS total
                FROM fintrack.transactions
                WHERE user_id = ? AND status = 'POSTED' AND transaction_type = 'EXPENSE'
                  AND occurred_at >= ? AND occurred_at < ?
                GROUP BY category_id
                ORDER BY total DESC, category_id
                """, (rs, row) -> new CategoryTotal(rs.getObject("category_id", UUID.class),
                        FinanceSupport.exact(rs.getBigDecimal("total"))),
                userId, Timestamp.from(start), Timestamp.from(end));
    }

    public List<WeekTotal> expenseByWeek(UUID userId, Instant start, Instant end, ZoneId zone) {
        return jdbc.query("""
                SELECT ((EXTRACT(DAY FROM (occurred_at AT TIME ZONE CAST(? AS text)))::int - 1) / 7 + 1) AS week_number,
                       SUM(amount_minor) AS total
                FROM fintrack.transactions
                WHERE user_id = ? AND status = 'POSTED' AND transaction_type = 'EXPENSE'
                  AND occurred_at >= ? AND occurred_at < ?
                GROUP BY 1
                ORDER BY week_number
                """, (rs, row) -> new WeekTotal(rs.getInt("week_number"),
                        FinanceSupport.exact(rs.getBigDecimal("total"))),
                zone.getId(), userId, Timestamp.from(start), Timestamp.from(end));
    }
}