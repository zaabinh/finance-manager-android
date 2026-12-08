package com.example.fintrack.app.notification.push;

import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.session.SessionStore;
import com.example.fintrack.app.testing.FakeSessionStorage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.Test;
import static org.junit.Assert.*;

public class PushRegistrationTest {
    private final FakeSessionStorage storage = new FakeSessionStorage();
    private final SessionStore sessions = new SessionStore(storage);
    private final List<Consumer<String>> tokenRequests = new ArrayList<>();
    private final List<Attempt> attempts = new ArrayList<>();
    private final PushRegistration registration = new PushRegistration(sessions,
            origin -> "binding-" + origin.generation, tokenRequests::add,
            (origin, binding, token, done) -> attempts.add(new Attempt(origin, binding, token, done)));
    private static class Attempt {
        final SessionSnapshot origin; final String binding, token; final Consumer<Boolean> done;
        Attempt(SessionSnapshot origin, String binding, String token, Consumer<Boolean> done) {
            this.origin = origin; this.binding = binding; this.token = token; this.done = done;
        }
    }
    private SessionSnapshot login(String user, boolean remember) {
        SessionSnapshot login = sessions.login("access-" + user, "refresh-" + user, true, remember);
        sessions.updateProfile(login, user, null, user);
        return sessions.current();
    }

    @Test public void waitsForProfileThenRegistersWithOriginRefreshToken() {
        SessionSnapshot login = sessions.login("access", "refresh", true, true);
        registration.refresh();
        assertTrue(tokenRequests.isEmpty());
        sessions.updateProfile(login, "user-a", null, "A");
        registration.refresh(); tokenRequests.get(0).accept("device-token");
        assertEquals(1, attempts.size());
        assertEquals(login.generation, attempts.get(0).origin.generation);
        assertEquals("refresh", attempts.get(0).origin.refreshToken);
        attempts.get(0).done.accept(true);
        registration.refresh(); tokenRequests.get(1).accept("device-token");
        assertEquals(1, attempts.size());
    }

    @Test public void delayedTokenCannotRegisterUnderAnotherLogin() {
        login("user-a", true);
        registration.refresh();
        login("user-b", true);
        tokenRequests.get(0).accept("old-token");
        assertTrue(attempts.isEmpty());
        registration.refresh(); tokenRequests.get(1).accept("new-token");
        assertEquals("user-b", attempts.get(0).origin.userId);
        assertEquals("new-token", attempts.get(0).token);
    }

    @Test public void delayedSuccessCannotAcknowledgeSameUsersNewLogin() {
        SessionSnapshot first = login("user-a", true);
        registration.onToken("same-device-token");
        SessionSnapshot next = login("user-a", true);
        registration.onToken("same-device-token");
        attempts.get(0).done.accept(true);
        assertEquals(2, attempts.size());
        assertNotEquals(attempts.get(0).binding, attempts.get(1).binding);
        assertEquals(first.generation, attempts.get(0).origin.generation);
        assertEquals(next.generation, attempts.get(1).origin.generation);
        attempts.get(1).done.accept(false);
        registration.refresh(); tokenRequests.get(0).accept("same-device-token");
        assertEquals(3, attempts.size());
    }

    @Test public void newTokenDuringRequestRegistersAfterOldRequestAndOldFetchCannotOverwriteIt() {
        login("user-a", true);
        registration.refresh();
        registration.onToken("first-token");
        registration.onToken("rotated-token");
        tokenRequests.get(0).accept("stale-token");
        attempts.get(0).done.accept(true);
        assertEquals(2, attempts.size());
        assertEquals("rotated-token", attempts.get(1).token);
    }

    @Test public void networkFailureRetriesOnNextLifecycleEvent() {
        SessionSnapshot first = login("user-a", true);
        registration.onToken("device-token");
        attempts.get(0).done.accept(false);
        assertEquals(1, attempts.size()); // no unbounded immediate loop
        sessions.updateTokens(first, "access-rotated", "refresh-rotated");
        registration.refresh(); tokenRequests.get(0).accept("device-token");
        assertEquals(2, attempts.size());
        assertEquals("refresh-rotated", attempts.get(1).origin.refreshToken);
        assertEquals(attempts.get(0).binding, attempts.get(1).binding);
    }

    @Test public void refreshTokenChangeReregistersEvenWhenDeviceTokenIsUnchanged() {
        SessionSnapshot first = login("user-a", true);
        registration.onToken("device-token"); attempts.get(0).done.accept(true);
        sessions.updateTokens(first, "new-access", "new-family-or-rotated-refresh");
        registration.refresh(); tokenRequests.get(0).accept("device-token");
        assertEquals(2, attempts.size());
        assertEquals("new-family-or-rotated-refresh", attempts.get(1).origin.refreshToken);
        assertEquals(attempts.get(0).binding, attempts.get(1).binding);
    }

    @Test public void processRestartDoesNotResurrectNonRememberedLogin() {
        login("user-a", false);
        SessionStore restarted = new SessionStore(storage);
        PushRegistration restartedRegistration = new PushRegistration(restarted, ignored -> "binding",
                tokenRequests::add, (origin, binding, token, done) -> fail("Must not register a session ended on restart"));
        restartedRegistration.refresh();
        restartedRegistration.onToken("device-token");
        assertFalse(restarted.current().loggedIn);
        assertTrue(tokenRequests.isEmpty());
    }

    @Test public void unchangedTokenRenewsOnLifecycleAfterSevenDaysBeforeServerFreshnessExpires() {
        login("user-a", true);
        long[] clock = {1000};
        PushRegistration renewing = new PushRegistration(sessions, origin -> "binding-" + origin.generation,
                callback -> callback.accept("same-token"),
                (origin, binding, token, done) -> attempts.add(new Attempt(origin, binding, token, done)), () -> clock[0]);
        renewing.refresh(); attempts.get(0).done.accept(true);
        clock[0] += 7L * 24 * 60 * 60 * 1000 - 1;
        renewing.refresh(); assertEquals(1, attempts.size());
        clock[0]++;
        renewing.refresh(); assertEquals(2, attempts.size());
        assertEquals(attempts.get(0).binding, attempts.get(1).binding);
    }
}
