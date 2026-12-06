package com.fintrack.api.dto.response.ai;

import java.util.Map;

/** AI_CONTRACT §3.2 receipt block, passed through from ai-service. */
public record ReceiptExtraction(String documentType, String paymentStatus, String merchant,
        Long subtotalMinor, Long discountMinor, Long taxMinor, Long totalMinor, Long paidMinor,
        String currency, String transactionDate, String paymentMethod, Map<String, String> evidence) {}
