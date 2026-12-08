package com.fintrack.api.dto.response.admin;

import java.util.List;

public record AdminNotificationListResponse(
    List<AdminNotificationResponse> items,
    int page,
    int size,
    long totalElements,
    int totalPages
) {}