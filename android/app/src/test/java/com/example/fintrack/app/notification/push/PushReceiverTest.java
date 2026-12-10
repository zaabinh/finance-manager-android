package com.example.fintrack.app.notification.push;

import com.example.fintrack.app.core.session.SessionSnapshot;
import org.junit.Test;
import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.*;

/** Runs the same receiver seam as FirebaseMessagingService, without creating an Activity. */
public class PushReceiverTest {
    private static final String USER = "11111111-1111-4111-8111-111111111111";
    private static final String BINDING = "22222222-2222-4222-8222-222222222222";
    private static final String OTHER = "44444444-4444-4444-8444-444444444444";
    // 2026-12-07T04:00:00Z
    private static final long NOW = 1796616000000L;
    private final SessionSnapshot session = new SessionSnapshot(7, true, "access", "refresh", USER, null, null, true, true);
    private int posts, accepted;

    private Map<String, String> data() {
        Map<String, String> data = new HashMap<>();
        data.put("version", "1");
        data.put("notificationId", "33333333-3333-4333-8333-333333333333");
        data.put("type", "BUDGET_WARNING");
        data.put("accountBindingId", BINDING);
        data.put("expiresAt", "2026-12-08T04:00:00Z");
        return data;
    }

    private PushReceiver receiver(boolean postResult) {
        return new PushReceiver(() -> session, ignored -> BINDING, m -> { posts++; return postResult; },
                m -> accepted++, () -> NOW);
    }

    private void assertDropped(Map<String, String> data) {
        assertFalse(receiver(true).receive(data));
        assertEquals(0, posts);
        assertEquals(0, accepted);
    }

    @Test public void validBudgetMessagesPostOnceWithSessionUser() {
        assertTrue(receiver(true).receive(data()));
        Map<String, String> exceeded = data(); exceeded.put("type", "BUDGET_EXCEEDED");
        assertTrue(receiver(true).receive(exceeded));
        assertEquals(2, posts);
        assertEquals(2, accepted);
    }

    @Test public void wrongOrOldBindingAndLoggedOutSessionAreDropped() {
        Map<String, String> d = data(); d.put("accountBindingId", OTHER);
        assertDropped(d);
        PushReceiver loggedOut = new PushReceiver(() -> new SessionSnapshot(8, false, null, null, null, null, null, false, true),
                ignored -> BINDING, m -> { posts++; return true; }, m -> accepted++, () -> NOW);
        assertFalse(loggedOut.receive(data()));
        PushReceiver switched = new PushReceiver(() -> session, ignored -> null, m -> { posts++; return true; }, m -> accepted++, () -> NOW);
        assertFalse(switched.receive(data()));
        assertEquals(0, posts);
    }

    @Test public void malformedPayloadsAreDropped() {
        Map<String, String> d = data(); d.put("notificationId", "not-a-uuid"); assertDropped(d);
        d = data(); d.put("notificationId", "AAAAAAAA-AAAA-4AAA-8AAA-AAAAAAAAAAAA"); assertDropped(d);
        d = data(); d.put("accountBindingId", "x"); assertDropped(d);
        d = data(); d.put("version", "2"); assertDropped(d);
        d = data(); d.remove("version"); assertDropped(d);
        d = data(); d.put("type", "DAILY_REMINDER"); assertDropped(d);
        d = data(); d.put("type", "UNKNOWN"); assertDropped(d);
        d = data(); d.put("expiresAt", "tomorrow"); assertDropped(d);
        d = data(); d.remove("expiresAt"); assertDropped(d);
        d = data(); d.put("expiresAt", "2026-12-07T03:59:59Z"); assertDropped(d);
        assertFalse(receiver(true).receive(null));
    }

    @Test public void failedTrayPostStillRefreshesForegroundAndReturnsFalse() {
        assertFalse(receiver(false).receive(data()));
        assertEquals(1, posts);
        assertEquals(1, accepted);
    }

    @Test public void systemMessageUsesSessionUserAndRejectsStaleAccountOrExpiry() {
        Map<String, String> d = data(); d.put("type", "SYSTEM");
        PushReceiver systemReceiver = new PushReceiver(() -> session, ignored -> BINDING, m -> {
            assertEquals(USER, m.userId);
            assertEquals("SYSTEM", m.type);
            posts++;
            return true;
        }, m -> accepted++, () -> NOW);
        assertTrue(systemReceiver.receive(d));
        d.put("accountBindingId", OTHER);
        assertFalse(systemReceiver.receive(d));
        d.put("accountBindingId", BINDING);
        d.put("expiresAt", "2026-12-07T03:59:59Z");
        assertFalse(systemReceiver.receive(d));
        assertEquals(1, posts);
        assertEquals(1, accepted);
    }
}
