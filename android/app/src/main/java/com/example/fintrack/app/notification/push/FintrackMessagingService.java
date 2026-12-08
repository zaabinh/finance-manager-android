package com.example.fintrack.app.notification.push;

import androidx.annotation.NonNull;
import com.example.fintrack.app.FintrackApplication;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

public final class FintrackMessagingService extends FirebaseMessagingService {
    @Override public void onMessageReceived(@NonNull RemoteMessage message) {
        // Notification payloads can be auto-displayed by Android before our account checks. Server sends data only.
        if (message.getNotification() != null) return;
        FintrackApplication.container(this).pushNotifications().receive(message.getData());
    }
    @Override public void onNewToken(@NonNull String token) {
        FintrackApplication.container(this).pushNotifications().onNewToken(token);
    }
}
