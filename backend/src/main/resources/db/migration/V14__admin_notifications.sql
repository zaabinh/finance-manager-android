
CREATE TABLE fintrack.admin_notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    sender_id UUID REFERENCES fintrack.users(id) ON DELETE SET NULL,
    title VARCHAR(300) NOT NULL,
    body VARCHAR(500) NOT NULL,
    target_type TEXT NOT NULL CHECK (target_type IN ('ALL', 'SPECIFIC')),
    recipient_count INTEGER NOT NULL CHECK (recipient_count > 0),
    sent_at TIMESTAMPTZ NOT NULL DEFAULT statement_timestamp(),
    deleted_at TIMESTAMPTZ,
    CONSTRAINT ck_admin_notifications_title CHECK (btrim(title) <> ''),
    CONSTRAINT ck_admin_notifications_body CHECK (btrim(body) <> '')
);

CREATE INDEX ix_admin_notifications_history
ON fintrack.admin_notifications(sent_at DESC, id DESC)
WHERE deleted_at IS NULL;

ALTER TABLE fintrack.notifications
DROP CONSTRAINT notifications_type_check;

ALTER TABLE fintrack.notifications
ADD CONSTRAINT notifications_type_check
CHECK (type IN ('DAILY_REMINDER', 'BUDGET_WARNING', 'BUDGET_EXCEEDED', 'SYSTEM'));

ALTER TABLE fintrack.notifications
ADD COLUMN admin_notification_id UUID
REFERENCES fintrack.admin_notifications(id);

CREATE INDEX ix_notifications_admin_notification
ON fintrack.notifications(admin_notification_id)
WHERE admin_notification_id IS NOT NULL;
