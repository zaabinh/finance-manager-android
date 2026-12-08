ALTER TABLE fintrack.admin_notifications
ADD COLUMN idempotency_key UUID,
ADD COLUMN request_hash VARCHAR(64);

ALTER TABLE fintrack.admin_notifications
ADD CONSTRAINT ck_admin_notification_idempotency
CHECK (
    (idempotency_key IS NULL AND request_hash IS NULL)
    OR
    (
        idempotency_key IS NOT NULL
        AND request_hash IS NOT NULL
        AND request_hash ~ '^[0-9a-f]{64}$'
    )
);

ALTER TABLE fintrack.admin_notifications
ADD CONSTRAINT uq_admin_notification_idempotency
UNIQUE (sender_id, idempotency_key);