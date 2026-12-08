package com.example.fintrack.app.notification.system;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.notification.util.NotificationTimeFormatter;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Schedules a local daily reminder alarm per account using {@link AlarmManager#setAndAllowWhileIdle}
 * so the user receives a status-bar reminder even when the app is closed.
 */
public final class DailyReminderScheduler {
    private static final String PREFS = "fintrack_daily_reminder_schedule";
    private static final String KEY_ENABLED = "_enabled";
    private static final String KEY_HOUR = "_hour";
    private static final String KEY_MINUTE = "_minute";
    private static final String KEY_TIMEZONE = "_timezone";
    private static final String KEY_LOCAL_POSTED_DATE = "_local_posted_date";
    private static final String KEY_SERVER_SYNCED_DATE = "_server_synced_date";
    private static final int REQUEST_CODE = 4201;

    private DailyReminderScheduler() { }

    public static void schedule(Context context, boolean enabled, int hour, int minute) {
        schedule(context, currentUserId(context), enabled, hour, minute, null);
    }

    public static void schedule(Context context, String userId, boolean enabled, int hour, int minute, String timeZoneId) {
        if (context == null) return;
        String scope = accountScope(userId);
        if (scope == null) {
            cancelAlarm(context);
            return;
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit()
                .putBoolean(scope + KEY_ENABLED, enabled)
                .putInt(scope + KEY_HOUR, hour)
                .putInt(scope + KEY_MINUTE, minute);
        if (timeZoneId != null && !timeZoneId.trim().isEmpty()) {
            editor.putString(scope + KEY_TIMEZONE, timeZoneId.trim());
        }
        editor.apply();

        if (!enabled) {
            cancelAlarm(context);
            return;
        }
        scheduleNext(context, userId, hour, minute, timeZoneId);
    }

    public static void rescheduleIfEnabled(Context context) {
        if (context == null) return;
        String userId = currentUserId(context);
        String scope = accountScope(userId);
        if (scope == null) {
            cancelAlarm(context);
            return;
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(scope + KEY_ENABLED, false)) {
            cancelAlarm(context);
            return;
        }
        int hour = prefs.getInt(scope + KEY_HOUR, 20);
        int minute = prefs.getInt(scope + KEY_MINUTE, 0);
        String tz = prefs.getString(scope + KEY_TIMEZONE, null);
        scheduleNext(context, userId, hour, minute, tz);
    }

    public static void cancel(Context context) {
        if (context == null) return;
        String scope = accountScope(currentUserId(context));
        if (scope != null) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(scope + KEY_ENABLED, false)
                    .apply();
        }
        cancelAlarm(context);
    }

    /** Cancels only the OS alarm (used on logout/session expiry without erasing the user's saved preference). */
    public static void cancelAlarm(Context context) {
        if (context == null) return;
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager != null) {
            alarmManager.cancel(pendingIntent(context, null));
        }
    }

    public static String localDateToday(Context context, String userId) {
        String tzId = timeZoneFor(context, userId);
        TimeZone zone = NotificationTimeFormatter.resolveTimeZone(tzId);
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        sdf.setTimeZone(zone);
        return sdf.format(new Date());
    }

    public static String timeZoneFor(Context context, String userId) {
        if (context == null) return TimeZone.getDefault().getID();
        String scope = accountScope(userId);
        if (scope == null) return TimeZone.getDefault().getID();
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(scope + KEY_TIMEZONE, TimeZone.getDefault().getID());
    }

    public static void markLocalReminderPosted(Context context, String userId, String localDate) {
        String scope = accountScope(userId);
        if (context == null || scope == null || localDate == null) return;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(scope + KEY_LOCAL_POSTED_DATE, localDate)
                .apply();
    }

    public static boolean wasLocalReminderPostedForDate(Context context, String userId, String localDate) {
        String scope = accountScope(userId);
        if (context == null || scope == null || localDate == null) return false;
        return localDate.equals(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(scope + KEY_LOCAL_POSTED_DATE, null));
    }

    public static boolean wasServerReminderSyncedForDate(Context context, String userId, String localDate) {
        String scope = accountScope(userId);
        if (context == null || scope == null || localDate == null) return false;
        return localDate.equals(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(scope + KEY_SERVER_SYNCED_DATE, null));
    }

    public static void markServerReminderSynced(Context context, String userId, String localDate) {
        markServerReminderSynced(context, userId, localDate, true);
    }

    public static void markServerReminderSynced(
            Context context, String userId, String localDate, boolean cancelLocalNotification) {
        String scope = accountScope(userId);
        if (context == null || scope == null || localDate == null) return;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(scope + KEY_SERVER_SYNCED_DATE, localDate)
                .apply();
        if (cancelLocalNotification) {
            // Cancel any local reminder already posted for the same day to avoid duplicate tray alerts.
            SystemNotificationHelper.cancelNotification(context, localReminderNotificationId(localDate));
        }
    }

    public static void updateTimeZone(Context context, String userId, String timeZoneId) {
        if (context == null || timeZoneId == null || timeZoneId.trim().isEmpty()) return;
        String scope = accountScope(userId);
        if (scope == null) return;
        String trimmed = timeZoneId.trim();
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String previous = prefs.getString(scope + KEY_TIMEZONE, null);
        if (trimmed.equals(previous)) return;
        prefs.edit().putString(scope + KEY_TIMEZONE, trimmed).apply();
        if (prefs.getBoolean(scope + KEY_ENABLED, false)) {
            int hour = prefs.getInt(scope + KEY_HOUR, 20);
            int minute = prefs.getInt(scope + KEY_MINUTE, 0);
            scheduleNext(context, userId, hour, minute, trimmed);
        }
    }

    public static void applySettings(
            Context context, String userId, boolean enabled, String dailyReminderTime, String timeZoneId) {
        int[] hm = parseHourMinute(dailyReminderTime);
        schedule(context, userId, enabled, hm[0], hm[1], timeZoneId);
    }

    public static int[] parseHourMinute(String time) {
        int hour = 20;
        int minute = 0;
        if (time != null && !time.trim().isEmpty()) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{1,2}):(\\d{2})").matcher(time.trim());
            if (m.find()) {
                try {
                    int h = Integer.parseInt(m.group(1));
                    int min = Integer.parseInt(m.group(2));
                    if (h >= 0 && h <= 23 && min >= 0 && min <= 59) {
                        hour = h;
                        minute = min;
                    }
                } catch (NumberFormatException ignored) { }
            }
        }
        return new int[]{hour, minute};
    }

    public static String localReminderNotificationId(String localDate) {
        return "local-daily-" + localDate;
    }

    public static long computeNextTriggerMillis(int hour, int minute, long nowMillis, TimeZone zone) {
        Calendar cal = Calendar.getInstance(zone != null ? zone : TimeZone.getDefault());
        cal.setTimeInMillis(nowMillis);
        cal.set(Calendar.HOUR_OF_DAY, Math.max(0, Math.min(23, hour)));
        cal.set(Calendar.MINUTE, Math.max(0, Math.min(59, minute)));
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() <= nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        return cal.getTimeInMillis();
    }

    private static void scheduleNext(Context context, String userId, int hour, int minute, String timeZoneId) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;
        TimeZone zone = NotificationTimeFormatter.resolveTimeZone(
                timeZoneId != null ? timeZoneId : timeZoneFor(context, userId));
        long triggerAt = computeNextTriggerMillis(hour, minute, System.currentTimeMillis(), zone);
        PendingIntent pi = pendingIntent(context, userId);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi);
        } else {
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pi);
        }
    }

    private static PendingIntent pendingIntent(Context context, String userId) {
        Intent intent = new Intent(context, DailyReminderReceiver.class);
        intent.setAction(DailyReminderReceiver.ACTION_DAILY_REMINDER);
        if (userId != null) {
            intent.putExtra(DailyReminderReceiver.EXTRA_USER_ID, userId);
        }
        return PendingIntent.getBroadcast(
                context,
                REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static String currentUserId(Context context) {
        try {
            SessionSnapshot session = FintrackApplication.container(context).sessionStore().current();
            return session.loggedIn ? session.userId : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String accountScope(String userId) {
        return NotificationTraySync.accountKey(userId);
    }
}
