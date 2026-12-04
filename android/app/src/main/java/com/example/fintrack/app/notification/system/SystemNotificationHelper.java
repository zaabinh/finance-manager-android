package com.example.fintrack.app.notification.system;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.TaskStackBuilder;
import androidx.core.content.ContextCompat;

import com.example.fintrack.R;
import com.example.fintrack.app.home.ui.HomeDashboardActivity;
import com.example.fintrack.app.notification.ui.NotificationActivity;
import com.example.fintrack.app.notification.util.NotificationTargetNavigator;

import java.util.Map;

/**
 * Posts and cancels Android system tray notifications (status bar / lock screen)
 * with proper NotificationChannels (API 26+) and permission checks (API 33+).
 */
public final class SystemNotificationHelper {
    public static final String CHANNEL_DAILY_REMINDER = "fintrack_daily_reminder";
    public static final String CHANNEL_BUDGET_ALERTS = "fintrack_budget_alerts";

    private SystemNotificationHelper() { }

    public static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;

        NotificationChannel reminder = new NotificationChannel(
                CHANNEL_DAILY_REMINDER,
                context.getString(R.string.notif_channel_reminder_name),
                NotificationManager.IMPORTANCE_DEFAULT);
        reminder.setDescription(context.getString(R.string.notif_channel_reminder_desc));
        manager.createNotificationChannel(reminder);

        NotificationChannel alerts = new NotificationChannel(
                CHANNEL_BUDGET_ALERTS,
                context.getString(R.string.notif_channel_budget_name),
                NotificationManager.IMPORTANCE_HIGH);
        alerts.setDescription(context.getString(R.string.notif_channel_budget_desc));
        manager.createNotificationChannel(alerts);
    }

    public static boolean canPostNotifications(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    public static void showNotification(
            Context context,
            String notificationId,
            String type,
            String title,
            String body,
            Map<String, Object> target) {
        if (context == null || notificationId == null || !canPostNotifications(context)) return;
        ensureChannels(context);

        boolean isReminder = "DAILY_REMINDER".equals(type);
        String channelId = isReminder ? CHANNEL_DAILY_REMINDER : CHANNEL_BUDGET_ALERTS;
        int priority = isReminder ? NotificationCompat.PRIORITY_DEFAULT : NotificationCompat.PRIORITY_HIGH;

        PendingIntent contentIntent = buildPendingIntent(context, notificationId, target);
        String safeTitle = (title == null || title.trim().isEmpty())
                ? context.getString(R.string.notification_title)
                : title;

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle(safeTitle)
                .setPriority(priority)
                .setAutoCancel(true)
                .setContentIntent(contentIntent);

        if (body != null && !body.trim().isEmpty()) {
            builder.setContentText(body);
            builder.setStyle(new NotificationCompat.BigTextStyle().bigText(body));
        }

        try {
            NotificationManagerCompat.from(context).notify(stableId(notificationId), builder.build());
        } catch (SecurityException ignored) {
            // Permission may be revoked concurrently on Android 13+.
        }
    }

    public static void cancelNotification(Context context, String notificationId) {
        if (context == null || notificationId == null) return;
        NotificationManagerCompat.from(context).cancel(stableId(notificationId));
    }

    public static void cancelAll(Context context) {
        if (context == null) return;
        NotificationManagerCompat.from(context).cancelAll();
    }

    private static PendingIntent buildPendingIntent(Context context, String notificationId, Map<String, Object> target) {
        TaskStackBuilder stack = TaskStackBuilder.create(context);
        stack.addNextIntent(new Intent(context, HomeDashboardActivity.class));
        stack.addNextIntent(new Intent(context, NotificationActivity.class));

        Intent targetIntent = NotificationTargetNavigator.intentFor(context, target);
        if (targetIntent != null) {
            stack.addNextIntent(targetIntent);
        }

        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return stack.getPendingIntent(stableId(notificationId), flags);
    }

    static int stableId(String notificationId) {
        return notificationId.hashCode() & 0x7fffffff;
    }
}
