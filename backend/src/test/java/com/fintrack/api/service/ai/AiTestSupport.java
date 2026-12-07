package com.fintrack.api.service.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fintrack.api.config.AiProperties;
import java.time.Duration;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** One client wired to a MockRestServiceServer standing in for ai-service. */
final class AiTestSupport {
    static final String TOKEN = "t".repeat(32);
    static final String URL = "http://ai-service:8000";
    static final ObjectMapper JSON = Jackson2ObjectMapperBuilder.json().build();

    record Wired(AiServiceClient client, MockRestServiceServer server) {}

    static AiProperties properties(boolean enabled) {
        return new AiProperties(enabled, URL, TOKEN, Duration.ofSeconds(2), Duration.ofSeconds(20), Duration.ofSeconds(40));
    }

    static Wired wired() {
        var builder = RestClient.builder().baseUrl(URL);
        var server = MockRestServiceServer.bindTo(builder).build();
        return new Wired(new AiServiceClient(properties(true), builder.build(), builder.build(), JSON), server);
    }

    private AiTestSupport() {}
}
