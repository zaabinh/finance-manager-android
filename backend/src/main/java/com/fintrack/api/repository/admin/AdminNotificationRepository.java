
package com.fintrack.api.repository.admin;

import com.fintrack.api.dto.response.admin.AdminNotificationResponse;
import com.fintrack.api.repository.NotificationRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@Profile("!test")
public class AdminNotificationRepository {
    private final NamedParameterJdbcTemplate jdbc;
    private final NotificationRepository notifications;
    public record IdempotentNotification(
        String requestHash,
        AdminNotificationResponse response
) {}

    public AdminNotificationRepository(NamedParameterJdbcTemplate jdbc, NotificationRepository notifications) {
        this.jdbc = jdbc;
        this.notifications = notifications;
    }

    private static final String COLUMNS = """
        id, sender_id, title, body, target_type, recipient_count, sent_at
        """;

    private static final String FILTER = """
        FROM fintrack.admin_notifications
        WHERE deleted_at IS NULL
          AND (:keyword = '' OR STRPOS(LOWER(title), LOWER(:keyword)) > 0
                            OR STRPOS(LOWER(body), LOWER(:keyword)) > 0)
          AND (:targetType = 'ANY' OR target_type = :targetType)
          AND (CAST(:fromDate AS timestamptz) IS NULL OR sent_at >= CAST(:fromDate AS timestamptz))
          AND (CAST(:toDate AS timestamptz) IS NULL OR sent_at < CAST(:toDate AS timestamptz))
        """;

    private static final RowMapper<AdminNotificationResponse> MAPPER = (rs, rowNum) ->
        new AdminNotificationResponse(
            rs.getObject("id", UUID.class),
            rs.getObject("sender_id", UUID.class),
            rs.getString("title"),
            rs.getString("body"),
            rs.getString("target_type"),
            rs.getInt("recipient_count"),
            rs.getTimestamp("sent_at").toInstant(),
            "SENT"
        );

    private MapSqlParameterSource historyParams(String keyword, String targetType, Instant fromDate, Instant toDate) {
        return new MapSqlParameterSource()
            .addValue("keyword", keyword)
            .addValue("targetType", targetType)
            .addValue("fromDate", fromDate == null ? null : Timestamp.from(fromDate))
            .addValue("toDate", toDate == null ? null : Timestamp.from(toDate));
    }

    public List<AdminNotificationResponse> getNotifications(String keyword, String targetType,
            Instant fromDate, Instant toDate, int size, long offset) {
        var params = historyParams(keyword, targetType, fromDate, toDate)
            .addValue("size", size).addValue("offset", offset);
        return jdbc.query("SELECT " + COLUMNS + FILTER
            + " ORDER BY sent_at DESC, id DESC LIMIT :size OFFSET :offset", params, MAPPER);
    }

    public long countNotifications(String keyword, String targetType, Instant fromDate, Instant toDate) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) " + FILTER,
            historyParams(keyword, targetType, fromDate, toDate), Long.class);
        return count == null ? 0 : count;
    }

    public Optional<AdminNotificationResponse> findById(UUID id) {
        return jdbc.query("SELECT " + COLUMNS
            + " FROM fintrack.admin_notifications WHERE id = :id AND deleted_at IS NULL",
            Map.of("id", id), MAPPER).stream().findFirst();
    }

    public List<UUID> findRecipientIds(String targetType, List<UUID> recipientIds) {
        String sql = """
            SELECT id FROM fintrack.users
            WHERE role = 'USER' AND status = 'ACTIVE'
            """;

        if ("ALL".equals(targetType)) {
            return jdbc.queryForList(sql + " ORDER BY id", Map.of(), UUID.class);
        }

        if (recipientIds == null || recipientIds.isEmpty()) return List.of();

        return jdbc.queryForList(sql + " AND id IN (:ids) ORDER BY id",
            Map.of("ids", recipientIds), UUID.class);
    }

    public void lockRecipients(List<UUID> recipientIds) {
        recipientIds.forEach(notifications::lockInbox);
    }

    public void lockIdempotencyKey(UUID senderId, UUID idempotencyKey) {
    jdbc.queryForObject("""
        SELECT pg_advisory_xact_lock(
            hashtextextended(:lockKey, 115)
        )
        """,
        Map.of("lockKey", senderId + ":" + idempotencyKey),
        Object.class);
}

public Optional<IdempotentNotification> findByIdempotencyKey(
        UUID senderId, UUID idempotencyKey) {

    String sql = "SELECT " + COLUMNS + """
        , request_hash
        FROM fintrack.admin_notifications
        WHERE sender_id = :senderId
          AND idempotency_key = :idempotencyKey
        """;

    return jdbc.query(sql, Map.of(
            "senderId", senderId,
            "idempotencyKey", idempotencyKey
        ), (rs, rowNum) -> new IdempotentNotification(
            rs.getString("request_hash"),
            MAPPER.mapRow(rs, rowNum)
        )).stream().findFirst();
}

    public AdminNotificationResponse createNotification(UUID senderId, String title,
        String body, String targetType, int recipientCount,
        UUID idempotencyKey, String requestHash) {
        String sql = """
            INSERT INTO fintrack.admin_notifications
            (sender_id, title, body, target_type, recipient_count, idempotency_key, request_hash)
            VALUES (:senderId, :title, :body, :targetType, :recipientCount, :idempotencyKey, :requestHash)
            RETURNING
            """ + COLUMNS;

        return jdbc.queryForObject(sql, Map.of(
            "senderId", senderId, "title", title, "body", body,
            "targetType", targetType, "recipientCount", recipientCount, "idempotencyKey", idempotencyKey, "requestHash", requestHash),
            MAPPER);
    }

    public int insertRecipients(AdminNotificationResponse notification, List<UUID> recipientIds) {
        String sql = """
            INSERT INTO fintrack.notifications
                (user_id, type, event_key, title, body, payload, admin_notification_id)
            SELECT id, 'SYSTEM', :eventKey, :title, :body, CAST('{}' AS jsonb), :notificationId
            FROM fintrack.users
            WHERE id IN (:recipientIds) AND role = 'USER' AND status = 'ACTIVE'
            """;

        return jdbc.update(sql, Map.of(
            "eventKey", "admin:" + notification.id(),
            "title", notification.title(),
            "body", notification.body(),
            "notificationId", notification.id(),
            "recipientIds", recipientIds
        ));
    }

    public boolean deleteNotification(UUID id) {
        return jdbc.update("""
            UPDATE fintrack.admin_notifications
            SET deleted_at = statement_timestamp()
            WHERE id = :id AND deleted_at IS NULL
            """, Map.of("id", id)) > 0;
    }
}
