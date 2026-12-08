package com.fintrack.api.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** AI Gateway settings; disabled or incomplete settings make every AI endpoint answer 503 AI_UNAVAILABLE. */
@ConfigurationProperties("app.ai")
public record AiProperties(
        @DefaultValue("false") boolean enabled,
        String serviceUrl,
        String internalToken,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("20s") Duration readTimeout,
        @DefaultValue("40s") Duration receiptReadTimeout) {
    public AiProperties {
        if (connectTimeout == null) connectTimeout = Duration.ofSeconds(2);
        if (readTimeout == null) readTimeout = Duration.ofSeconds(20);
        if (receiptReadTimeout == null) receiptReadTimeout = Duration.ofSeconds(40);
    }

    /** AI_CONTRACT §6: the shared secret must be at least 32 bytes. */
    public boolean usable() {
        return enabled && serviceUrl != null && !serviceUrl.isBlank()
                && internalToken != null && internalToken.getBytes(java.nio.charset.StandardCharsets.UTF_8).length >= 32;
    }
}
