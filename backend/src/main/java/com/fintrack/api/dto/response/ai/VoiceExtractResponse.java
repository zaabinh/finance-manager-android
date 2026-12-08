package com.fintrack.api.dto.response.ai;

import java.util.List;

/** AI_CONTRACT §3.1; the same shape is returned by ai-service with a raw (unresolved) draft. */
public record VoiceExtractResponse(TransactionDraft draft, List<String> warnings, String model, String promptVersion) {}
