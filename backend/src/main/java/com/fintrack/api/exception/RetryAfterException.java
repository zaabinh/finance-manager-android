package com.fintrack.api.exception;

import org.springframework.http.HttpStatus;

/** 429 that also tells the client when to retry (Retry-After header, seconds). */
public class RetryAfterException extends AppException {
    private final long retryAfterSeconds;

    public RetryAfterException(ErrorCode errorCode, String message, long retryAfterSeconds) {
        super(HttpStatus.TOO_MANY_REQUESTS, errorCode, message);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() { return retryAfterSeconds; }
}
