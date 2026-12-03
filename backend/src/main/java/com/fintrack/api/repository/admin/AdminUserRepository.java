
package com.fintrack.api.repository.admin;

import com.fintrack.api.dto.response.admin.AdminUserActivityResponse;
import com.fintrack.api.dto.response.admin.AdminUserDetailResponse;
import java.util.Optional;

import com.fintrack.api.dto.response.admin.AdminUserResponse;

import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@Profile("!test")
public class AdminUserRepository {

    private final JdbcTemplate jdbc;

    private static final String FILTER_SQL = """
            FROM fintrack.users u

            LEFT JOIN fintrack.user_preferences p
                ON p.user_id = u.id

            WHERE u.role = 'USER'

              AND (
                  ? = ''
                  OR STRPOS(
                      LOWER(u.username::text),
                      LOWER(?)
                  ) > 0
                  OR STRPOS(
                      LOWER(u.email::text),
                      LOWER(?)
                  ) > 0
                  OR STRPOS(
                      LOWER(p.display_name),
                      LOWER(?)
                  ) > 0
              )

              AND (
                  ? = 'ALL'
                  OR u.status = ?
              )
            """;

    public AdminUserRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<AdminUserResponse> getUsers(
            String keyword,
            String status,
            int size,
            long offset
    ) {
        String sql = """
                SELECT
                    u.id,
                    u.username,
                    p.display_name,
                    u.email,
                    u.created_at,
                    u.status,

                    (
                        SELECT COUNT(*)
                        FROM fintrack.transactions t
                        WHERE t.user_id = u.id
                          AND t.status = 'POSTED'
                    ) AS total_transactions,

                    (
                        SELECT COUNT(*)
                        FROM fintrack.wallets w
                        WHERE w.user_id = u.id
                          AND w.archived_at IS NULL
                    ) AS total_wallets

                """ + FILTER_SQL + """

                ORDER BY u.created_at DESC, u.id DESC

                LIMIT ? OFFSET ?
                """;

        return jdbc.query(
                sql,
                (rs, rowNum) -> new AdminUserResponse(
                        rs.getObject("id", UUID.class),
                        rs.getString("username"),
                        rs.getString("display_name"),
                        rs.getString("email"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getString("status"),
                        rs.getLong("total_transactions"),
                        rs.getLong("total_wallets")
                ),
                keyword,
                keyword,
                keyword,
                keyword,
                status,
                status,
                size,
                offset
        );
    }

    public long countUsers(
            String keyword,
            String status
    ) {
        String sql = """
                SELECT COUNT(*)
                """ + FILTER_SQL;

        Long total = jdbc.queryForObject(
                sql,
                Long.class,
                keyword,
                keyword,
                keyword,
                keyword,
                status,
                status
        );

        return total == null ? 0L : total;
    }

    public Optional<AdminUserDetailResponse> findUserById(
            UUID userId
    ) {
        String sql = """
                SELECT
                    u.id,
                    u.username,
                    p.display_name,
                    u.email,
                    u.status,
                    u.email_verified,
                    u.onboarding_completed,
                    u.created_at,
                    u.updated_at,

                    (
                        SELECT COUNT(*)
                        FROM fintrack.transactions t
                        WHERE t.user_id = u.id
                          AND t.status = 'POSTED'
                    ) AS total_transactions,

                    (
                        SELECT COUNT(*)
                        FROM fintrack.wallets w
                        WHERE w.user_id = u.id
                          AND w.archived_at IS NULL
                    ) AS total_wallets,

                    (
                        SELECT COUNT(*)
                        FROM fintrack.categories c
                        WHERE c.user_id = u.id
                          AND c.archived_at IS NULL
                    ) AS total_categories

                FROM fintrack.users u

                LEFT JOIN fintrack.user_preferences p
                    ON p.user_id = u.id

                WHERE u.id = ?
                  AND u.role = 'USER'
                """;

        return jdbc.query(
                sql,
                (rs, rowNum) -> new AdminUserDetailResponse(
                        rs.getObject("id", UUID.class),
                        rs.getString("username"),
                        rs.getString("display_name"),
                        rs.getString("email"),
                        rs.getString("status"),
                        rs.getBoolean("email_verified"),
                        rs.getBoolean("onboarding_completed"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("updated_at").toInstant(),
                        rs.getLong("total_transactions"),
                        rs.getLong("total_wallets"),
                        rs.getLong("total_categories")
                ),
                userId
        ).stream().findFirst();
    }


    public boolean existsUserById(UUID userId) {
        String sql = """
                SELECT EXISTS (
                    SELECT 1
                    FROM fintrack.users
                    WHERE id = ?
                      AND role = 'USER'
                )
                """;

        Boolean exists = jdbc.queryForObject(
                sql,
                Boolean.class,
                userId
        );

        return Boolean.TRUE.equals(exists);
    }


    public List<AdminUserActivityResponse> getRecentActivities(
            UUID userId
    ) {
        String sql = """
                WITH target_user AS (
                    SELECT id
                    FROM fintrack.users
                    WHERE id = ?
                      AND role = 'USER'
                ),
                activities AS (
                    SELECT
                        'TRANSACTION_CREATED' AS activity_type,
                        t.created_at AS activity_at
                    FROM fintrack.transactions t
                    JOIN target_user u
                        ON u.id = t.user_id

                    UNION ALL

                    SELECT
                        'WALLET_CREATED',
                        w.created_at
                    FROM fintrack.wallets w
                    JOIN target_user u
                        ON u.id = w.user_id

                    UNION ALL

                    SELECT
                        'CATEGORY_CREATED',
                        c.created_at
                    FROM fintrack.categories c
                    JOIN target_user u
                        ON u.id = c.user_id

                    UNION ALL

                    SELECT
                        'LOGIN_SESSION',
                        MIN(s.issued_at)
                    FROM fintrack.refresh_sessions s
                    JOIN target_user u
                        ON u.id = s.user_id
                    GROUP BY s.family_id
                )
                SELECT
                    activity_type,
                    activity_at
                FROM activities
                ORDER BY
                    activity_at DESC,
                    activity_type
                LIMIT 10
                """;

        return jdbc.query(
                sql,
                (rs, rowNum) ->
                        new AdminUserActivityResponse(
                                rs.getString("activity_type"),
                                rs.getTimestamp("activity_at")
                                        .toInstant()
                        ),
                userId
        );
    }


}
