package com.fintrack.api.dto.response.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * AI_CONTRACT §2. Also the shape of the internal RawDraft (IDs and occurredAt null) and of the client's pendingDraft;
 * IDs from either source are never trusted and are re-resolved from hints.
 */
public record TransactionDraft(String type, Long amountMinor, String currency,
        @Size(max = 2000) String note, @Size(max = 160) String payee, Instant occurredAt,
        UUID walletId, UUID destinationWalletId, UUID categoryId, @Valid Hints hints,
        @Size(max = 9) List<String> missingFields, @Size(max = 9) List<String> uncertainFields, String source) {
    public record Hints(@Size(max = 100) String wallet, @Size(max = 100) String destinationWallet,
            @Size(max = 100) String category, @Pattern(regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2}") String date) {}
}
