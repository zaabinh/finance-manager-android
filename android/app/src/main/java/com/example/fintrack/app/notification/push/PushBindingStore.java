package com.example.fintrack.app.notification.push;

import android.content.Context;
import android.content.SharedPreferences;
import com.example.fintrack.app.core.session.SessionSnapshot;
import java.util.UUID;

/** Installation identity is local to this install and excluded from backup/device transfer. */
public final class PushBindingStore {
    private final SharedPreferences preferences;
    public PushBindingStore(Context context) {
        preferences = context.getSharedPreferences("fintrack_push_binding", Context.MODE_PRIVATE);
    }
    public synchronized String installationId() {
        String id = preferences.getString("installation", null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            if (!preferences.edit().putString("installation", id).commit()) throw new IllegalStateException("Push storage unavailable");
        }
        return id;
    }
    public synchronized String currentBinding(SessionSnapshot session) {
        if (session == null || !session.loggedIn || session.userId == null
                || !session.userId.equals(preferences.getString("user", null))
                || session.generation != preferences.getLong("generation", -1)) return null;
        return preferences.getString("binding", null);
    }
    public synchronized String bind(SessionSnapshot session) {
        if (!session.loggedIn || session.userId == null) { clear(); return null; }
        String binding = currentBinding(session);
        if (binding != null) return binding;
        binding = UUID.randomUUID().toString();
        if (!preferences.edit().putString("user", session.userId).putLong("generation", session.generation)
                .putString("binding", binding).commit()) throw new IllegalStateException("Push storage unavailable");
        return binding;
    }
    public synchronized void clear() {
        preferences.edit().remove("user").remove("generation").remove("binding").apply();
    }
}
