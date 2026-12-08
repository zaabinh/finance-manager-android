package com.fintrack.api.dto.response.admin;

import java.time.Instant;
import java.util.UUID;

public record AdminNotificationResponse(
    UUID id,
    UUID senderId,
    String title,
    String body,
    String targetType,
    int recipientCount,
    Instant sentAt,
    String status
) {}