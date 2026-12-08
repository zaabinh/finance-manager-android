CREATE TABLE fintrack.notification_devices (
 installation_id UUID PRIMARY KEY,
 user_id UUID NOT NULL REFERENCES fintrack.users(id) ON DELETE CASCADE,
 family_id UUID NOT NULL,
 family_started_at TIMESTAMPTZ NOT NULL,
 binding_id UUID NOT NULL,
 token TEXT NOT NULL CHECK(length(token) BETWEEN 1 AND 4096),
 token_hash CHAR(64) NOT NULL,
 enabled BOOLEAN NOT NULL DEFAULT true,
 revoked_at TIMESTAMPTZ,
 updated_at TIMESTAMPTZ NOT NULL DEFAULT statement_timestamp()
);
CREATE UNIQUE INDEX ix_notification_devices_token ON fintrack.notification_devices(token_hash) WHERE enabled;
CREATE INDEX ix_notification_devices_user ON fintrack.notification_devices(user_id) WHERE enabled;

CREATE TABLE fintrack.notification_push_outbox (
 delivery_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 user_id UUID NOT NULL,
 notification_id UUID NOT NULL,
 installation_id UUID NOT NULL REFERENCES fintrack.notification_devices(installation_id) ON DELETE CASCADE,
 binding_id UUID NOT NULL,
 state TEXT NOT NULL DEFAULT 'PENDING' CHECK(state IN ('PENDING','IN_FLIGHT','RETRY','SENT','CANCELLED','DEAD')),
 attempts INTEGER NOT NULL DEFAULT 0,
 next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT statement_timestamp(),
 expires_at TIMESTAMPTZ NOT NULL,
 claim_token UUID,
 lease_until TIMESTAMPTZ,
 sent_at TIMESTAMPTZ,
 reason TEXT,
 FOREIGN KEY(user_id,notification_id) REFERENCES fintrack.notifications(user_id,id) ON DELETE CASCADE,
 UNIQUE(notification_id,installation_id)
);
CREATE INDEX ix_notification_push_due ON fintrack.notification_push_outbox(next_attempt_at)
 WHERE state IN ('PENDING','RETRY','IN_FLIGHT');

-- Push scope is budget alerts only (admin SYSTEM and DAILY_REMINDER never push). The trigger runs in the inbox
-- insert transaction, so enqueue is atomic. Registering a device never replays historical inbox items.
CREATE FUNCTION fintrack.enqueue_notification_push() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
 INSERT INTO fintrack.notification_push_outbox(user_id,notification_id,installation_id,binding_id,expires_at)
 SELECT NEW.user_id,NEW.id,d.installation_id,d.binding_id,statement_timestamp()+interval '1 hour'
 FROM fintrack.notification_devices d
 WHERE d.user_id=NEW.user_id AND d.enabled AND d.updated_at>statement_timestamp()-interval '30 days' AND EXISTS (
   SELECT 1 FROM fintrack.refresh_sessions s WHERE s.user_id=d.user_id AND s.family_id=d.family_id
   AND s.revoked_at IS NULL AND s.expires_at>statement_timestamp())
 ON CONFLICT(notification_id,installation_id) DO NOTHING;
 RETURN NEW;
END $$;
CREATE TRIGGER notification_push_enqueue AFTER INSERT ON fintrack.notifications
 FOR EACH ROW WHEN (NEW.type IN ('BUDGET_WARNING','BUDGET_EXCEEDED')) EXECUTE FUNCTION fintrack.enqueue_notification_push();
