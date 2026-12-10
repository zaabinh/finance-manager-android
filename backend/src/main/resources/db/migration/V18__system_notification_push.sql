-- Include new admin broadcasts in the existing atomic, per-device outbox. No historical replay.
DROP TRIGGER notification_push_enqueue ON fintrack.notifications;
CREATE TRIGGER notification_push_enqueue AFTER INSERT ON fintrack.notifications
 FOR EACH ROW WHEN (NEW.type IN ('BUDGET_WARNING','BUDGET_EXCEEDED','SYSTEM'))
 EXECUTE FUNCTION fintrack.enqueue_notification_push();
