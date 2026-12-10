package com.example.fintrack.app.notification.system;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.fintrack.app.notification.model.NotificationItem;
import com.example.fintrack.app.notification.remote.NotificationDto;
import com.example.fintrack.app.notification.util.NotificationTimeFormatter;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.function.Predicate;
import java.util.function.BooleanSupplier;
import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.core.session.SessionStore;
import com.example.fintrack.app.notification.push.PushReceiver;

/**
 * Surfaces newly arrived unread server notifications to the Android system tray once per account,
 * avoiding duplicate alerts across refreshes.
 */
public final class NotificationTraySync {
    private static final String PREFS = "fintrack_tray_seen";
    private static final String ORDERED_PREFIX = "ordered_";
    private static final int MAX_BURST = 3;
    static final int MAX_SEEN_IDS = 200;
    private static final Gson GSON = new Gson();
    private static final Type LIST_TYPE = new TypeToken<ArrayList<String>>() { }.getType();

    public interface SeenStore {
        Set<String> seenIds(String accountKey);
        void saveSeenIds(String accountKey, Set<String> ids);
    }

    private NotificationTraySync() { }

    public static void syncUnread(Context context, String userId, List<NotificationDto> items) {
        syncUnread(context, userId, items, null);
    }

    public static void syncUnread(Context context, String userId, List<NotificationDto> items, String timeZoneId) {
        if (context == null || items == null || items.isEmpty()) return;
        if (!SystemNotificationHelper.canPostNotifications(context)) return;

        SessionStore sessions = FintrackApplication.container(context).sessionStore();
        synchronized (sessions) {
            if (!sessions.current().loggedIn || !java.util.Objects.equals(userId, sessions.current().userId)) return;
            syncUnreadWithStore(
                context,
                userId,
                items,
                timeZoneId,
                preferences(context),
                localDate -> DailyReminderScheduler.wasLocalReminderPostedForDate(context, userId, localDate));
        }
    }

    /** Shared lock and seen store make push delivery and inbox refresh one notification, in either order. */
    public static synchronized boolean postPush(Context context, PushReceiver.Message message) {
        boolean system = "SYSTEM".equals(message.type);
        boolean exceeded = "BUDGET_EXCEEDED".equals(message.type);
        return postOnce(message.userId, message.notificationId, preferences(context),
                () -> SystemNotificationHelper.showNotification(context, message.notificationId, message.type,
                        context.getString(system ? R.string.notif_push_system_title : R.string.notif_push_budget_title),
                        context.getString(system ? R.string.notif_push_system_body
                                : exceeded ? R.string.notif_push_budget_exceeded_body : R.string.notif_push_budget_warning_body),
                        null, true));
    }

    static synchronized boolean postOnce(String userId, String notificationId, SeenStore store, BooleanSupplier post) {
        String key = accountKey(userId);
        if (key == null || notificationId == null || store.seenIds(key).contains(notificationId) || !post.getAsBoolean()) return false;
        markSeen(userId, notificationId, store);
        return true;
    }

    private static void markSeen(String userId, String notificationId, SeenStore store) {
        String key = accountKey(userId);
        LinkedHashSet<String> ids = new LinkedHashSet<>(store.seenIds(key));
        ids.add(notificationId);
        store.saveSeenIds(key, trimToMax(ids, MAX_SEEN_IDS));
    }

    static synchronized void syncUnreadWithStore(
            Context context,
            String userId,
            List<NotificationDto> items,
            String timeZoneId,
            SeenStore store) {
        syncUnreadWithStore(context, userId, items, timeZoneId, store, null);
    }

    static synchronized void syncUnreadWithStore(
            Context context,
            String userId,
            List<NotificationDto> items,
            String timeZoneId,
            SeenStore store,
            Predicate<String> localReminderPostedForDate) {
        syncUnreadWithStore(context, userId, items, timeZoneId, store, localReminderPostedForDate,
                dto -> context == null || SystemNotificationHelper.showNotification(context, dto.notificationId,
                        dto.type, dto.title, dto.body, dto.target));
    }

    static synchronized void syncUnreadWithStore(Context context, String userId, List<NotificationDto> items,
            String timeZoneId, SeenStore store, Predicate<String> localReminderPostedForDate, Predicate<NotificationDto> post) {
        if (items == null || items.isEmpty() || store == null) return;
        String key = accountKey(userId);
        if (key == null) return;

        LinkedHashSet<String> seen = new LinkedHashSet<>(store.seenIds(key));
        int posted = 0;
        boolean changed = false;

        for (NotificationDto dto : items) {
            if (dto == null || dto.notificationId == null) continue;

            boolean isDailyReminder = "DAILY_REMINDER".equals(dto.type);
            String reminderLocalDate = isDailyReminder ? extractLocalDate(dto, timeZoneId) : null;

            if (dto.readAt != null) {
                if (isDailyReminder && reminderLocalDate != null && context != null) {
                    DailyReminderScheduler.markServerReminderSynced(context, userId, reminderLocalDate, true);
                }
                if (context != null) {
                    SystemNotificationHelper.cancelNotification(context, dto.notificationId);
                }
                if (seen.add(dto.notificationId)) {
                    changed = true;
                }
                continue;
            }

            if (seen.contains(dto.notificationId)) {
                continue;
            }

            if (isDailyReminder && reminderLocalDate != null
                    && localReminderPostedForDate != null
                    && localReminderPostedForDate.test(reminderLocalDate)) {
                // Local reminder for the same day was already displayed: suppress server tray replay.
                if (context != null) {
                    DailyReminderScheduler.markServerReminderSynced(context, userId, reminderLocalDate, false);
                }
                if (seen.add(dto.notificationId)) {
                    changed = true;
                }
                continue;
            }

            // Chỉ đánh dấu seen khi thực sự hiển thị; các thông báo vượt quá MAX_BURST giữ nguyên để hiển thị sau.
            if (posted < MAX_BURST && post.test(dto)) {
                if (context != null && isDailyReminder && reminderLocalDate != null) {
                    DailyReminderScheduler.markServerReminderSynced(context, userId, reminderLocalDate, true);
                }
                seen.add(dto.notificationId);
                changed = true;
                posted++;
            }
        }

        if (changed) {
            store.saveSeenIds(key, trimToMax(seen, MAX_SEEN_IDS));
        }
    }

    static LinkedHashSet<String> trimToMax(Set<String> ids, int max) {
        LinkedHashSet<String> ordered = new LinkedHashSet<>(ids);
        while (ordered.size() > max) {
            String oldest = ordered.iterator().next();
            ordered.remove(oldest);
        }
        return ordered;
    }

    private static String extractLocalDate(NotificationDto dto, String timeZoneId) {
        if (dto.target != null && dto.target.get("localDate") != null) {
            String targetDate = String.valueOf(dto.target.get("localDate")).trim();
            if (!targetDate.isEmpty()) return targetDate;
        }
        long created = NotificationTimeFormatter.parseUtcMillis(dto.createdAt);
        if (created < 0) return null;
        TimeZone zone = NotificationTimeFormatter.resolveTimeZone(timeZoneId);
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        sdf.setTimeZone(zone);
        return sdf.format(new Date(created));
    }

    public static void syncDemoUnread(Context context, String userId, List<NotificationItem> items) {
        if (context == null || items == null || items.isEmpty()) return;
        ArrayList<NotificationDto> mapped = new ArrayList<>(items.size());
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
                SharedPreferences prefs = prefs();
                String json = prefs.getString(ORDERED_PREFIX + accountKey, null);
                if (json != null) {
                    try {
                        List<String> list = GSON.fromJson(json, LIST_TYPE);
                        if (list != null) return new LinkedHashSet<>(list);
                    } catch (Exception ignored) { }
                }
                Set<String> legacy = prefs.getStringSet(accountKey, null);
                return legacy != null ? new LinkedHashSet<>(legacy) : new LinkedHashSet<>();
            }

            @Override
            public void saveSeenIds(String accountKey, Set<String> ids) {
                LinkedHashSet<String> trimmed = trimToMax(ids, MAX_SEEN_IDS);
                prefs().edit()
                        .putString(ORDERED_PREFIX + accountKey, GSON.toJson(new ArrayList<>(trimmed)))
                        .remove(accountKey)
                        .apply();
            }
        };
    }
}
