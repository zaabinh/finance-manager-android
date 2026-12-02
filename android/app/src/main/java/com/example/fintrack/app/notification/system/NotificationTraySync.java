package com.example.fintrack.app.notification.system;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.fintrack.app.notification.model.NotificationItem;
import com.example.fintrack.app.notification.remote.NotificationDto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Surfaces newly arrived unread server notifications to the Android system tray once per account,
 * avoiding duplicate alerts across refreshes.
 */
public final class NotificationTraySync {
    private static final String PREFS = "fintrack_tray_seen";
    private static final int MAX_BURST = 3;

    public interface SeenStore {
        Set<String> seenIds(String accountKey);
        void saveSeenIds(String accountKey, Set<String> ids);
    }

    private NotificationTraySync() { }

    public static void syncUnread(Context context, String userId, List<NotificationDto> items) {
        if (context == null || items == null || items.isEmpty()) return;
        if (!SystemNotificationHelper.canPostNotifications(context)) return;

        SeenStore store = preferences(context);
        String key = accountKey(userId);
        if (key == null) return;

        Set<String> seen = new HashSet<>(store.seenIds(key));
        int posted = 0;
        boolean changed = false;

        for (NotificationDto dto : items) {
            if (dto == null || dto.notificationId == null) continue;
            if (dto.readAt != null) {
                SystemNotificationHelper.cancelNotification(context, dto.notificationId);
                if (seen.add(dto.notificationId)) changed = true;
                continue;
            }
            if (seen.add(dto.notificationId)) {
                changed = true;
                if (posted < MAX_BURST) {
                    SystemNotificationHelper.showNotification(
                            context,
                            dto.notificationId,
                            dto.type,
                            dto.title,
                            dto.body,
                            dto.target);
                    posted++;
                }
            }
        }

        if (changed) {
            store.saveSeenIds(key, seen);
        }
    }

    public static void syncDemoUnread(Context context, String userId, List<NotificationItem> items) {
        if (context == null || items == null || items.isEmpty()) return;
        java.util.ArrayList<NotificationDto> mapped = new java.util.ArrayList<>(items.size());
        for (NotificationItem item : items) {
            if (item == null) continue;
            NotificationDto dto = new NotificationDto();
            dto.notificationId = item.getId();
            dto.type = item.getType();
            dto.title = item.getTitle();
            dto.body = item.getBody();
            dto.readAt = item.isRead() ? "read" : null;
            dto.target = item.getTarget();
            mapped.add(dto);
        }
        syncUnread(context, userId, mapped);
    }

    static String accountKey(String userId) {
        if (userId == null || userId.trim().isEmpty()) return null;
        try {
            StringBuilder hex = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(userId.getBytes(StandardCharsets.UTF_8))) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16))
                        .append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static SeenStore preferences(Context context) {
        return new SeenStore() {
            private SharedPreferences prefs() {
                return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            }

            @Override
            public Set<String> seenIds(String accountKey) {
                return new HashSet<>(prefs().getStringSet(accountKey, Collections.emptySet()));
            }

            @Override
            public void saveSeenIds(String accountKey, Set<String> ids) {
                prefs().edit().putStringSet(accountKey, new HashSet<>(ids)).apply();
            }
        };
    }
}
