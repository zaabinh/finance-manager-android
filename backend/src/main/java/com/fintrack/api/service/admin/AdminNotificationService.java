
package com.fintrack.api.service.admin;

import com.fintrack.api.dto.request.admin.AdminNotificationRequest;
import com.fintrack.api.dto.response.admin.AdminNotificationResponse;
import com.fintrack.api.dto.response.admin.AdminNotificationListResponse;
import com.fintrack.api.repository.admin.AdminNotificationRepository;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!test")
public class AdminNotificationService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int BATCH_SIZE = 1000;
    private final AdminNotificationRepository repository;

    public AdminNotificationService(AdminNotificationRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdminNotificationListResponse getNotifications(int page, int size,
            String keyword, String targetType, String period) {
        if (page < 0 || size < 1 || size > 100)
            throw badRequest("Invalid pagination");

        keyword = keyword == null ? "" : keyword.strip();
        if (keyword.length() > 200)
            throw badRequest("Search keyword is too long");

        targetType = normalize(targetType, "ANY");
        if (!Set.of("ANY", "ALL", "SPECIFIC").contains(targetType))
            throw badRequest("Invalid target type");

        period = normalize(period, "ALL");
        LocalDate today = LocalDate.now(ZONE);
        LocalDate from = switch (period) {
            case "ALL" -> null;
            case "TODAY" -> today;
            case "7D" -> today.minusDays(6);
            case "30D" -> today.minusDays(29);
            case "3M" -> today.minusMonths(3).plusDays(1);
            default -> throw badRequest("Invalid time period");
        };

        Instant fromDate = from == null ? null : from.atStartOfDay(ZONE).toInstant();
        Instant toDate = from == null ? null : today.plusDays(1).atStartOfDay(ZONE).toInstant();

        long total = repository.countNotifications(keyword, targetType, fromDate, toDate);
        var items = repository.getNotifications(keyword, targetType, fromDate, toDate,
            size, (long) page * size);

        return new AdminNotificationListResponse(
            items, page, size, total, (int) Math.ceil((double) total / size));
    }

    @Transactional(readOnly = true)
    public AdminNotificationResponse getNotification(UUID id) {
        return repository.findById(id).orElseThrow(this::notFound);
    }

   @Transactional(isolation = Isolation.READ_COMMITTED)
   public AdminNotificationResponse sendNotification(
        UUID senderId, UUID idempotencyKey,
        AdminNotificationRequest request) {
            if (idempotencyKey == null)
            throw badRequest("Idempotency-Key is required");
        if (request == null)
            throw badRequest("Notification request is required");

        String title = request.title() == null ? "" : request.title().strip();
        String body = request.body() == null ? "" : request.body().strip();
        String targetType = normalize(request.targetType(), "");

        if (title.isEmpty() || title.length() > 300)
            throw badRequest("Title must contain 1 to 300 characters");
        if (body.isEmpty() || body.length() > 500)
            throw badRequest("Body must contain 1 to 500 characters");
        if (!Set.of("ALL", "SPECIFIC").contains(targetType))
            throw badRequest("Invalid target type");

        List<UUID> requestedIds = request.recipientIds() == null
            ? List.of() : request.recipientIds();

        if ("ALL".equals(targetType) && !requestedIds.isEmpty())
            throw badRequest("Recipient IDs must be empty for ALL");
        if ("SPECIFIC".equals(targetType) && requestedIds.isEmpty())
            throw badRequest("Please select at least one recipient");
        if (requestedIds.size() > BATCH_SIZE || requestedIds.stream().anyMatch(Objects::isNull))
            throw badRequest("Invalid recipient IDs");

        requestedIds = requestedIds.stream()
    .distinct()
    .sorted()
    .toList();

String requestHash = hashRequest(
    title, body, targetType, requestedIds
);

repository.lockIdempotencyKey(senderId, idempotencyKey);

var existing = repository.findByIdempotencyKey(
    senderId, idempotencyKey
);

if (existing.isPresent()) {
    var saved = existing.get();

    if (!saved.requestHash().equals(requestHash)) {
        throw new AppException(
            HttpStatus.CONFLICT,
            ErrorCode.REQUEST_ERROR,
            "Idempotency-Key was already used with a different request"
        );
    }

    return saved.response();
}
        List<UUID> recipients = repository.findRecipientIds(targetType, requestedIds);

        if (recipients.isEmpty())
            throw badRequest("No eligible recipients found");
        if ("SPECIFIC".equals(targetType) && recipients.size() != requestedIds.size())
            throw badRequest("One or more recipients are invalid or inactive");

        repository.lockRecipients(recipients);
        var notification = repository.createNotification( senderId, title, body, targetType, recipients.size(), idempotencyKey, requestHash );

        int inserted = 0;
        for (int i = 0; i < recipients.size(); i += BATCH_SIZE) {
            inserted += repository.insertRecipients(notification,
                recipients.subList(i, Math.min(i + BATCH_SIZE, recipients.size())));
        }

        if (inserted != recipients.size())
            throw new AppException(HttpStatus.CONFLICT, ErrorCode.REQUEST_ERROR,
                "Recipient status changed. Please try again");

        return notification;
    }

    @Transactional
    public void deleteNotification(UUID id) {
        if (!repository.deleteNotification(id))
            throw notFound();
    }

    private String hashRequest(String title, String body,
        String targetType, List<UUID> recipientIds) {

    StringBuilder canonical = new StringBuilder();

    appendField(canonical, title);
    appendField(canonical, body);
    appendField(canonical, targetType);

    for (UUID id : recipientIds) {
        appendField(canonical, id.toString());
    }

    try {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");

        return HexFormat.of().formatHex(
            digest.digest(
                canonical.toString().getBytes(StandardCharsets.UTF_8)
            )
        );
    } catch (NoSuchAlgorithmException exception) {
        throw new IllegalStateException("SHA-256 is unavailable", exception);
    }
}

private void appendField(StringBuilder builder, String value) {
    builder.append(value.length())
        .append(':')
        .append(value);
}

    private String normalize(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.strip().toUpperCase(Locale.ROOT);
    }

    private AppException badRequest(String message) {
        return new AppException(HttpStatus.BAD_REQUEST, ErrorCode.BAD_REQUEST, message);
    }

    private AppException notFound() {
        return new AppException(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND, "Notification not found");
    }
}
