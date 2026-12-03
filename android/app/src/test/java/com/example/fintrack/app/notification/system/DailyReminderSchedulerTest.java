package com.example.fintrack.app.notification.system;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.example.fintrack.app.notification.remote.NotificationDto;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    @Test
    public void traySyncDoesNotMarkUnpostedOverflowAsSeenAndCapsStorage() {
        Map<String, Set<String>> backing = new HashMap<>();
        NotificationTraySync.SeenStore store = new NotificationTraySync.SeenStore() {
            @Override public Set<String> seenIds(String accountKey) {
                return backing.getOrDefault(accountKey, new LinkedHashSet<>());
            }
            @Override public void saveSeenIds(String accountKey, Set<String> ids) {
                backing.put(accountKey, new LinkedHashSet<>(ids));
            }
        };

        List<NotificationDto> burst = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            NotificationDto dto = new NotificationDto();
            dto.notificationId = "n-" + i;
            dto.type = "BUDGET_ALERT";
            burst.add(dto);
        }

        NotificationTraySync.syncUnreadWithStore(null, "user-1", burst, "Asia/Ho_Chi_Minh", store);
        Set<String> seenAfterFirst = store.seenIds(NotificationTraySync.accountKey("user-1"));
        assertEquals(3, seenAfterFirst.size());
        assertTrue(seenAfterFirst.contains("n-1"));
        assertTrue(seenAfterFirst.contains("n-3"));
        assertFalse(seenAfterFirst.contains("n-4"));
        assertFalse(seenAfterFirst.contains("n-5"));

        // Second sync shows the remaining 2 unseen notifications.
        NotificationTraySync.syncUnreadWithStore(null, "user-1", burst, "Asia/Ho_Chi_Minh", store);
        Set<String> seenAfterSecond = store.seenIds(NotificationTraySync.accountKey("user-1"));
        assertEquals(5, seenAfterSecond.size());
        assertTrue(seenAfterSecond.contains("n-4"));
        assertTrue(seenAfterSecond.contains("n-5"));

        // Storage cap trims oldest entries beyond MAX_SEEN_IDS.
        Set<String> huge = new LinkedHashSet<>();
        for (int i = 0; i < NotificationTraySync.MAX_SEEN_IDS + 25; i++) {
            huge.add("id-" + i);
        }
        LinkedHashSet<String> trimmed = NotificationTraySync.trimToMax(huge, NotificationTraySync.MAX_SEEN_IDS);
        assertEquals(NotificationTraySync.MAX_SEEN_IDS, trimmed.size());
        assertFalse(trimmed.contains("id-0"));
        assertTrue(trimmed.contains("id-" + (NotificationTraySync.MAX_SEEN_IDS + 24)));
    }

    @Test
    public void traySyncSuppressesServerReminderWhenLocalReminderAlreadyPostedForSameDate() {
        Map<String, Set<String>> backing = new HashMap<>();
        NotificationTraySync.SeenStore store = new NotificationTraySync.SeenStore() {
            @Override public Set<String> seenIds(String accountKey) {
                return backing.getOrDefault(accountKey, new LinkedHashSet<>());
            }
            @Override public void saveSeenIds(String accountKey, Set<String> ids) {
                backing.put(accountKey, new LinkedHashSet<>(ids));
            }
        };

        List<NotificationDto> items = new ArrayList<>();
        NotificationDto sameDayReminder = new NotificationDto();
        sameDayReminder.notificationId = "srv-daily-1";
        sameDayReminder.type = "DAILY_REMINDER";
        sameDayReminder.createdAt = "2026-12-03T13:00:00Z"; // 20:00 in Asia/Ho_Chi_Minh
        items.add(sameDayReminder);

        for (int i = 1; i <= 3; i++) {
            NotificationDto alert = new NotificationDto();
            alert.notificationId = "alert-" + i;
            alert.type = "BUDGET_WARNING";
            items.add(alert);
        }

        NotificationTraySync.syncUnreadWithStore(
                null,
                "user-1",
                items,
                "Asia/Ho_Chi_Minh",
                store,
                "2026-12-03"::equals);

        Set<String> seen = store.seenIds(NotificationTraySync.accountKey("user-1"));
        assertTrue(seen.contains("srv-daily-1"));
        // Suppressed reminder must not consume a burst slot, so all 3 alerts are also synced.
        assertTrue(seen.contains("alert-1"));
        assertTrue(seen.contains("alert-2"));
        assertTrue(seen.contains("alert-3"));
    }

    @Test
    public void parseHourMinuteParsesValidTimeAndDefaultsInvalid() {
        int[] valid = DailyReminderScheduler.parseHourMinute("08:45:00");
        assertEquals(8, valid[0]);
        assertEquals(45, valid[1]);

        int[] invalid = DailyReminderScheduler.parseHourMinute("bad-time");
        assertEquals(20, invalid[0]);
        assertEquals(0, invalid[1]);
    }
}
