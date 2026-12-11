package com.example.fintrack.app.notification.system;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.TaskStackBuilder;
import androidx.core.content.ContextCompat;

import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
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
    public static final String CHANNEL_SYSTEM = "fintrack_system";
    private static final String PREFS_PERMISSION_PROMPT = "fintrack_notif_permission_prompt";
    private static final String KEY_ASKED_RUNTIME = "asked_runtime_permission";

    private SystemNotificationHelper() { }

    public static boolean shouldRequestPostNotifications(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false;
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED;
    }

    public static boolean shouldPromptOnDevice(Context context, String userId) {
        if (!shouldRequestPostNotifications(context) || userId == null) return false;
        String key = NotificationTraySync.accountKey(userId);
        if (key == null) return false;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_PERMISSION_PROMPT, Context.MODE_PRIVATE);
        return !prefs.getBoolean(key, false);
    }

    public static void markPromptedOnDevice(Context context, String userId) {
        if (context == null || userId == null) return;
        String key = NotificationTraySync.accountKey(userId);
        if (key == null) return;
        context.getSharedPreferences(PREFS_PERMISSION_PROMPT, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(key, true)
                .putBoolean(KEY_ASKED_RUNTIME, true)
                .apply();
    }

    public static boolean hasAskedRuntimePermission(Context context) {
        if (context == null) return false;
        return context.getSharedPreferences(PREFS_PERMISSION_PROMPT, Context.MODE_PRIVATE)
                .getBoolean(KEY_ASKED_RUNTIME, false);
    }

    public static void markRuntimePermissionAsked(Context context) {
        if (context == null) return;
        context.getSharedPreferences(PREFS_PERMISSION_PROMPT, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ASKED_RUNTIME, true)
                .apply();
    }

    public static void onPermissionGranted(Context context) {
        if (context == null) return;
        ensureChannels(context);
        DailyReminderScheduler.rescheduleIfEnabled(context);
        FintrackApplication.container(context).pushNotifications().refreshRegistration();
    }

    public static void openAppNotificationSettings(Context context) {
        if (context == null) return;
        Intent intent;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName());
        } else {
            intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.fromParts("package", context.getPackageName(), null));
        }
        if (!(context instanceof android.app.Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            context.startActivity(intent);
        } catch (RuntimeException ignored) {
            Intent fallback = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.fromParts("package", context.getPackageName(), null));
            if (!(context instanceof android.app.Activity)) {
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            context.startActivity(fallback);
        }
    }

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

        NotificationChannel system = new NotificationChannel(
                CHANNEL_SYSTEM,
                context.getString(R.string.notif_channel_system_name),
                NotificationManager.IMPORTANCE_HIGH);
        system.setDescription(context.getString(R.string.notif_channel_system_desc));
        manager.createNotificationChannel(system);
    }

    public static boolean canPostNotifications(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    public static boolean showNotification(
            Context context,
            String notificationId,
            String type,
            String title,
            String body,
            Map<String, Object> target) {
        return showNotification(context, notificationId, type, title, body, target, false);
    }

    /** {@code push}: generic private alert whose tap opens the inbox with only the id (authenticated lookup there). */
    public static boolean showNotification(
            Context context,
            String notificationId,
            String type,
            String title,
            String body,
            Map<String, Object> target,
            boolean push) {
        if (context == null || notificationId == null || !canPostNotifications(context)) return false;
        ensureChannels(context);

        boolean isReminder = "DAILY_REMINDER".equals(type);
        String channelId = isReminder ? CHANNEL_DAILY_REMINDER
                : "SYSTEM".equals(type) ? CHANNEL_SYSTEM : CHANNEL_BUDGET_ALERTS;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            NotificationChannel channel = manager == null ? null : manager.getNotificationChannel(channelId);
            if (channel == null || channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return false;
        }
        int priority = isReminder ? NotificationCompat.PRIORITY_DEFAULT : NotificationCompat.PRIORITY_HIGH;

        PendingIntent contentIntent = buildPendingIntent(context, notificationId, target, push);
        String safeTitle = (title == null || title.trim().isEmpty())
                ? context.getString(R.string.notification_title)
                : title;

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle(safeTitle)
                .setPriority(priority)
                .setAutoCancel(true)
                .setContentIntent(contentIntent);
        if (push) {
            builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(
                    new NotificationCompat.Builder(context, channelId).setSmallIcon(R.drawable.ic_bell)
                            .setContentTitle(safeTitle).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).build());
        }

        if (body != null && !body.trim().isEmpty()) {
            builder.setContentText(body);
            builder.setStyle(new NotificationCompat.BigTextStyle().bigText(body));
        }

        try {
            NotificationManagerCompat.from(context).notify(stableId(notificationId), builder.build());
            return true;
        } catch (SecurityException ignored) {
            // Permission may be revoked concurrently on Android 13+.
        }
        return false;
    }

    public static void cancelNotification(Context context, String notificationId) {
        if (context == null || notificationId == null) return;
        NotificationManagerCompat.from(context).cancel(stableId(notificationId));
    }

    public static void cancelAll(Context context) {
        if (context == null) return;
        NotificationManagerCompat.from(context).cancelAll();
    }

    private static PendingIntent buildPendingIntent(Context context, String notificationId, Map<String, Object> target, boolean push) {
        TaskStackBuilder stack = TaskStackBuilder.create(context);
        stack.addNextIntent(new Intent(context, HomeDashboardActivity.class));
        Intent inbox = new Intent(context, NotificationActivity.class);
        if (push) inbox.putExtra(NotificationActivity.EXTRA_PUSH_NOTIFICATION_ID, notificationId);
        stack.addNextIntent(inbox);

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
