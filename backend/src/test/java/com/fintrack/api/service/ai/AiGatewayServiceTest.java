package com.fintrack.api.service.ai;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import com.fintrack.api.dto.request.ai.ChatMessageRequest;
import com.fintrack.api.dto.request.ai.VoiceExtractRequest;
import com.fintrack.api.dto.response.ai.TransactionDraft;
import com.fintrack.api.dto.response.category.CategoryResponse;
import com.fintrack.api.dto.response.dashboard.DashboardResponse;
import com.fintrack.api.dto.response.wallet.WalletResponse;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;
import com.fintrack.api.exception.RetryAfterException;
import com.fintrack.api.service.auth.RateLimitingService;
import com.fintrack.api.service.budget.MonthlyBudgetService;
import com.fintrack.api.service.category.CategoryService;
import com.fintrack.api.service.dashboard.DashboardService;
import com.fintrack.api.service.finance.FinanceSupport;
import com.fintrack.api.service.wallet.WalletService;
import com.fintrack.api.repository.AiUsageRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.client.MockRestServiceServer;

class AiGatewayServiceTest {
    static final String TURN = AiTestSupport.URL + "/internal/v1/chat/turn";
    final UUID user = UUID.randomUUID(), cash = UUID.randomUUID(), drinks = UUID.randomUUID();
    final RateLimitingService limits = mock(RateLimitingService.class);
    final FinanceSupport finance = mock(FinanceSupport.class);
    final WalletService wallets = mock(WalletService.class);
    final CategoryService categories = mock(CategoryService.class);
    final DashboardService dashboard = mock(DashboardService.class);
    final MonthlyBudgetService budgets = mock(MonthlyBudgetService.class);
    final Clock clock = Clock.fixed(Instant.parse("2026-12-04T03:30:45Z"), ZoneId.of("UTC"));
    final AiUsageRepository usageRepository = mock(AiUsageRepository.class);
    final AiUsageService usage = new AiUsageService(usageRepository);
    MockRestServiceServer server;
    AiGatewayService gateway;

    @BeforeEach void setup() {
        var ai = AiTestSupport.wired();
        server = ai.server();
        gateway = new AiGatewayService( ai.client(), new ChatToolExecutor( ai.client(), wallets, categories, dashboard, budgets),
         limits, finance, wallets, categories, clock, usage );
        Instant at = Instant.parse("2026-01-01T00:00:00Z");
        when(finance.zone(user)).thenReturn(ZoneId.of("Asia/Ho_Chi_Minh"));
        when(wallets.list(user, "ACTIVE")).thenReturn(List.of(
                new WalletResponse(cash, "Tiền mặt", "CASH", "VND", 0, 1_500_000, true, 0, null, at, at)));
        when(categories.list(eq(user), anyString(), isNull())).thenReturn(List.of(
                new CategoryResponse(drinks, "Đồ uống", "EXPENSE", "coffee", null, 0, null, at, at)));
    }

    static void assertFails(Runnable call, int status, ErrorCode code) {
        AiServiceClientTest.assertFails(call, status, code);
    }

    DashboardResponse dashboard(String month) {
        return new DashboardResponse(month, "Asia/Ho_Chi_Minh", "VND", Instant.now(), new DashboardResponse.User("An"),
                new DashboardResponse.Assets(1_500_000, 1_500_000, 0, 1),
                new DashboardResponse.MonthlyFlow(12_000_000, 3_250_000, 8_750_000),
                new DashboardResponse.Budget(0, 0, 0, 0, BigDecimal.ZERO, 0, "NONE", 0, 0), List.of(),
                new DashboardResponse.Notifications(false, null));
    }

    @Test void voiceSendsNamesOnlyContextAndResolvesTheDraft() {
        server.expect(requestTo(AiTestSupport.URL + "/internal/v1/voice/extract"))
                .andExpect(jsonPath("$.context.referenceTime").value("2026-12-04T10:30:45+07:00"))
                .andExpect(jsonPath("$.context.timeZone").value("Asia/Ho_Chi_Minh"))
                .andExpect(jsonPath("$.context.locale").value("vi-VN"))
                .andExpect(jsonPath("$.context.wallets[0].name").value("Tiền mặt"))
                .andExpect(jsonPath("$.context.wallets[0].type").value("CASH"))
                .andExpect(jsonPath("$.context.categories[0].type").value("EXPENSE"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(cash.toString()))))
                .andExpect(jsonPath("$.alternatives[0]").value("uống cà phê 45 nghìn"))
                .andRespond(withSuccess("""
                        {"draft":{"type":"EXPENSE","amountMinor":45000,"currency":"VND","note":"Cà phê","payee":null,
                          "occurredAt":null,"walletId":null,"destinationWalletId":null,"categoryId":null,
                          "hints":{"wallet":"tiền mặt","destinationWallet":null,"category":"đồ uống","date":"2026-12-03"},
                          "missingFields":[],"uncertainFields":[],"source":"VOICE"},
                         "warnings":[],"model":"mock/mock-1","promptVersion":"voice-v1"}""", MediaType.APPLICATION_JSON));
        var response = gateway.voice(user, "req", new VoiceExtractRequest("  hôm qua uống cà phê 45k tiền mặt ",
                java.util.Arrays.asList("uống cà phê 45 nghìn", "", null)));
        var draft = response.draft();
        assertThat(draft.walletId()).isEqualTo(cash);
        assertThat(draft.categoryId()).isEqualTo(drinks);
        assertThat(draft.occurredAt()).isEqualTo(Instant.parse("2026-12-03T03:30:00Z"));
        assertThat(draft.missingFields()).isEmpty();
        assertThat(draft.source()).isEqualTo("VOICE");
        assertThat(response.promptVersion()).isEqualTo("voice-v1");
        verify(limits).checkAndRecord("ai-voice", user.toString(), 30, Duration.ofMinutes(10), ErrorCode.AI_RATE_LIMITED);
        server.verify();
    }

    @Test void validatesInputLengthsAfterTrimming() {
        assertFails(() -> gateway.voice(user, "r", new VoiceExtractRequest("   ", null)), 400, ErrorCode.VALIDATION_ERROR);
        assertFails(() -> gateway.voice(user, "r", new VoiceExtractRequest("a".repeat(501), null)), 400, ErrorCode.VALIDATION_ERROR);
        assertFails(() -> gateway.voice(user, "r", new VoiceExtractRequest("ok", List.of("a", "b", "c", "d"))), 400, ErrorCode.VALIDATION_ERROR);
        assertFails(() -> gateway.voice(user, "r", new VoiceExtractRequest("ok", List.of("a".repeat(501)))), 400, ErrorCode.VALIDATION_ERROR);
        assertFails(() -> gateway.chat(user, "r", new ChatMessageRequest("a".repeat(1001), null, null)), 400, ErrorCode.VALIDATION_ERROR);
        assertFails(() -> gateway.chat(user, "r", new ChatMessageRequest("hi", "not-a-uuid", null)), 400, ErrorCode.VALIDATION_ERROR);
        assertFails(() -> gateway.chat(user, "r", new ChatMessageRequest("hi", "1-1-1-1-1", null)), 400, ErrorCode.VALIDATION_ERROR);
        server.expect(requestTo(AiTestSupport.URL + "/internal/v1/voice/extract"))
                .andExpect(jsonPath("$.transcript").value("a".repeat(500)))
                .andRespond(withSuccess(AiServiceClientTest.VOICE_OK, MediaType.APPLICATION_JSON));
        assertThat(gateway.voice(user, "r", new VoiceExtractRequest(" " + "a".repeat(500) + " ", null)).draft()).isNull();
        server.verify();
    }

    @Test void quotaExceededIs429WithRetryAfterAndFullFallbackIsAiUnavailable() {
        doThrow(new AppException(HttpStatus.TOO_MANY_REQUESTS, ErrorCode.AI_RATE_LIMITED, "x"))
                .when(limits).checkAndRecord(eq("ai-voice"), anyString(), anyInt(), any(), eq(ErrorCode.AI_RATE_LIMITED));
        assertThatThrownBy(() -> gateway.voice(user, "r", new VoiceExtractRequest("cà phê", null)))
                .isInstanceOfSatisfying(RetryAfterException.class, error -> {
                    assertThat(error.getErrorCode()).isEqualTo(ErrorCode.AI_RATE_LIMITED);
                    assertThat(error.getRetryAfterSeconds()).isEqualTo(600);
                });
        doThrow(new AppException(HttpStatus.TOO_MANY_REQUESTS, ErrorCode.AI_RATE_LIMITED, "x"))
                .when(limits).checkAndRecord(eq("ai-chat-day"), anyString(), eq(200), eq(Duration.ofDays(1)), any());
        assertThatThrownBy(() -> gateway.chat(user, "r", new ChatMessageRequest("hi", null, null)))
                .isInstanceOfSatisfying(RetryAfterException.class, error -> assertThat(error.getRetryAfterSeconds()).isEqualTo(86_400));
        doThrow(new AppException(HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.AUTH_RATE_LIMIT_UNAVAILABLE, "full"))
                .when(limits).checkAndRecord(eq("ai-receipt-day"), anyString(), anyInt(), any(), any());
        assertFails(() -> gateway.receipt(user, "r", null), 503, ErrorCode.AI_UNAVAILABLE);
        server.verify(); // nothing reached ai-service
    }

    @Test void receiptUnpaidOrNonReceiptGivesNoDraft() throws Exception {
        var image = new MockMultipartFile("image", "r.jpg", "image/jpeg", ReceiptImageValidatorTest.encode("jpg", 40, 20));
        String draft = """
                {"type":"EXPENSE","amountMinor":200000,"currency":"VND","hints":{"wallet":"Tiền mặt","category":"Đồ uống","date":null},
                 "missingFields":[],"uncertainFields":[],"source":"RECEIPT"}""";
        server.expect(requestTo(AiTestSupport.URL + "/internal/v1/receipts/extract")).andRespond(withSuccess("""
                {"receipt":{"documentType":"RECEIPT","paymentStatus":"UNPAID","totalMinor":200000,"transactionDate":"2026-12-01"},
                 "draft":%s,"warnings":[],"model":"mock/mock-1","promptVersion":"receipt-v1"}""".formatted(draft), MediaType.APPLICATION_JSON));
        server.expect(requestTo(AiTestSupport.URL + "/internal/v1/receipts/extract")).andRespond(withSuccess("""
                {"receipt":{"documentType":"OTHER","paymentStatus":"PAID","totalMinor":200000},
                 "draft":%s,"warnings":[],"model":"mock/mock-1","promptVersion":"receipt-v1"}""".formatted(draft), MediaType.APPLICATION_JSON));
        server.expect(requestTo(AiTestSupport.URL + "/internal/v1/receipts/extract")).andRespond(withSuccess("""
                {"receipt":{"documentType":"RECEIPT","paymentStatus":"UNKNOWN","totalMinor":200000,"transactionDate":"2026-12-01"},
                 "draft":%s,"warnings":[],"model":"mock/mock-1","promptVersion":"receipt-v1"}""".formatted(draft), MediaType.APPLICATION_JSON));
        var unpaid = gateway.receipt(user, "r", image);
        assertThat(unpaid.draft()).isNull();
        assertThat(unpaid.warnings()).containsExactly("UNPAID_DOCUMENT");
        assertThat(unpaid.receipt().paymentStatus()).isEqualTo("UNPAID");
        var other = gateway.receipt(user, "r", image);
        assertThat(other.draft()).isNull();
        assertThat(other.warnings()).containsExactly("NOT_A_RECEIPT");
        var unknown = gateway.receipt(user, "r", image);
        assertThat(unknown.draft().walletId()).isEqualTo(cash);
        assertThat(unknown.draft().source()).isEqualTo("RECEIPT");
        assertThat(unknown.draft().occurredAt()).isEqualTo(Instant.parse("2026-12-01T03:30:00Z")); // receipt date
        verify(limits, times(3)).checkAndRecord("ai-receipt", user.toString(), 10, Duration.ofMinutes(10), ErrorCode.AI_RATE_LIMITED);
        verify(limits, times(3)).checkAndRecord("ai-receipt-day", user.toString(), 50, Duration.ofDays(1), ErrorCode.AI_RATE_LIMITED);
        server.verify();
    }

    @Test void receiptImageIsValidatedBeforeAiService() {
        assertFails(() -> gateway.receipt(user, "r", new MockMultipartFile("image", "x.jpg", "image/jpeg", "GIF89a".getBytes())),
                415, ErrorCode.AI_IMAGE_UNSUPPORTED);
        assertFails(() -> gateway.receipt(user, "r", null), 400, ErrorCode.VALIDATION_ERROR);
        server.verify();
    }

    @Test void chatRunsToolLoopWithJwtUserAndKeepsGroundedAnswer() {
        when(dashboard.get(user, "2026-12")).thenReturn(dashboard("2026-12"));
        server.expect(requestTo(TURN)).andExpect(jsonPath("$.toolResults").isEmpty())
                .andRespond(withSuccess("""
                        {"kind":"tool_calls","toolCalls":[{"name":"get_monthly_summary","args":{"month":"2026-12"}}],
                         "model":"mock/mock-1","promptVersion":"chat-v1"}""", MediaType.APPLICATION_JSON));
        server.expect(requestTo(TURN))
                .andExpect(jsonPath("$.toolResults[0].name").value("get_monthly_summary"))
                .andExpect(jsonPath("$.toolResults[0].args.month").value("2026-12"))
                .andExpect(jsonPath("$.toolResults[0].result.expenseMinor").value(3_250_000))
                .andRespond(withSuccess("""
                        {"kind":"answer","answer":"Tháng 12/2026 bạn đã chi 3.250.000 đ, thu 12 triệu.",
                         "model":"mock/mock-1","promptVersion":"chat-v1"}""", MediaType.APPLICATION_JSON));
        var response = gateway.chat(user, "r", new ChatMessageRequest("Tháng này tôi chi bao nhiêu?", null, null));
        assertThat(response.answer()).isEqualTo("Tháng 12/2026 bạn đã chi 3.250.000 đ, thu 12 triệu.");
        assertThat(response.facts()).containsExactly(java.util.Map.of("tool", "get_monthly_summary", "month", "2026-12"));
        assertThat(response.action()).isNull();
        assertThat(response.draft()).isNull();
        assertThat(UUID.fromString(response.conversationId())).isNotNull();
        verify(dashboard).get(user, "2026-12");
        server.verify();
    }

    @Test void answerWithAmountsNotInToolResultsFallsBackToTemplate() {
        when(dashboard.get(user, "2026-12")).thenReturn(dashboard("2026-12"));
        server.expect(requestTo(TURN)).andRespond(withSuccess("""
                {"kind":"tool_calls","toolCalls":[{"name":"get_monthly_summary","args":{"month":"2026-12"}}]}""", MediaType.APPLICATION_JSON));
        server.expect(requestTo(TURN)).andRespond(withSuccess("""
                {"kind":"answer","answer":"Bạn đã chi 9.999.000 đ, khoảng 3,3 triệu."}""", MediaType.APPLICATION_JSON));
        var response = gateway.chat(user, "r", new ChatMessageRequest("Tháng này tôi chi bao nhiêu?", null, null));
        assertThat(response.answer()).isEqualTo("Tháng 12/2026: thu 12.000.000 đ, chi 3.250.000 đ, chênh lệch 8.750.000 đ.");
        server.verify();
    }

    @Test void disallowedToolsOrArgumentsAreBadOutputAndNeverExecuted() {
        for (String call : List.of("{\"name\":\"get_transactions\",\"args\":{}}",
                "{\"name\":\"get_monthly_summary\",\"args\":{\"month\":\"2026-12\",\"userId\":\"" + UUID.randomUUID() + "\"}}",
                "{\"name\":\"get_balance\",\"args\":{\"walletName\":42}}",
                "{\"name\":\"get_budget_status\",\"args\":{\"month\":\"12/2026\"}}",
                "{\"name\":\"propose_transaction\",\"args\":{\"amountMinor\":1}}")) {
            server.reset();
            server.expect(requestTo(TURN)).andRespond(withSuccess("{\"kind\":\"tool_calls\",\"toolCalls\":[" + call + "]}",
                    MediaType.APPLICATION_JSON));
            assertFails(() -> gateway.chat(user, "r", new ChatMessageRequest("hi", null, null)), 502, ErrorCode.AI_BAD_OUTPUT);
            server.verify();
        }
        verifyNoInteractions(dashboard, budgets);
    }

    @Test void moreThanThreeRoundsIsBadOutput() {
        when(dashboard.get(eq(user), any())).thenReturn(dashboard("2026-12"));
        server.expect(org.springframework.test.web.client.ExpectedCount.times(3), requestTo(TURN)).andRespond(withSuccess("""
                {"kind":"tool_calls","toolCalls":[{"name":"get_balance","args":{}}]}""", MediaType.APPLICATION_JSON));
        assertFails(() -> gateway.chat(user, "r", new ChatMessageRequest("hi", null, null)), 502, ErrorCode.AI_BAD_OUTPUT);
        server.verify();
    }

    @Test void chatIgnoresClientPendingDraftWhileFollowUpEditIsOffAndReResolvesForReview() {
        UUID foreignWallet = UUID.randomUUID();
        var pending = new TransactionDraft("EXPENSE", 45_000L, "VND", null, null, Instant.parse("2020-01-01T00:00:00Z"),
                foreignWallet, null, UUID.randomUUID(), new TransactionDraft.Hints("Ví người khác", null, null, null),
                List.of(), List.of(), "CHAT");
        server.expect(requestTo(TURN))
                .andExpect(jsonPath("$.pendingDraft").value(org.hamcrest.Matchers.nullValue()))
                .andRespond(withSuccess("""
                        {"kind":"draft","draft":{"type":"EXPENSE","amountMinor":45000,"currency":"VND",
                          "walletId":"%s","hints":{"wallet":"Tiền mặt","category":"Đồ uống","date":null},
                          "missingFields":[],"uncertainFields":[],"source":"CHAT"},
                         "answer":"Đã đổi sang ví Tiền mặt, 45.000 đ.","model":"mock/mock-1","promptVersion":"chat-v1"}"""
                        .formatted(foreignWallet), MediaType.APPLICATION_JSON));
        String conversation = UUID.randomUUID().toString();
        var response = gateway.chat(user, "r", new ChatMessageRequest("đổi sang tiền mặt", conversation, pending));
        assertThat(response.action()).isEqualTo("REVIEW_DRAFT");
        assertThat(response.conversationId()).isEqualTo(conversation);
        assertThat(response.draft().walletId()).isEqualTo(cash);
        assertThat(response.draft().categoryId()).isEqualTo(drinks);
        assertThat(response.draft().source()).isEqualTo("CHAT");
        assertThat(response.answer()).isEqualTo("Đã đổi sang ví Tiền mặt, 45.000 đ.");
        server.verify();
    }

    @Test void aiDisabledShortCircuitsBeforeQuotaAndData() {
        var disabled = new AiGatewayService(new AiServiceClient(AiTestSupport.properties(false), AiTestSupport.JSON),
                mock(ChatToolExecutor.class), limits, finance, wallets, categories, clock, usage);
        assertFails(() -> disabled.voice(user, "r", new VoiceExtractRequest("cà phê", null)), 503, ErrorCode.AI_UNAVAILABLE);
        assertFails(() -> disabled.receipt(user, "r", null), 503, ErrorCode.AI_UNAVAILABLE);
        assertFails(() -> disabled.chat(user, "r", new ChatMessageRequest("hi", null, null)), 503, ErrorCode.AI_UNAVAILABLE);
        verifyNoInteractions(limits);
        verify(wallets, never()).list(any(), any());
    }
}
