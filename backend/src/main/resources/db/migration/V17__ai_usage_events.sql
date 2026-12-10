CREATE TABLE fintrack.ai_usage_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    feature VARCHAR(16) NOT NULL
        CHECK (feature IN ('VOICE', 'OCR', 'CHAT')),

    outcome VARCHAR(16) NOT NULL
        CHECK (outcome IN ('SUCCESS', 'NO_RESULT', 'ERROR')),

    latency_ms BIGINT NOT NULL
        CHECK (latency_ms >= 0),

    created_at TIMESTAMPTZ NOT NULL
        DEFAULT statement_timestamp()
);

CREATE INDEX ix_ai_usage_events_created_at
    ON fintrack.ai_usage_events(created_at);