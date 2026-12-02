package com.example.fintrack.app.notification.system;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.core.session.SessionSnapshot;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Handles daily reminder alarms and device boot/package-update rescheduling.
 */
public class DailyReminderReceiver extends BroadcastReceiver {
    public static final String ACTION_DAILY_REMINDER = "com.example.fintrack.action.DAILY_REMINDER";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();

        SessionSnapshot session = FintrackApplication.container(context).sessionStore().current();
        if (!session.loggedIn) {
            DailyReminderScheduler.cancel(context);
            return;
        }

        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            DailyReminderScheduler.rescheduleIfEnabled(context);
            return;
        }

        if (ACTION_DAILY_REMINDER.equals(action)) {
            String today = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
            Map<String, Object> target = new HashMap<>();
            target.put("screen", "TRANSACTION_CREATE");
            target.put("localDate", today);

            SystemNotificationHelper.showNotification(
                    context,
                    "local-daily-" + today,
                    "DAILY_REMINDER",
                    context.getString(R.string.notif_daily_local_title),
                    context.getString(R.string.notif_daily_local_body),
                    target);

            DailyReminderScheduler.rescheduleIfEnabled(context);
        }
    }
}
