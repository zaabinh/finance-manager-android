package com.example.fintrack.app.notification.push;

import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.notification.util.NotificationTimeFormatter;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Data-only receiver. No Activity or network fetch is needed to display the generic alert. */
public final class PushReceiver {
    public static final class Message {
        public final String notificationId, type, accountBindingId;
        /** Taken from the validated local session, never from the payload. */
        public final String userId;
        private Message(Map<String, String> data, String userId) {
            notificationId = data.get("notificationId"); type = data.get("type");
            accountBindingId = data.get("accountBindingId"); this.userId = userId;
        }
    }
    private final Supplier<SessionSnapshot> session;
    private final Function<SessionSnapshot, String> binding;
    private final Predicate<Message> post;
    private final Consumer<Message> accepted;
    private final LongSupplier clock;

    public PushReceiver(Supplier<SessionSnapshot> session, Function<SessionSnapshot, String> binding, Predicate<Message> post) {
        this(session, binding, post, ignored -> { });
    }

    public PushReceiver(Supplier<SessionSnapshot> session, Function<SessionSnapshot, String> binding,
            Predicate<Message> post, Consumer<Message> accepted) {
        this(session, binding, post, accepted, System::currentTimeMillis);
    }

    public PushReceiver(Supplier<SessionSnapshot> session, Function<SessionSnapshot, String> binding,
            Predicate<Message> post, Consumer<Message> accepted, LongSupplier clock) {
        this.session = session; this.binding = binding; this.post = post; this.accepted = accepted; this.clock = clock;
    }

    public boolean receive(Map<String, String> data) {
        if (data == null || !"1".equals(data.get("version"))) return false;
        SessionSnapshot origin = session.get();
        if (origin == null || !origin.loggedIn) return false;
        Message message = new Message(data, origin.userId);
        try {
            if (!canonicalUuid(message.notificationId) || !canonicalUuid(message.accountBindingId)) return false;
            long expires = NotificationTimeFormatter.parseUtcMillis(data.get("expiresAt"));
            if (expires < 0 || expires <= clock.getAsLong()) return false;
        } catch (RuntimeException invalid) { return false; }
        if (!("BUDGET_WARNING".equals(message.type) || "BUDGET_EXCEEDED".equals(message.type)
                || "SYSTEM".equals(message.type))) return false;
        if (!message.accountBindingId.equals(binding.apply(origin))) return false;
        boolean posted = post.test(message);
        accepted.accept(message); // foreground inbox/badge still update when OS permission/channel blocks the tray
        return posted;
    }

    private static boolean canonicalUuid(String value) { return value != null && UUID.fromString(value).toString().equals(value); }
}
