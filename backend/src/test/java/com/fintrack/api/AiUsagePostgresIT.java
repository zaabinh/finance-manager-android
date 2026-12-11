
package com.fintrack.api;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fintrack.api.dto.response.ai.ReceiptExtractResponse;
import com.fintrack.api.dto.response.ai.ReceiptExtraction;
import com.fintrack.api.dto.response.ai.TransactionDraft;
import com.fintrack.api.dto.response.ai.VoiceExtractResponse;
import com.fintrack.api.entity.enums.UserRole;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;
import com.fintrack.api.service.ai.AiServiceClient;
import com.fintrack.api.service.auth.TokenService;
import com.fintrack.api.service.notification.EmailSenderService;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {
    "spring.config.import=",
    "logging.level.root=WARN",
    "logging.level.com.fintrack.api=WARN"
})
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@DirtiesContext
@Testcontainers
class AiUsagePostgresIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17.7");

    @Container
    static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7.4-alpine")
                    .withExposedPorts(6379);

    private static final String REDIS_PREFIX =
            "it-ai-usage:" + UUID.randomUUID() + ":";

    private static final String DASHBOARD =
            "/api/v1/admin/dashboard";

    private static final String VOICE =
            "/api/v1/ai/voice/extract";

    private static final String OCR =
            "/api/v1/ai/receipts/extract";

    private static final String CHAT =
            "/api/v1/ai/chat/messages";

    private static final ZoneId ZONE =
            ZoneId.of("Asia/Ho_Chi_Minh");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {

        registry.add("spring.datasource.url",
                POSTGRES::getJdbcUrl);

        registry.add("spring.datasource.username",
                POSTGRES::getUsername);

        registry.add("spring.datasource.password",
                POSTGRES::getPassword);

        registry.add("spring.data.redis.host",
                REDIS::getHost);

        registry.add("spring.data.redis.port",
                () -> REDIS.getMappedPort(6379));

        registry.add("spring.data.redis.username", () -> "");
        registry.add("spring.data.redis.password", () -> "");
        registry.add("spring.data.redis.ssl.enabled", () -> false);

        registry.add("app.auth.rate-limit-key-prefix",
                () -> REDIS_PREFIX);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TokenService tokens;

    @Autowired
    Clock clock;

    @MockitoBean
    AiServiceClient ai;

    @MockitoBean
    EmailSenderService mail;

    private String adminToken;
    private String userToken;

    @BeforeEach
    void fixtures() {

        jdbc.update("DELETE FROM fintrack.ai_usage_events");

        adminToken = tokens.createAccessToken(
                createUser(UserRole.ADMIN),
                UserRole.ADMIN
        );

        userToken = tokens.createAccessToken(
                createUser(UserRole.USER),
                UserRole.USER
        );
    }

    @Test
    void recordsVoiceSuccessAndNoResult() throws Exception {

        when(ai.voice(anyString(), anyString(),
                anyList(), any(AiServiceClient.Context.class)))
                .thenReturn(
                        new VoiceExtractResponse(
                                draft("VOICE"),
                                List.of(),
                                "mock",
                                "voice-v2"
                        ),
                        new VoiceExtractResponse(
                                null,
                                List.of("NOT_A_TRANSACTION"),
                                "mock",
                                "voice-v2"
                        )
                );

        mvc.perform(post(VOICE)
                .header("Authorization", bearer(userToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"transcript":"Uống cà phê 45000"}
                    """))
                .andExpect(status().isOk());

        mvc.perform(post(VOICE)
                .header("Authorization", bearer(userToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"transcript":"Thời tiết hôm nay thế nào"}
                    """))
                .andExpect(status().isOk());

        assertCount("VOICE", "SUCCESS", 1);
        assertCount("VOICE", "NO_RESULT", 1);
        assertTotal(2);

        assertUsage("7d", 0, "VOICE", 2, 1, 1, 0);
    }

    @Test
    void recordsReceiptSuccessAndUnpaidReceipt() throws Exception {

        when(ai.receipt(anyString(),
                any(), any(AiServiceClient.Context.class)))
                .thenReturn(
                        receipt("PAID"),
                        receipt("UNPAID")
                );

        mvc.perform(multipart(OCR)
                .file(image())
                .header("Authorization", bearer(userToken)))
                .andExpect(status().isOk());

        mvc.perform(multipart(OCR)
                .file(image())
                .header("Authorization", bearer(userToken)))
                .andExpect(status().isOk());

        assertCount("OCR", "SUCCESS", 1);
        assertCount("OCR", "NO_RESULT", 1);
        assertTotal(2);

        assertUsage("7d", 1, "OCR", 2, 1, 1, 0);
    }

    @Test
    void recordsChatOnceAcrossMultipleToolCalls() throws Exception {

        when(ai.chatTurn(
                anyString(),
                anyString(),
                isNull(),
                any(AiServiceClient.Context.class),
                anyList()
        )).thenReturn(
                new AiServiceClient.ChatTurn(
                        "tool_calls",
                        List.of(new AiServiceClient.ToolCall(
                                "get_balance",
                                Map.of("walletName", "Test wallet")
                        )),
                        null,
                        null,
                        "mock",
                        "chat-v1"
                ),
                new AiServiceClient.ChatTurn(
                        "answer",
                        null,
                        "Không tìm thấy ví.",
                        null,
                        "mock",
                        "chat-v1"
                )
        );

        mvc.perform(post(CHAT)
                .header("Authorization", bearer(userToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"message":"Kiểm tra số dư ví Test wallet"}
                    """))
                .andExpect(status().isOk());

        verify(ai, times(2)).chatTurn(
                anyString(),
                anyString(),
                isNull(),
                any(AiServiceClient.Context.class),
                anyList()
        );

        assertCount("CHAT", "SUCCESS", 1);
        assertTotal(1);

        assertUsage("7d", 2, "CHAT", 1, 1, 0, 0);
    }

    @Test
    void recordsTechnicalErrorsForAllFeatures() throws Exception {

        doThrow(new AppException(
                HttpStatus.SERVICE_UNAVAILABLE,
                ErrorCode.AI_UNAVAILABLE,
                "AI unavailable"
        )).when(ai).requireAvailable();

        mvc.perform(post(VOICE)
                .header("Authorization", bearer(userToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"transcript":"Uống cà phê 45000"}
                    """))
                .andExpect(status().isServiceUnavailable());

        mvc.perform(multipart(OCR)
                .file(image())
                .header("Authorization", bearer(userToken)))
                .andExpect(status().isServiceUnavailable());

        mvc.perform(post(CHAT)
                .header("Authorization", bearer(userToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"message":"Xin chào"}
                    """))
                .andExpect(status().isServiceUnavailable());

        assertCount("VOICE", "ERROR", 1);
        assertCount("OCR", "ERROR", 1);
        assertCount("CHAT", "ERROR", 1);
        assertTotal(3);

        assertUsage("7d", 0, "VOICE", 1, 0, 0, 1);
        assertUsage("7d", 1, "OCR", 1, 0, 0, 1);
        assertUsage("7d", 2, "CHAT", 1, 0, 0, 1);
    }

    @Test
    void invalidRequestIsNotRecorded() throws Exception {

        mvc.perform(post(VOICE)
                .header("Authorization", bearer(userToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"transcript":"   "}
                    """))
                .andExpect(status().isBadRequest());

        assertTotal(0);
    }

    @Test
    void dashboardReturnsZeroStatisticsAndRequiresAdmin()
            throws Exception {

        mvc.perform(get(DASHBOARD))
                .andExpect(status().isUnauthorized());

        mvc.perform(get(DASHBOARD)
                .header("Authorization", bearer(userToken)))
                .andExpect(status().isForbidden());

        mvc.perform(get(DASHBOARD)
                .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.aiUsage.length()")
                        .value(3));

        assertUsage("7d", 0, "VOICE", 0, 0, 0, 0);
        assertUsage("7d", 1, "OCR", 0, 0, 0, 0);
        assertUsage("7d", 2, "CHAT", 0, 0, 0, 0);
    }

    @Test
    void dashboardFiltersUsageByPeriod() throws Exception {

        LocalDate today = clock.instant()
                .atZone(ZONE)
                .toLocalDate();

        insertEvent("VOICE", "SUCCESS", today);
        insertEvent("VOICE", "NO_RESULT", today.minusDays(10));
        insertEvent("VOICE", "ERROR", today.minusDays(45));
        insertEvent("VOICE", "SUCCESS", today.minusMonths(4));
        insertEvent("VOICE", "SUCCESS", today.minusMonths(13));

        assertUsage("7d", 0, "VOICE", 1, 1, 0, 0);
        assertUsage("30d", 0, "VOICE", 2, 1, 1, 0);
        assertUsage("3m", 0, "VOICE", 3, 1, 1, 1);
        assertUsage("1y", 0, "VOICE", 4, 2, 1, 1);

        mvc.perform(get(DASHBOARD)
                .param("period", "invalid")
                .header("Authorization", bearer(adminToken)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void migrationEnforcesConstraintsAndStoresOnlyMetadata() {

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO fintrack.ai_usage_events
                    (feature, outcome, latency_ms)
                VALUES ('UNKNOWN', 'SUCCESS', 10)
                """))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO fintrack.ai_usage_events
                    (feature, outcome, latency_ms)
                VALUES ('VOICE', 'UNKNOWN', 10)
                """))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO fintrack.ai_usage_events
                    (feature, outcome, latency_ms)
                VALUES ('VOICE', 'SUCCESS', -1)
                """))
                .isInstanceOf(DataIntegrityViolationException.class);

        var columns = jdbc.queryForList("""
                SELECT column_name
                FROM information_schema.columns
                WHERE table_schema = 'fintrack'
                  AND table_name = 'ai_usage_events'
                """, String.class);

        assertThat(columns).containsExactlyInAnyOrder(
                "id",
                "feature",
                "outcome",
                "latency_ms",
                "created_at"
        );

        assertTotal(0);
    }

    private void assertUsage(
            String period,
            int index,
            String feature,
            int total,
            int successful,
            int noResult,
            int failed
    ) throws Exception {

        String path = "$.data.aiUsage[" + index + "]";

        mvc.perform(get(DASHBOARD)
                .param("period", period)
                .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(path + ".feature")
                        .value(feature))
                .andExpect(jsonPath(path + ".total")
                        .value(total))
                .andExpect(jsonPath(path + ".successful")
                        .value(successful))
                .andExpect(jsonPath(path + ".noResult")
                        .value(noResult))
                .andExpect(jsonPath(path + ".failed")
                        .value(failed));
    }

    private void assertCount(
            String feature,
            String outcome,
            long expected
    ) {
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM fintrack.ai_usage_events
                WHERE feature = ?
                  AND outcome = ?
                """, Long.class, feature, outcome))
                .isEqualTo(expected);
    }

    private void assertTotal(long expected) {
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM fintrack.ai_usage_events
                """, Long.class))
                .isEqualTo(expected);
    }

    private void insertEvent(
            String feature,
            String outcome,
            LocalDate date
    ) {
        jdbc.update("""
                INSERT INTO fintrack.ai_usage_events
                    (feature, outcome, latency_ms, created_at)
                VALUES (?, ?, 100, ?)
                """,
                feature,
                outcome,
                Timestamp.from(
                        date.atStartOfDay(ZONE).toInstant()
                )
        );
    }

    private TransactionDraft draft(String source) {
        return new TransactionDraft(
                "EXPENSE",
                45000L,
                "VND",
                "Test transaction",
                null,
                null,
                null,
                null,
                null,
                new TransactionDraft.Hints(
                        null, null, null, null
                ),
                List.of(),
                List.of(),
                source
        );
    }

    private ReceiptExtractResponse receipt(String paymentStatus) {

        var extraction = new ReceiptExtraction(
                "RECEIPT",
                paymentStatus,
                "Test Mart",
                45000L,
                null,
                null,
                45000L,
                "PAID".equals(paymentStatus) ? 45000L : null,
                "VND",
                null,
                "CASH",
                Map.of()
        );

        return new ReceiptExtractResponse(
                extraction,
                draft("RECEIPT"),
                List.of(),
                "mock",
                "receipt-v2"
        );
    }

    private MockMultipartFile image() {

        byte[] bytes = Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aX1sAAAAASUVORK5CYII="
        );

        return new MockMultipartFile(
                "image",
                "receipt.png",
                "image/png",
                bytes
        );
    }

    private UUID createUser(UserRole role) {

        UUID id = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO fintrack.users
                    (id, username, email, password_hash,
                     role, status, email_verified)
                VALUES (?, ?, ?, 'hash', ?, 'ACTIVE', true)
                """,
                id,
                "ai-usage-" + id,
                "ai-usage-" + id + "@example.test",
                role.name()
        );

        jdbc.update("""
                INSERT INTO fintrack.user_preferences
                    (user_id, display_name, time_zone)
                VALUES (?, 'AI Usage Test', 'Asia/Ho_Chi_Minh')
                """, id);

        return id;
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
