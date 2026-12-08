package com.fintrack.api.dto.request.ai;

import java.util.List;

/** Lengths are checked after trimming in AiGatewayService (AI_CONTRACT §3.1). */
public record VoiceExtractRequest(String transcript, List<String> alternatives) {
    @Override public String toString() { return "VoiceExtractRequest[REDACTED]"; }
}
