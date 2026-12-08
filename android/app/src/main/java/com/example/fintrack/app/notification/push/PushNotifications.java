package com.example.fintrack.app.notification.push;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.fintrack.BuildConfig;
import com.example.fintrack.app.core.di.AppContainer;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.notification.system.NotificationTraySync;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import java.util.Map;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Application-owned transport; never depends on an Activity being alive. */
public final class PushNotifications {
    private final AppContainer container;
    private final PushBindingStore bindings;
    private final com.example.fintrack.app.core.session.SessionStore sessions;
    private final MutableLiveData<SessionSnapshot> changes = new MutableLiveData<>();
    private PushRegistration registration;
    private volatile boolean enabled;

    public PushNotifications(AppContainer container) {
        this.container = container;
        bindings = new PushBindingStore(container.appContext());
        sessions = container.sessionStore();
    }

    public void start() {
        if (BuildConfig.USE_MOCK || !BuildConfig.PUSH_ENABLED) return;
        try {
            FirebaseOptions options = new FirebaseOptions.Builder()
                    .setApplicationId(BuildConfig.FIREBASE_APP_ID).setApiKey(BuildConfig.FIREBASE_API_KEY)
                    .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID).setProjectId(BuildConfig.FIREBASE_PROJECT_ID).build();
            FirebaseApp.initializeApp(container.appContext(), options);
            FirebaseMessaging messaging = FirebaseMessaging.getInstance();
            registration = new PushRegistration(sessions, snapshot -> {
                synchronized (sessions) { return sessions.isCurrent(snapshot) ? bindings.bind(snapshot) : null; }
            },
                    callback -> messaging.getToken().addOnCompleteListener(task -> callback.accept(task.isSuccessful() ? task.getResult() : null)),
                    this::register);
            enabled = true;
            final long[] generation = {sessions.current().generation};
            sessions.addListener(snapshot -> {
                // Runs under the session monitor: a new login cannot leave an old account's tray visible.
                if (generation[0] != snapshot.generation) {
                    generation[0] = snapshot.generation;
                    com.example.fintrack.app.notification.system.SystemNotificationHelper.cancelAll(container.appContext());
                    com.example.fintrack.app.notification.system.DailyReminderScheduler.cancelAlarm(container.appContext());
                }
                container.executors().main().execute(() -> {
                    if (snapshot.generation == sessions.current().generation) refreshRegistration();
                });
            });
            messaging.setAutoInitEnabled(true);
            refreshRegistration();
        } catch (IllegalArgumentException | IllegalStateException unavailable) {
            // Missing/invalid flavor config or unavailable encrypted storage leaves the inbox usable.
            enabled = false;
        }
    }

    public LiveData<SessionSnapshot> changes() { return changes; }

    /** Called on profile/login changes and Activity resume, so transient network failures can retry. */
    public void refreshRegistration() {
        if (!enabled || registration == null) return;
        container.executors().io().execute(() -> {
            try {
                synchronized (sessions) {
                    if (!sessions.current().loggedIn) {
                        bindings.clear();
                        com.example.fintrack.app.notification.system.SystemNotificationHelper.cancelAll(container.appContext());
                        com.example.fintrack.app.notification.system.DailyReminderScheduler.cancelAlarm(container.appContext());
                        return;
                    }
                }
                registration.refresh(); // installation/binding commits run away from the UI thread
            } catch (IllegalStateException unavailable) {
                // Storage or SDK availability can recover at the next lifecycle event.
            }
        });
    }

    public void onNewToken(String token) {
        if (enabled && registration != null) container.executors().io().execute(() -> {
            try { registration.onToken(token); } catch (IllegalStateException unavailable) { }
        });
    }

    /** Best-effort, fire-and-forget; never blocks logout. Server-side refresh-family revocation is the backstop. */
    public void unbind(SessionSnapshot origin) {
        if (!enabled || origin == null || !origin.loggedIn) return;
        String binding = bindings.currentBinding(origin);
        if (binding == null) return;
        container.pushDeviceApi(origin).unregister(bindings.installationId(), binding).enqueue(new Callback<Void>() {
            @Override public void onResponse(Call<Void> call, Response<Void> response) { }
            @Override public void onFailure(Call<Void> call, Throwable error) { }
        });
    }

    public boolean receive(Map<String,String> data) {
        if (!enabled) return false;
        // Logout/account switch cannot occur between validation and posting an old account's alert.
        synchronized (sessions) {
            SessionSnapshot origin = sessions.current();
            PushReceiver receiver = new PushReceiver(sessions::current, bindings::currentBinding,
                    message -> NotificationTraySync.postPush(container.appContext(), message),
                    message -> container.executors().main().execute(() -> {
                        if (sessions.isCurrent(origin)) changes.setValue(origin);
                    }));
            return receiver.receive(data);
        }
    }

    private void register(SessionSnapshot origin, String binding, String token, java.util.function.Consumer<Boolean> result) {
        PushDeviceApi api = container.pushDeviceApi(origin);
        api.register(bindings.installationId(), new PushDeviceApi.Registration(token, origin.refreshToken, binding))
                .enqueue(new Callback<Void>() {
                    @Override public void onResponse(Call<Void> call, Response<Void> response) {
                        result.accept(response.code() == 204 && sessions.isCurrent(origin));
                    }
                    @Override public void onFailure(Call<Void> call, Throwable error) { result.accept(false); }
                });
    }
}
