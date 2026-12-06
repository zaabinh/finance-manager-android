package com.example.fintrack.app.core.network;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.example.fintrack.app.core.error.AppError;

import org.junit.Test;

import okhttp3.MediaType;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.ResponseBody;

public class HttpErrorParserRetryAfterTest {
    private static retrofit2.Response<Object> rateLimited(String retryAfter) {
        okhttp3.Response.Builder raw = new okhttp3.Response.Builder().request(new Request.Builder().url("http://localhost/api/v1/ai/chat/messages").build())
                .protocol(Protocol.HTTP_1_1).code(429).message("Too Many Requests");
        if (retryAfter != null) raw.header("Retry-After", retryAfter);
        ResponseBody body = ResponseBody.create("{\"status\":429,\"errorCode\":\"AI_RATE_LIMITED\"}", MediaType.get("application/json"));
        return retrofit2.Response.error(body, raw.build());
    }

    @Test
    public void readsRetryAfterSecondsWithTheErrorCode() {
        AppError error = HttpErrorParser.parse(rateLimited("120"));
        assertEquals("AI_RATE_LIMITED", error.code);
        assertEquals(Long.valueOf(120), error.retryAfterSeconds);
    }

    @Test
    public void ignoresMissingOrHttpDateRetryAfter() {
        assertNull(HttpErrorParser.parse(rateLimited(null)).retryAfterSeconds);
        assertNull(HttpErrorParser.parse(rateLimited("Wed, 21 Oct 2026 07:28:00 GMT")).retryAfterSeconds);
    }
}
