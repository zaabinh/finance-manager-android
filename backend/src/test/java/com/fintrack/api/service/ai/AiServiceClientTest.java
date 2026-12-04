package com.fintrack.api.service.ai;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import com.fintrack.api.config.AiProperties;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;
import com.fintrack.api.service.ai.AiServiceClient.Context;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

class AiServiceClientTest {
    static final Context CONTEXT = new Context("2026-12-04T10:30:45+07:00", "Asia/Ho_Chi_Minh", "vi-VN",
            List.of(new Context.Ref("Tiền mặt", "CASH")), List.of());
    static final String VOICE_OK = """
            {"draft":null,"warnings":["NOT_A_TRANSACTION"],"model":"mock/mock-1","promptVersion":"voice-v1"}""";

    static void assertFails(Runnable call, int status, ErrorCode code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(AppException.class, error -> {
            assertThat(error.getStatus().value()).isEqualTo(status);
            assertThat(error.getErrorCode()).isEqualTo(code);
        });
    }

    @Test void sendsInternalTokenRequestIdAndContextWithoutIds() {
        var ai = AiTestSupport.wired();
        ai.server().expect(requestTo(AiTestSupport.URL + "/internal/v1/voice/extract")).andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Token", AiTestSupport.TOKEN)).andExpect(header("X-Request-Id", "req-1"))
                .andExpect(jsonPath("$.transcript").value("cà phê 45k"))
                .andExpect(jsonPath("$.alternatives").isEmpty())
                .andExpect(jsonPath("$.context.referenceTime").value("2026-12-04T10:30:45+07:00"))
                .andExpect(jsonPath("$.context.wallets[0].name").value("Tiền mặt"))
                .andExpect(jsonPath("$.context.wallets[0].id").doesNotExist())
                .andRespond(withSuccess(VOICE_OK, MediaType.APPLICATION_JSON));
        var response = ai.client().voice("req-1", "cà phê 45k", List.of(), CONTEXT);
        assertThat(response.warnings()).containsExactly("NOT_A_TRANSACTION");
        assertThat(response.model()).isEqualTo("mock/mock-1");
        ai.server().verify();
    }

    @Test void forwardsReceiptAsMultipartImageAndJsonContext() throws Exception {
        var ai = AiTestSupport.wired();
        byte[] jpeg = ReceiptImageValidatorTest.encode("jpg", 40, 20);
        ai.server().expect(requestTo(AiTestSupport.URL + "/internal/v1/receipts/extract"))
                .andExpect(header("X-Internal-Token", AiTestSupport.TOKEN))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(content().string(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("name=\"image\"; filename=\"receipt.jpg\""),
                        org.hamcrest.Matchers.containsString("Content-Type: image/jpeg"),
                        org.hamcrest.Matchers.containsString("name=\"context\""),
                        org.hamcrest.Matchers.containsString("\"timeZone\":\"Asia/Ho_Chi_Minh\""))))
                .andRespond(withSuccess("""
                        {"receipt":{"documentType":"RECEIPT","paymentStatus":"PAID","totalMinor":200000},
                         "draft":null,"warnings":[],"model":"mock/mock-1","promptVersion":"receipt-v1"}""", MediaType.APPLICATION_JSON));
        var response = ai.client().receipt("req-2", ReceiptImageValidator.validate(jpeg), CONTEXT);
        assertThat(response.receipt().totalMinor()).isEqualTo(200_000L);
        ai.server().verify();
    }

    @Test void mapsAiServiceErrorsPerInternalContract() {
        record Case(HttpStatus status, int expected, ErrorCode code) {}
        for (var c : List.of(new Case(HttpStatus.BAD_GATEWAY, 502, ErrorCode.AI_BAD_OUTPUT),
                new Case(HttpStatus.GATEWAY_TIMEOUT, 504, ErrorCode.AI_TIMEOUT),
                new Case(HttpStatus.SERVICE_UNAVAILABLE, 503, ErrorCode.AI_UNAVAILABLE),
                new Case(HttpStatus.UNAUTHORIZED, 503, ErrorCode.AI_UNAVAILABLE),
                new Case(HttpStatus.UNPROCESSABLE_ENTITY, 503, ErrorCode.AI_UNAVAILABLE),
                new Case(HttpStatus.PAYLOAD_TOO_LARGE, 503, ErrorCode.AI_UNAVAILABLE),
                new Case(HttpStatus.INTERNAL_SERVER_ERROR, 503, ErrorCode.AI_UNAVAILABLE))) {
            var ai = AiTestSupport.wired();
            ai.server().expect(requestTo(AiTestSupport.URL + "/internal/v1/voice/extract"))
                    .andRespond(withStatus(c.status()).contentType(MediaType.APPLICATION_JSON).body("{\"error\":\"X\",\"message\":\"m\"}"));
            assertFails(() -> ai.client().voice("r", "t", List.of(), CONTEXT), c.expected(), c.code());
            ai.server().verify();
        }
    }

    @Test void mapsTimeoutsConnectFailuresAndUnreadableBodies() {
        var ai = AiTestSupport.wired();
        ai.server().expect(requestTo(AiTestSupport.URL + "/internal/v1/voice/extract")).andRespond(withException(new SocketTimeoutException("read")));
        ai.server().expect(requestTo(AiTestSupport.URL + "/internal/v1/voice/extract")).andRespond(withException(new HttpTimeoutException("request timed out")));
        ai.server().expect(requestTo(AiTestSupport.URL + "/internal/v1/voice/extract")).andRespond(withException(new ConnectException("refused")));
        ai.server().expect(requestTo(AiTestSupport.URL + "/internal/v1/voice/extract")).andRespond(withSuccess("not json", MediaType.APPLICATION_JSON));
        ai.server().expect(requestTo(AiTestSupport.URL + "/internal/v1/chat/turn"))
                .andRespond(withSuccess("{\"kind\":\"tool_calls\",\"toolCalls\":[{\"name\":\"get_balance\",\"args\":\"userId=1\"}]}", MediaType.APPLICATION_JSON));
        assertFails(() -> ai.client().voice("r", "t", List.of(), CONTEXT), 504, ErrorCode.AI_TIMEOUT);
        assertFails(() -> ai.client().voice("r", "t", List.of(), CONTEXT), 504, ErrorCode.AI_TIMEOUT);
        assertFails(() -> ai.client().voice("r", "t", List.of(), CONTEXT), 503, ErrorCode.AI_UNAVAILABLE);
        assertFails(() -> ai.client().voice("r", "t", List.of(), CONTEXT), 502, ErrorCode.AI_BAD_OUTPUT);
        assertFails(() -> ai.client().chatTurn("r", "m", null, CONTEXT, List.of()), 502, ErrorCode.AI_BAD_OUTPUT);
        ai.server().verify();
    }

    @Test void circuitOpensAfterFiveConsecutiveFailuresWithoutCallingAiService() {
        var ai = AiTestSupport.wired();
        ai.server().expect(times(5), requestTo(AiTestSupport.URL + "/internal/v1/voice/extract")).andRespond(withServiceUnavailable());
        for (int i = 0; i < 5; i++) assertFails(() -> ai.client().voice("r", "t", List.of(), CONTEXT), 503, ErrorCode.AI_UNAVAILABLE);
        assertFails(() -> ai.client().voice("r", "t", List.of(), CONTEXT), 503, ErrorCode.AI_UNAVAILABLE); // short-circuited
        ai.server().verify();
    }

    @Test void successResetsTheFailureCount() {
        var ai = AiTestSupport.wired();
        ai.server().expect(times(4), requestTo(AiTestSupport.URL + "/internal/v1/voice/extract")).andRespond(withServiceUnavailable());
        ai.server().expect(requestTo(AiTestSupport.URL + "/internal/v1/voice/extract")).andRespond(withSuccess(VOICE_OK, MediaType.APPLICATION_JSON));
        ai.server().expect(times(4), requestTo(AiTestSupport.URL + "/internal/v1/voice/extract")).andRespond(withServiceUnavailable());
        ai.server().expect(requestTo(AiTestSupport.URL + "/internal/v1/voice/extract")).andRespond(withSuccess(VOICE_OK, MediaType.APPLICATION_JSON));
        for (int i = 0; i < 4; i++) assertFails(() -> ai.client().voice("r", "t", List.of(), CONTEXT), 503, ErrorCode.AI_UNAVAILABLE);
        ai.client().voice("r", "t", List.of(), CONTEXT);
        for (int i = 0; i < 4; i++) assertFails(() -> ai.client().voice("r", "t", List.of(), CONTEXT), 503, ErrorCode.AI_UNAVAILABLE);
        assertThatCode(() -> ai.client().voice("r", "t", List.of(), CONTEXT)).doesNotThrowAnyException();
        ai.server().verify();
    }

    @Test void disabledOrMisconfiguredAiNeverCallsTheNetwork() {
        for (var properties : List.of(AiTestSupport.properties(false),
                new AiProperties(true, "", AiTestSupport.TOKEN, null, null, null),
                new AiProperties(true, AiTestSupport.URL, "short-token", null, null, null))) {
            var client = new AiServiceClient(properties, AiTestSupport.JSON);
            assertFails(client::requireAvailable, 503, ErrorCode.AI_UNAVAILABLE);
            assertFails(() -> client.voice("r", "t", List.of(), CONTEXT), 503, ErrorCode.AI_UNAVAILABLE);
        }
        assertThatCode(() -> new AiServiceClient(AiTestSupport.properties(true), AiTestSupport.JSON).requireAvailable())
                .doesNotThrowAnyException();
    }

    @Test void bindsAppAiPropertiesAndStartsWithoutAiEnv() {
        var runner = new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withBean(com.fasterxml.jackson.databind.ObjectMapper.class, () -> AiTestSupport.JSON)
                .withUserConfiguration(AiServiceClient.class);
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(AiProperties.class).enabled()).isFalse();
            assertFails(context.getBean(AiServiceClient.class)::requireAvailable, 503, ErrorCode.AI_UNAVAILABLE);
        });
        runner.withPropertyValues("app.ai.enabled=true", "app.ai.service-url=" + AiTestSupport.URL,
                "app.ai.internal-token=" + AiTestSupport.TOKEN, "app.ai.receipt-read-timeout=40s").run(context -> {
            var properties = context.getBean(AiProperties.class);
            assertThat(properties.usable()).isTrue();
            assertThat(properties.readTimeout()).isEqualTo(java.time.Duration.ofSeconds(20));
            assertThat(properties.receiptReadTimeout()).isEqualTo(java.time.Duration.ofSeconds(40));
            assertThatCode(context.getBean(AiServiceClient.class)::requireAvailable).doesNotThrowAnyException();
        });
    }
}
