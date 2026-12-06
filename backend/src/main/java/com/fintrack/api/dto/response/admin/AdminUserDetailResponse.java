
package com.fintrack.api.dto.response.admin;

import java.time.Instant;
import java.util.UUID;

public record AdminUserDetailResponse(
        UUID id,
        String username,
        String displayName,
        String email,
        String status,
        boolean emailVerified,
        boolean onboardingCompleted,
        Instant createdAt,
        Instant updatedAt,
        long totalTransactions,
        long totalWallets,
        long totalCategories
) {}
