package com.fintrack.api.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.context.annotation.Profile;

@Repository
@Profile("!test")
public class AiUsageRepository {

    private final JdbcTemplate jdbc;

    public AiUsageRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void record(
            String feature,
            String outcome,
            long latencyMs) {

        jdbc.update("""
            INSERT INTO fintrack.ai_usage_events
                (feature, outcome, latency_ms)
            VALUES (?, ?, ?)
            """,
            feature,
            outcome,
            latencyMs
        );
    }
}