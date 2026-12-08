package com.fintrack.api.controller;

import com.fintrack.api.dto.request.ai.ChatMessageRequest;
import com.fintrack.api.dto.request.ai.VoiceExtractRequest;
import com.fintrack.api.dto.response.ai.ChatMessageResponse;
import com.fintrack.api.dto.response.ai.ReceiptExtractResponse;
import com.fintrack.api.dto.response.ai.VoiceExtractResponse;
import com.fintrack.api.security.AuthenticatedUser;
import com.fintrack.api.service.ai.AiGatewayService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** AI drafts only (AI_CONTRACT §3); nothing here writes a transaction. */
@RestController
@Profile("!test")
@RequestMapping("/api/v1/ai")
@io.swagger.v3.oas.annotations.tags.Tag(name = "AI")
@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
public class AiController {
    private final AiGatewayService ai;
    public AiController(AiGatewayService ai) { this.ai = ai; }

    @PostMapping(path = "/voice/extract", consumes = MediaType.APPLICATION_JSON_VALUE)
    public VoiceExtractResponse voice(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(name = "X-Request-Id", required = false) String requestId, @RequestBody VoiceExtractRequest body) {
        return ai.voice(user.id(), requestId(requestId), body);
    }

    @PostMapping(path = "/receipts/extract", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ReceiptExtractResponse receipt(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(name = "X-Request-Id", required = false) String requestId,
            @RequestPart(name = "image", required = false) MultipartFile image) {
        return ai.receipt(user.id(), requestId(requestId), image);
    }

    @PostMapping(path = "/chat/messages", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ChatMessageResponse chat(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(name = "X-Request-Id", required = false) String requestId, @Valid @RequestBody ChatMessageRequest body) {
        return ai.chat(user.id(), requestId(requestId), body);
    }

    /** Client ids are echoed into logs, so anything but a short token is replaced. */
    static String requestId(String header) {
        return header != null && header.matches("[A-Za-z0-9._-]{1,64}") ? header : UUID.randomUUID().toString();
    }
}
