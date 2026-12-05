
package com.fintrack.api.dto.response.admin;

import java.time.Instant;
import java.util.UUID;

public record AdminUserResponse(
        UUID id,
        String username,
        String displayName,
        String email,
        Instant createdAt,
        String status,
        long totalTransactions,
        long totalWallets
) {}
