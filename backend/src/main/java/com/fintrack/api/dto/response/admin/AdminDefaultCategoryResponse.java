package com.fintrack.api.dto.response.admin;

import java.time.Instant;
import java.util.UUID;

public record AdminDefaultCategoryResponse(
        UUID id,
        String name,
        String categoryType,
        String iconKey,
        String colorHex,
        int sortOrder,
        Instant createdAt,
        Instant updatedAt
) {}