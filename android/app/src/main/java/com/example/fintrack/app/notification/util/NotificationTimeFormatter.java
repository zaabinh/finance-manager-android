package com.example.fintrack.app.notification.util;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses UTC ISO-8601 notification timestamps and groups/formats them in the user's timezone
 * without requiring {@code java.time} (minSdk 24).
 */
public final class NotificationTimeFormatter {
    public enum Bucket {
        TODAY,
        YESTERDAY,
        EARLIER
    }

    private static final Pattern ISO_UTC = Pattern.compile(
            "^(\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2})(?:\\.(\\d+))?Z$");

    private NotificationTimeFormatter() { }

    /** Parses a UTC ISO-8601 timestamp into epoch millis, or -1 if invalid. */
    public static long parseUtcMillis(String isoUtc) {
        if (isoUtc == null) return -1L;
        Matcher m = ISO_UTC.matcher(isoUtc.trim());
        if (!m.matches()) return -1L;
        String base = m.group(1);
        String frac = m.group(2);
        StringBuilder ms = new StringBuilder();
        if (frac != null) {
            for (int i = 0; i < Math.min(3, frac.length()); i++) ms.append(frac.charAt(i));
        }
        while (ms.length() < 3) ms.append('0');
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.ROOT);
        sdf.setLenient(false);
        sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
        try {
            Date parsed = sdf.parse(base + "." + ms);
            return parsed == null ? -1L : parsed.getTime();
        } catch (ParseException e) {
            return -1L;
        }
    }

    public static TimeZone resolveTimeZone(String timeZoneId) {
        if (timeZoneId == null || timeZoneId.trim().isEmpty()) return TimeZone.getDefault();
        return TimeZone.getTimeZone(timeZoneId.trim());
    }

    public static Bucket bucket(long createdMillis, long nowMillis, String timeZoneId) {
        if (createdMillis < 0) return Bucket.EARLIER;
        TimeZone zone = resolveTimeZone(timeZoneId);
        Calendar created = Calendar.getInstance(zone);
        created.setTimeInMillis(createdMillis);

        Calendar today = Calendar.getInstance(zone);
        today.setTimeInMillis(nowMillis);

        if (sameDay(created, today)) return Bucket.TODAY;

        Calendar yesterday = (Calendar) today.clone();
        yesterday.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(created, yesterday)) return Bucket.YESTERDAY;

        return Bucket.EARLIER;
    }

    public static String formatTime(long createdMillis, long nowMillis, String timeZoneId) {
        if (createdMillis < 0) return "";
        TimeZone zone = resolveTimeZone(timeZoneId);
        Bucket b = bucket(createdMillis, nowMillis, timeZoneId);
        String pattern;
        if (b == Bucket.TODAY || b == Bucket.YESTERDAY) {
            pattern = "HH:mm";
        } else {
            Calendar created = Calendar.getInstance(zone);
            created.setTimeInMillis(createdMillis);
            Calendar now = Calendar.getInstance(zone);
            now.setTimeInMillis(nowMillis);
            pattern = created.get(Calendar.YEAR) == now.get(Calendar.YEAR)
                    ? "dd/MM HH:mm"
                    : "dd/MM/yyyy HH:mm";
        }
        SimpleDateFormat sdf = new SimpleDateFormat(pattern, Locale.ROOT);
        sdf.setTimeZone(zone);
        return sdf.format(new Date(createdMillis));
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }
}
