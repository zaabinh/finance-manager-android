package com.fintrack.api.service.ai;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;
import com.fintrack.api.repository.AiUsageRepository;
import com.fintrack.api.service.ai.AiUsageService.Feature;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class AiUsageServiceTest {

    private final AiUsageRepository repository =
            mock(AiUsageRepository.class);

    private final AiUsageService service =
            new AiUsageService(repository);

    @Test
    void recordsSuccessfulVoiceRequest() {
        String result = service.track(
                Feature.VOICE,
                () -> "draft",
                response -> response != null
        );

        assertThat(result).isEqualTo("draft");

        verify(repository).record(
                eq("VOICE"),
                eq("SUCCESS"),
                longThat(value -> value >= 0)
        );

        verifyNoMoreInteractions(repository);
    }

    @Test
    void recordsReceiptWithoutDraftAsNoResult() {
        String result = service.track(
                Feature.OCR,
                () -> "no-draft",
                response -> false
        );

        assertThat(result).isEqualTo("no-draft");

        verify(repository).record(
                eq("OCR"),
                eq("NO_RESULT"),
                anyLong()
        );

        verifyNoMoreInteractions(repository);
    }

    @Test
    void recordsSuccessfulChatRequestOnce() {
        String result = service.track(
                Feature.CHAT,
                () -> "AI answer",
                response -> !response.isBlank()
        );

        assertThat(result).isEqualTo("AI answer");

        verify(repository, times(1)).record(
                eq("CHAT"),
                eq("SUCCESS"),
                anyLong()
        );

        verifyNoMoreInteractions(repository);
    }

    @Test
    void recordsServerErrorAndPreservesException() {
        var exception = new AppException(
                HttpStatus.SERVICE_UNAVAILABLE,
                ErrorCode.AI_UNAVAILABLE,
                "AI unavailable"
        );

        assertThatThrownBy(() -> service.track(
                Feature.CHAT,
                () -> { throw exception; },
                response -> true
        )).isSameAs(exception);

        verify(repository).record(
                eq("CHAT"),
                eq("ERROR"),
                anyLong()
        );
    }

    @Test
    void doesNotRecordInvalidRequests() {
        var exception = new AppException(
                HttpStatus.BAD_REQUEST,
                ErrorCode.VALIDATION_ERROR,
                "Invalid request"
        );

        assertThatThrownBy(() -> service.track(
                Feature.VOICE,
                () -> { throw exception; },
                response -> true
        )).isSameAs(exception);

        verifyNoInteractions(repository);
    }

    @Test
    void doesNotRecordRateLimitedRequests() {
        var exception = new AppException(
                HttpStatus.TOO_MANY_REQUESTS,
                ErrorCode.AI_RATE_LIMITED,
                "Rate limited"
        );

        assertThatThrownBy(() -> service.track(
                Feature.OCR,
                () -> { throw exception; },
                response -> true
        )).isSameAs(exception);

        verifyNoInteractions(repository);
    }

    @Test
    void recordsUnexpectedRuntimeException() {
        var exception =
                new IllegalStateException("Unexpected error");

        assertThatThrownBy(() -> service.track(
                Feature.VOICE,
                () -> { throw exception; },
                response -> true
        )).isSameAs(exception);

        verify(repository).record(
                eq("VOICE"),
                eq("ERROR"),
                anyLong()
        );
    }

    @Test
    void recordingFailureDoesNotChangeAiResponse() {
        doThrow(new IllegalStateException("Database unavailable"))
                .when(repository)
                .record(anyString(), anyString(), anyLong());

        String result = service.track(
                Feature.CHAT,
                () -> "AI answer",
                response -> true
        );

        assertThat(result).isEqualTo("AI answer");

        verify(repository).record(
                eq("CHAT"),
                eq("SUCCESS"),
                anyLong()
        );
    }

    @Test
    void recordingFailureDoesNotReplaceOriginalAiException() {
        doThrow(new IllegalStateException("Database unavailable"))
                .when(repository)
                .record(anyString(), anyString(), anyLong());

        var exception = new AppException(
                HttpStatus.GATEWAY_TIMEOUT,
                ErrorCode.AI_TIMEOUT,
                "AI timeout"
        );

        assertThatThrownBy(() -> service.track(
                Feature.OCR,
                () -> { throw exception; },
                response -> true
        )).isSameAs(exception);

        verify(repository).record(
                eq("OCR"),
                eq("ERROR"),
                anyLong()
        );
    }
}