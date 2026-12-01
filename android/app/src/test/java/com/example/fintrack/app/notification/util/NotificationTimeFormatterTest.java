package com.example.fintrack.app.notification.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class NotificationTimeFormatterTest {

    @Test
    public void parsesUtcIsoWithVariousFractionalDigits() {
        long t1 = NotificationTimeFormatter.parseUtcMillis("2026-11-09T12:00:00Z");
        long t2 = NotificationTimeFormatter.parseUtcMillis("2026-11-09T12:00:00.000Z");
        long t3 = NotificationTimeFormatter.parseUtcMillis("2026-11-09T12:00:00.123456Z");
        assertEquals(t1, t2);
        assertEquals(t1 + 123L, t3);
    }

    @Test
    public void groupsTodayYesterdayAndEarlierInUserTimezone() {
        // 2026-11-10T18:00:00Z is 2026-11-11 01:00 in Asia/Ho_Chi_Minh (+07:00),
        // but still 2026-11-10 13:00 in America/New_York (-05:00).
        long now = NotificationTimeFormatter.parseUtcMillis("2026-11-11T02:00:00Z"); // 09:00 on Nov 11 in +07:00
        long event = NotificationTimeFormatter.parseUtcMillis("2026-11-10T18:00:00Z"); // 01:00 on Nov 11 in +07:00

        assertEquals(NotificationTimeFormatter.Bucket.TODAY,
                NotificationTimeFormatter.bucket(event, now, "Asia/Ho_Chi_Minh"));
        assertEquals("01:00",
                NotificationTimeFormatter.formatTime(event, now, "Asia/Ho_Chi_Minh"));

        // In New York (-05:00): now is Nov 10 21:00, event is Nov 10 13:00 -> TODAY, 13:00
        assertEquals(NotificationTimeFormatter.Bucket.TODAY,
                NotificationTimeFormatter.bucket(event, now, "America/New_York"));
        assertEquals("13:00",
                NotificationTimeFormatter.formatTime(event, now, "America/New_York"));

        long yesterdayEvent = NotificationTimeFormatter.parseUtcMillis("2026-11-10T10:00:00Z"); // 17:00 Nov 10 in +07:00
        assertEquals(NotificationTimeFormatter.Bucket.YESTERDAY,
                NotificationTimeFormatter.bucket(yesterdayEvent, now, "Asia/Ho_Chi_Minh"));

        long earlierEvent = NotificationTimeFormatter.parseUtcMillis("2026-11-08T10:00:00Z"); // 17:00 Nov 8 in +07:00
        assertEquals(NotificationTimeFormatter.Bucket.EARLIER,
                NotificationTimeFormatter.bucket(earlierEvent, now, "Asia/Ho_Chi_Minh"));
        assertEquals("08/11 17:00",
                NotificationTimeFormatter.formatTime(earlierEvent, now, "Asia/Ho_Chi_Minh"));
    }
}
