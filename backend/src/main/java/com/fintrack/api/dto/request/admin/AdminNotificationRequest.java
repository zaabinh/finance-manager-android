package com.fintrack.api.dto.request.admin;

import java.util.List;
import java.util.UUID;

public record AdminNotificationRequest(
    String title,
    String body,
    String targetType,
    List<UUID> recipientIds
) {}