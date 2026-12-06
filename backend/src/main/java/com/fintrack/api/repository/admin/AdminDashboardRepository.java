
package com.fintrack.api.repository.admin;

import com.fintrack.api.dto.response.admin.AdminDashboardResponse.Statistics;
import com.fintrack.api.dto.response.admin.AdminDashboardResponse.TransactionChartData;
import com.fintrack.api.dto.response.admin.AdminDashboardResponse.RecentUser;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@Profile("!test")
public class AdminDashboardRepository {

    private final JdbcTemplate jdbc;

    public AdminDashboardRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Statistics getStatistics() {
        return jdbc.queryForObject("""
                SELECT
                    (
                        SELECT COUNT(*)
                        FROM fintrack.users
                        WHERE role = 'USER'
                    ) AS total_users,

                    (
                        SELECT COUNT(*)
                        FROM fintrack.transactions t
                        JOIN fintrack.users u
                            ON u.id = t.user_id
                        WHERE t.status = 'POSTED'
                          AND u.role = 'USER'
                    ) AS total_transactions,

                    (
                        SELECT COUNT(*)
                        FROM fintrack.wallets w
                        JOIN fintrack.users u
                            ON u.id = w.user_id
                        WHERE w.archived_at IS NULL
                          AND u.role = 'USER'
                    ) AS total_wallets,

                    (
                        SELECT COUNT(*)
                        FROM fintrack.categories c
                        JOIN fintrack.users u
                            ON u.id = c.user_id
                        WHERE c.archived_at IS NULL
                          AND u.role = 'USER'
                    ) AS total_categories
                """,
                (rs, rowNum) -> new Statistics(
                        rs.getLong("total_users"),
                        rs.getLong("total_transactions"),
                        rs.getLong("total_wallets"),
                        rs.getLong("total_categories")
                )
        );
    }

    public List<TransactionChartData> getTransactionChart(
            Instant start,
            Instant end
    ) {
        return jdbc.query("""
                SELECT
                    CAST(
                        t.occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh'
                        AS DATE
                    ) AS transaction_date,
                    COUNT(*) AS transaction_count
                FROM fintrack.transactions t
                JOIN fintrack.users u
                    ON u.id = t.user_id
                WHERE t.status = 'POSTED'
                  AND u.role = 'USER'
                  AND t.occurred_at >= ?
                  AND t.occurred_at < ?
                GROUP BY transaction_date
                ORDER BY transaction_date
                """,
                (rs, rowNum) -> new TransactionChartData(
                        rs.getObject(
                                "transaction_date",
                                LocalDate.class
                        ),
                        rs.getLong("transaction_count")
                ),
                Timestamp.from(start),
                Timestamp.from(end)
        );
    }

    public List<RecentUser> getRecentUsers() {
        return jdbc.query("""
                SELECT
                    u.id,
                    u.username,
                    p.display_name,
                    u.email,
                    u.status,
                    u.created_at
                FROM fintrack.users u
                LEFT JOIN fintrack.user_preferences p
                    ON p.user_id = u.id
                WHERE u.role = 'USER'
                ORDER BY u.created_at DESC, u.id DESC
                LIMIT 5
                """,
                (rs, rowNum) -> new RecentUser(
                        rs.getObject("id", UUID.class),
                        rs.getString("username"),
                        rs.getString("display_name"),
                        rs.getString("email"),
                        rs.getString("status"),
                        rs.getTimestamp("created_at").toInstant()
                )
        );
    }


    public Statistics getMonthlyActivity(
            Instant start,
            Instant end
    ) {
        return jdbc.queryForObject("""
                WITH period_bounds AS (
                    SELECT
                        CAST(? AS TIMESTAMPTZ) AS start_at,
                        CAST(? AS TIMESTAMPTZ) AS end_at
                )
                SELECT
                    (
                        SELECT COUNT(*)
                        FROM fintrack.users u
                        CROSS JOIN period_bounds p
                        WHERE u.role = 'USER'
                          AND u.created_at >= p.start_at
                          AND u.created_at < p.end_at
                    ) AS total_users,

                    (
                        SELECT COUNT(*)
                        FROM fintrack.transactions t
                        JOIN fintrack.users u
                            ON u.id = t.user_id
                        CROSS JOIN period_bounds p
                        WHERE t.status = 'POSTED'
                          AND u.role = 'USER'
                          AND t.occurred_at >= p.start_at
                          AND t.occurred_at < p.end_at
                    ) AS total_transactions,

                    (
                        SELECT COUNT(*)
                        FROM fintrack.wallets w
                        JOIN fintrack.users u
                            ON u.id = w.user_id
                        CROSS JOIN period_bounds p
                        WHERE w.archived_at IS NULL
                          AND u.role = 'USER'
                          AND w.created_at >= p.start_at
                          AND w.created_at < p.end_at
                    ) AS total_wallets,

                    (
                        SELECT COUNT(*)
                        FROM fintrack.categories c
                        JOIN fintrack.users u
                            ON u.id = c.user_id
                        CROSS JOIN period_bounds p
                        WHERE c.archived_at IS NULL
                          AND u.role = 'USER'
                          AND c.created_at >= p.start_at
                          AND c.created_at < p.end_at
                    ) AS total_categories
                """,
                (rs, rowNum) -> new Statistics(
                        rs.getLong("total_users"),
                        rs.getLong("total_transactions"),
                        rs.getLong("total_wallets"),
                        rs.getLong("total_categories")
                ),
                Timestamp.from(start),
                Timestamp.from(end)
        );
    }

}
