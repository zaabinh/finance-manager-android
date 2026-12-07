package com.example.fintrack.app.analytics.util;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

public final class AnalyticsPeriod {
    private AnalyticsPeriod() { }

    public static String currentMonth(String snapshotAt, String timeZone) {
        return currentDate(snapshotAt, timeZone).substring(0, 7);
    }

    public static String currentDate(String snapshotAt, String timeZone) {
        SimpleDateFormat parser = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT);
        parser.setTimeZone(TimeZone.getTimeZone("UTC"));
        parser.setLenient(false);

        try {
            SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
            formatter.setTimeZone(TimeZone.getTimeZone(timeZone));
            return formatter.format(parser.parse(snapshotAt.substring(0, 19)));
        } catch (ParseException | RuntimeException e) {
            throw new IllegalArgumentException("Invalid analytics snapshot", e);
        }
    }

    public static String shift(String month, int offset) {
        if (month == null || !month.matches("[0-9]{4}-(0[1-9]|1[0-2])")) {
            throw new IllegalArgumentException("Invalid month");
        }

        int year = Integer.parseInt(month.substring(0, 4));
        int number = Integer.parseInt(month.substring(5, 7));

        if (year < 1 || year > 9998) {
            throw new IllegalArgumentException("Invalid year");
        }

        long index = (year - 1L) * 12 + number - 1 + offset;

        if (index < 0 || index >= 9998L * 12) return null;

        return String.format(Locale.ROOT, "%04d-%02d", index / 12 + 1, index % 12 + 1);
    }

    public static String previous(String month) { return shift(month, -1); }

    public static String next(String month) { return shift(month, 1); }

    public static String latestCompletedMonth(String snapshotAt, String timeZone) {
        return previous(currentMonth(snapshotAt, timeZone));
    }
}