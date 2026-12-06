package com.fintrack.api;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fintrack.api.controller.AiController;
import com.fintrack.api.controller.DashboardController;
import com.fintrack.api.dto.response.ai.ChatMessageResponse;
import com.fintrack.api.dto.response.ai.VoiceExtractResponse;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;
import com.fintrack.api.exception.GlobalExceptionHandler;
import com.fintrack.api.exception.RetryAfterException;
import com.fintrack.api.security.AuthenticatedUser;
import com.fintrack.api.service.ai.AiGatewayService;
import com.fintrack.api.service.dashboard.DashboardService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** Routing, envelopes and headers of the AI endpoints; gateway logic is covered in service/ai tests. */
class AiControllerTest {
    final AiGatewayService gateway = mock(AiGatewayService.class);
    final DashboardService dashboard = mock(DashboardService.class);
    final UUID user = UUID.randomUUID();
    MockMvc mvc;

    @BeforeEach void setup() {
        var principal = mock(AuthenticatedUser.class);
        when(principal.id()).thenReturn(user);
        mvc = MockMvcBuilders.standaloneSetup(new AiController(gateway), new DashboardController(dashboard))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new HandlerMethodArgumentResolver() {
                    public boolean supportsParameter(MethodParameter p) { return p.getParameterType() == AuthenticatedUser.class; }
                    public Object resolveArgument(MethodParameter p, ModelAndViewContainer m, NativeWebRequest r, WebDataBinderFactory f) { return principal; }
                }).build();
    }

    @Test void voiceReturnsDirectDtoForThePrincipal() throws Exception {
        when(gateway.voice(eq(user), eq("abc-1"), any())).thenReturn(
                new VoiceExtractResponse(null, List.of("NOT_A_TRANSACTION"), "mock/mock-1", "voice-v1"));
        mvc.perform(post("/api/v1/ai/voice/extract").header("X-Request-Id", "abc-1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transcript\":\"xin chào\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("draft").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("warnings[0]").value("NOT_A_TRANSACTION")).andExpect(jsonPath("data").doesNotExist());
    }

    @Test void unsafeRequestIdsAreReplaced() throws Exception {
        when(gateway.voice(any(), any(), any())).thenReturn(new VoiceExtractResponse(null, List.of(), "m", "p"));
        mvc.perform(post("/api/v1/ai/voice/extract").header("X-Request-Id", "evil\nlog line").contentType(MediaType.APPLICATION_JSON)
                .content("{\"transcript\":\"x\"}")).andExpect(status().isOk());
        verify(gateway).voice(eq(user), argThat(id -> id.matches("[0-9a-f-]{36}")), any());
    }

    @Test void receiptAcceptsMultipartImagePart() throws Exception {
        var image = new MockMultipartFile("image", "r.jpg", "image/jpeg", new byte[]{1, 2, 3});
        mvc.perform(multipart("/api/v1/ai/receipts/extract").file(image)).andExpect(status().isOk());
        verify(gateway).receipt(eq(user), anyString(), argThat(file -> file != null && file.getSize() == 3));
        mvc.perform(post("/api/v1/ai/receipts/extract").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test void chatValidatesPendingDraftShape() throws Exception {
        when(gateway.chat(eq(user), anyString(), any())).thenReturn(
                new ChatMessageResponse(UUID.randomUUID().toString(), "ok", List.of(), null, null, "m", "chat-v1"));
        mvc.perform(post("/api/v1/ai/chat/messages").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hi\",\"conversationId\":null,\"pendingDraft\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("action").value(org.hamcrest.Matchers.nullValue()));
        mvc.perform(post("/api/v1/ai/chat/messages").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hi\",\"pendingDraft\":{\"payee\":\"" + "p".repeat(161) + "\"}}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("errorCode").value("VALIDATION_ERROR"));
        mvc.perform(post("/api/v1/ai/chat/messages").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hi\",\"pendingDraft\":{\"hints\":{\"date\":\"hôm qua\"}}}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("errorCode").value("VALIDATION_ERROR"));
        verify(gateway, times(1)).chat(any(), any(), any());
    }

    @Test void quotaErrorCarriesRetryAfter() throws Exception {
        when(gateway.chat(any(), any(), any())).thenThrow(new RetryAfterException(ErrorCode.AI_RATE_LIMITED, "slow down", 600));
        mvc.perform(post("/api/v1/ai/chat/messages").contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"hi\"}"))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "600"))
                .andExpect(jsonPath("errorCode").value("AI_RATE_LIMITED"))
                .andExpect(jsonPath("path").value("/api/v1/ai/chat/messages"));
    }

    @Test void aiDownDoesNotAffectCoreEndpoints() throws Exception {
        when(gateway.voice(any(), any(), any())).thenThrow(new AppException(HttpStatus.SERVICE_UNAVAILABLE,
                ErrorCode.AI_UNAVAILABLE, "down"));
        mvc.perform(post("/api/v1/ai/voice/extract").contentType(MediaType.APPLICATION_JSON).content("{\"transcript\":\"x\"}"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("errorCode").value("AI_UNAVAILABLE"))
                .andExpect(header().doesNotExist("Retry-After"));
        mvc.perform(get("/api/v1/dashboard")).andExpect(status().isOk());
        verify(dashboard).get(user, null);
    }
}
