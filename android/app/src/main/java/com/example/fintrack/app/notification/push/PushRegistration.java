package com.example.fintrack.app.notification.push;

import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.session.SessionStore;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;

/** Session-fenced registration, retried at the next lifecycle/profile/token event after failures. */
public final class PushRegistration {
    public interface TokenSource { void get(Consumer<String> result); }
    public interface Remote {
        void register(SessionSnapshot origin, String bindingId, String token, Consumer<Boolean> result);
    }
    private final SessionStore sessions;
    private final Function<SessionSnapshot,String> binding;
    private final TokenSource source;
    private final Remote remote;
    private final LongSupplier clock;
    private static final long RENEW_AFTER_MILLIS = 7L * 24 * 60 * 60 * 1000;
    private long registeredAt;
    private long generation = -1;
    private String latestToken, registeredToken, registeredRefreshToken, inFlightToken;
    private long tokenRequest;

    public PushRegistration(SessionStore sessions, Function<SessionSnapshot,String> binding, TokenSource source, Remote remote) {
        this(sessions, binding, source, remote, System::currentTimeMillis);
    }

    public PushRegistration(SessionStore sessions, Function<SessionSnapshot,String> binding, TokenSource source,
            Remote remote, LongSupplier clock) {
        this.sessions = sessions; this.binding = binding; this.source = source; this.remote = remote; this.clock = clock;
    }

    public synchronized void refresh() {
        SessionSnapshot origin = sessions.current();
        if (!usable(origin)) { reset(origin.generation); return; }
        if (generation != origin.generation) reset(origin.generation);
        String expectedBinding = binding.apply(origin);
        if (expectedBinding == null) return;
        final long request = ++tokenRequest;
        source.get(token -> {
            synchronized (PushRegistration.this) {
                if (request != tokenRequest || !sessions.isCurrent(origin) || !Objects.equals(expectedBinding, binding.apply(origin))) return;
                accept(origin, token);
            }
        });
    }

    public synchronized void onToken(String token) {
        tokenRequest++;
        SessionSnapshot origin = sessions.current();
        if (!usable(origin)) return;
        if (generation != origin.generation) reset(origin.generation);
        binding.apply(origin);
        accept(origin, token);
    }

    private void accept(SessionSnapshot origin, String token) {
        if (token == null || token.trim().isEmpty()) return;
        latestToken = token;
        register(origin);
    }

    private void register(SessionSnapshot origin) {
        long age = clock.getAsLong() - registeredAt;
        if (!sessions.isCurrent(origin) || inFlightToken != null || latestToken == null
                || (Objects.equals(registeredToken, latestToken) && Objects.equals(registeredRefreshToken, sessions.current().refreshToken)
                && age >= 0 && age < RENEW_AFTER_MILLIS)) return;
        final String sentToken = latestToken;
        final String sentBinding = binding.apply(origin);
        if (sentBinding == null) return;
        inFlightToken = sentToken;
        // Read current tokens of this generation, so a normal refresh does not send an obsolete refresh token.
        SessionSnapshot requestOrigin = sessions.current();
        if (requestOrigin.generation != origin.generation || !requestOrigin.loggedIn) {
            inFlightToken = null;
            return;
        }
        remote.register(requestOrigin, sentBinding, sentToken, success -> {
            synchronized (PushRegistration.this) {
                if (generation != origin.generation || !sessions.isCurrent(origin)
                        || !Objects.equals(sentBinding, binding.apply(origin))) return;
                inFlightToken = null;
                if (success) {
                    registeredToken = sentToken; registeredRefreshToken = requestOrigin.refreshToken;
                    registeredAt = clock.getAsLong();
                }
                if (!Objects.equals(latestToken, sentToken)) register(sessions.current());
            }
        });
    }

    private void reset(long nextGeneration) {
        generation = nextGeneration; latestToken = registeredToken = registeredRefreshToken = inFlightToken = null;
    }
    private static boolean usable(SessionSnapshot session) {
        return session.loggedIn && session.userId != null && session.refreshToken != null;
    }
}
