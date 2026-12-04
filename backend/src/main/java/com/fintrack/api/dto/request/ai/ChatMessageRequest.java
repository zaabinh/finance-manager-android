package com.fintrack.api.dto.request.ai;

import com.fintrack.api.dto.response.ai.TransactionDraft;
import jakarta.validation.Valid;

/** conversationId stays a string so a malformed value is a 400 VALIDATION_ERROR, not a JSON parse error. */
public record ChatMessageRequest(String message, String conversationId, @Valid TransactionDraft pendingDraft) {
    @Override public String toString() { return "ChatMessageRequest[REDACTED]"; }
}
