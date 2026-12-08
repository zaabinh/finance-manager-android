package com.example.fintrack.app.notification.system;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.core.session.SessionSnapshot;

import java.util.HashMap;
import java.util.Map;

/**
 * Handles daily reminder alarms and device boot/package-update rescheduling.
 */
public class DailyReminderReceiver extends BroadcastReceiver {
    public static final String ACTION_DAILY_REMINDER = "com.example.fintrack.action.DAILY_REMINDER";
    public static final String EXTRA_USER_ID = "user_id";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        synchronized (FintrackApplication.container(context).sessionStore()) {
            synchronized (NotificationTraySync.class) { receiveCurrent(context, intent); }
        }
    }

    private void receiveCurrent(Context context, Intent intent) {
        String action = intent.getAction();

        SessionSnapshot session = FintrackApplication.container(context).sessionStore().current();
        if (!session.loggedIn || session.userId == null || session.userId.trim().isEmpty()) {
            DailyReminderScheduler.cancelAlarm(context);
            SystemNotificationHelper.cancelAll(context);
            return;
        }

        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            DailyReminderScheduler.rescheduleIfEnabled(context);
            return;
        }

        if (ACTION_DAILY_REMINDER.equals(action)) {
            String scheduledUserId = intent.getStringExtra(EXTRA_USER_ID);
            if (scheduledUserId != null && !scheduledUserId.equals(session.userId)) {
                // Stale alarm from a previous account: re-align with the active session.
                DailyReminderScheduler.rescheduleIfEnabled(context);
                return;
            }

            String today = DailyReminderScheduler.localDateToday(context, session.userId);
            if (!DailyReminderScheduler.wasServerReminderSyncedForDate(context, session.userId, today)) {
                Map<String, Object> target = new HashMap<>();
                target.put("screen", "TRANSACTION_CREATE");
                target.put("localDate", today);

                boolean posted = SystemNotificationHelper.showNotification(
                        context,
                        DailyReminderScheduler.localReminderNotificationId(today),
                        "DAILY_REMINDER",
                        context.getString(R.string.notif_daily_local_title),
                        context.getString(R.string.notif_daily_local_body),
                        target);
                if (posted) DailyReminderScheduler.markLocalReminderPosted(context, session.userId, today);
            }

            DailyReminderScheduler.rescheduleIfEnabled(context);
        }
    }
}
