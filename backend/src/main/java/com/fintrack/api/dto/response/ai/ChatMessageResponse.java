package com.fintrack.api.dto.response.ai;

import java.util.List;
import java.util.Map;

/** AI_CONTRACT §3.3. action is null or REVIEW_DRAFT (then draft is set); facts name the tools used, never numbers. */
public record ChatMessageResponse(String conversationId, String answer, List<Map<String, Object>> facts,
        String action, TransactionDraft draft, String model, String promptVersion) {}
