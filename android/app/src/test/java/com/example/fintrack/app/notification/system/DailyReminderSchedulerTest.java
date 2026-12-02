package com.example.fintrack.app.notification.system;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;
import java.util.TimeZone;

public class DailyReminderSchedulerTest {

    @Test
    public void schedulesSameDayWhenTargetTimeIsInFuture() {
        TimeZone zone = TimeZone.getTimeZone("Asia/Ho_Chi_Minh");
        Calendar now = Calendar.getInstance(zone);
        now.set(2026, Calendar.DECEMBER, 2, 10, 0, 0);
        now.set(Calendar.MILLISECOND, 0);

        long trigger = DailyReminderScheduler.computeNextTriggerMillis(20, 30, now.getTimeInMillis(), zone);
        Calendar expected = (Calendar) now.clone();
        expected.set(Calendar.HOUR_OF_DAY, 20);
        expected.set(Calendar.MINUTE, 30);
        assertEquals(expected.getTimeInMillis(), trigger);
    }

    @Test
    public void schedulesTomorrowWhenTargetTimeHasPassed() {
        TimeZone zone = TimeZone.getTimeZone("Asia/Ho_Chi_Minh");
        Calendar now = Calendar.getInstance(zone);
        now.set(2026, Calendar.DECEMBER, 2, 21, 0, 0);
        now.set(Calendar.MILLISECOND, 0);

        long trigger = DailyReminderScheduler.computeNextTriggerMillis(20, 0, now.getTimeInMillis(), zone);
        Calendar expected = (Calendar) now.clone();
        expected.add(Calendar.DAY_OF_YEAR, 1);
        expected.set(Calendar.HOUR_OF_DAY, 20);
        expected.set(Calendar.MINUTE, 0);
        assertEquals(expected.getTimeInMillis(), trigger);
    }

    @Test
    public void stableIdIsNonNegativeAndAccountKeyIsHashed() {
        assertTrue(SystemNotificationHelper.stableId("n-1") >= 0);
        assertTrue(SystemNotificationHelper.stableId("some-negative-hash-string-test") >= 0);
        assertNull(NotificationTraySync.accountKey(null));
        assertNull(NotificationTraySync.accountKey("  "));
        String key = NotificationTraySync.accountKey("user-123");
        assertNotNull(key);
        assertFalse(key.contains("user-123"));
    }
}
