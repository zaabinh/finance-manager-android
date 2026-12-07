package com.fintrack.api.service.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fintrack.api.config.AiProperties;
import com.fintrack.api.dto.response.ai.ReceiptExtractResponse;
import com.fintrack.api.dto.response.ai.TransactionDraft;
import com.fintrack.api.dto.response.ai.VoiceExtractResponse;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Spring Boot → ai-service (AI_CONTRACT §6.1). Owns the global bulkhead and a consecutive-failure circuit breaker.
 * Logs only requestId, endpoint, latency, outcome, model and promptVersion — never request or model content.
 */
@Component
@Profile("!test")
@EnableConfigurationProperties(AiProperties.class)
public class AiServiceClient {
    public record Context(String referenceTime, String timeZone, String locale, List<Ref> wallets, List<Ref> categories) {
        public record Ref(String name, String type) {}
    }
    public record ToolCall(String name, Map<String, Object> args) {}
    public record ToolResult(String name, Map<String, Object> args, Object result) {}
    /** kind = tool_calls | answer | draft; branch fields not used by the kind are omitted by ai-service. */
    public record ChatTurn(String kind, List<ToolCall> toolCalls, String answer, TransactionDraft draft,
            String model, String promptVersion) {}

    static final int MAX_CONCURRENT = 8;
    static final Duration BULKHEAD_WAIT = Duration.ofSeconds(2);
    static final int FAILURES_TO_OPEN = 5;
    static final Duration OPEN_FOR = Duration.ofSeconds(30);
    private static final Logger LOGGER = LoggerFactory.getLogger(AiServiceClient.class);
    private record VoiceBody(String transcript, List<String> alternatives, Context context) {}
    private record ChatBody(String message, TransactionDraft pendingDraft, Context context, List<ToolResult> toolResults) {}

    private final AiProperties properties;
    private final RestClient client;
    private final RestClient receiptClient;
    private final ObjectMapper json;
    private final Semaphore bulkhead = new Semaphore(MAX_CONCURRENT);
    private final AtomicInteger consecutiveFailures = new AtomicInteger();
    private volatile long openUntilNanos = System.nanoTime();

    @Autowired
    public AiServiceClient(AiProperties properties, ObjectMapper json) {
        this(properties, build(properties, properties.readTimeout()), build(properties, properties.receiptReadTimeout()), json);
        if (properties.enabled() && !properties.usable())
            LOGGER.warn("AI is enabled but AI_SERVICE_URL or AI_INTERNAL_TOKEN (>= 32 bytes) is missing; AI endpoints return 503");
    }
    // Tests bind both clients to one MockRestServiceServer.
    AiServiceClient(AiProperties properties, RestClient client, RestClient receiptClient, ObjectMapper json) {
        this.properties = properties; this.client = client; this.receiptClient = receiptClient; this.json = json;
    }

    private static RestClient build(AiProperties properties, Duration readTimeout) {
        if (!properties.usable()) return null;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1) // uvicorn speaks HTTP/1.1; default HTTP_2 sends an h2c upgrade on every call
                .connectTimeout(properties.connectTimeout()).build());
        factory.setReadTimeout(readTimeout);
        return RestClient.builder().baseUrl(properties.serviceUrl()).requestFactory(factory).build();
    }

    /** Disabled or misconfigured AI never reaches quota or the network. */
    public void requireAvailable() {
        if (!properties.usable()) throw failure(ErrorCode.AI_UNAVAILABLE);
    }

    public VoiceExtractResponse voice(String requestId, String transcript, List<String> alternatives, Context context) {
        return call(client, "/internal/v1/voice/extract", requestId, MediaType.APPLICATION_JSON,
                new VoiceBody(transcript, alternatives, context), VoiceExtractResponse.class);
    }

    public ReceiptExtractResponse receipt(String requestId, ReceiptImageValidator.Image image, Context context) {
        var parts = new MultipartBodyBuilder();
        parts.part("image", image.bytes()).filename(image.filename()).contentType(image.contentType());
        try {
            parts.part("context", json.writeValueAsString(context), MediaType.APPLICATION_JSON);
        } catch (JsonProcessingException impossible) { throw new IllegalStateException(impossible); }
        return call(receiptClient, "/internal/v1/receipts/extract", requestId, MediaType.MULTIPART_FORM_DATA,
                parts.build(), ReceiptExtractResponse.class);
    }

    public ChatTurn chatTurn(String requestId, String message, TransactionDraft pendingDraft, Context context,
            List<ToolResult> toolResults) {
        return call(client, "/internal/v1/chat/turn", requestId, MediaType.APPLICATION_JSON,
                new ChatBody(message, pendingDraft, context, toolResults), ChatTurn.class);
    }

    private <T> T call(RestClient target, String endpoint, String requestId, MediaType contentType, Object body, Class<T> type) {
        requireAvailable();
        if (System.nanoTime() - openUntilNanos < 0) {
            log(requestId, endpoint, 0, "CIRCUIT_OPEN", null);
            throw failure(ErrorCode.AI_UNAVAILABLE);
        }
        try {
            if (!bulkhead.tryAcquire(BULKHEAD_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
                log(requestId, endpoint, 0, "BULKHEAD_FULL", null);
                throw failure(ErrorCode.AI_UNAVAILABLE);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw failure(ErrorCode.AI_UNAVAILABLE);
        }
        long started = System.nanoTime();
        JsonNode node = null;
        ErrorCode outcome = null;
        try {
            node = target.post().uri(endpoint).header("X-Internal-Token", properties.internalToken())
                    .header("X-Request-Id", requestId).contentType(contentType)
                    .body(body).retrieve().body(JsonNode.class);
            if (node == null || !node.isObject()) outcome = ErrorCode.AI_BAD_OUTPUT;
            else return json.treeToValue(node, type);
            throw failure(outcome);
        } catch (RestClientResponseException error) {
            int status = error.getStatusCode().value();
            outcome = status == 502 ? ErrorCode.AI_BAD_OUTPUT : status == 504 ? ErrorCode.AI_TIMEOUT : ErrorCode.AI_UNAVAILABLE;
            // 503 is the provider being down; any other status means Core and ai-service disagree on the contract.
            if (status != 502 && status != 503 && status != 504)
                LOGGER.warn("ai-service integration error requestId={} endpoint={} status={}", requestId, endpoint, status);
            throw failure(outcome);
        } catch (ResourceAccessException error) {
            outcome = timedOut(error) ? ErrorCode.AI_TIMEOUT : ErrorCode.AI_UNAVAILABLE;
            throw failure(outcome);
        } catch (RestClientException | JsonProcessingException | IllegalArgumentException unreadable) {
            outcome = ErrorCode.AI_BAD_OUTPUT;
            throw failure(outcome);
        } finally {
            bulkhead.release();
            if (outcome == ErrorCode.AI_UNAVAILABLE || outcome == ErrorCode.AI_TIMEOUT) {
                if (consecutiveFailures.incrementAndGet() >= FAILURES_TO_OPEN) openUntilNanos = System.nanoTime() + OPEN_FOR.toNanos();
            } else consecutiveFailures.set(0); // ai-service answered, even if the model output was bad
            log(requestId, endpoint, (System.nanoTime() - started) / 1_000_000, outcome == null ? "OK" : outcome.name(), node);
        }
    }

    /** Read timeouts are AI_TIMEOUT; a connect timeout or refusal means ai-service is unreachable (AI_UNAVAILABLE). */
    private static boolean timedOut(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof HttpConnectTimeoutException || cause instanceof ConnectException) return false;
            if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) return true;
        }
        return false;
    }

    private static void log(String requestId, String endpoint, long latencyMs, String outcome, JsonNode node) {
        String model = node == null ? null : node.path("model").asText(null);
        String promptVersion = node == null ? null : node.path("promptVersion").asText(null);
        LOGGER.info("ai-service call requestId={} endpoint={} latencyMs={} outcome={} model={} promptVersion={}",
                requestId, endpoint, latencyMs, outcome, model, promptVersion);
    }

    static AppException failure(ErrorCode code) {
        return switch (code) {
            case AI_TIMEOUT -> new AppException(HttpStatus.GATEWAY_TIMEOUT, code, "Dịch vụ AI phản hồi quá lâu");
            case AI_BAD_OUTPUT -> new AppException(HttpStatus.BAD_GATEWAY, code, "Dịch vụ AI trả kết quả không hợp lệ");
            default -> new AppException(HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.AI_UNAVAILABLE, "Dịch vụ AI tạm thời không khả dụng");
        };
    }
}
