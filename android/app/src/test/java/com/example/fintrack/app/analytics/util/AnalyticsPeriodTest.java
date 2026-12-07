package com.example.fintrack.app.analytics.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class AnalyticsPeriodTest {

    @Test
    public void previousMonthWithinSameYear() {
        assertEquals("2026-11", AnalyticsPeriod.previous("2026-12"));
    }

    @Test
    public void previousMonthAcrossYearBoundary() {
        assertEquals("2025-12", AnalyticsPeriod.previous("2026-01"));
    }

    @Test
    public void nextMonthWithinSameYear() {
        assertEquals("2026-12", AnalyticsPeriod.next("2026-11"));
    }

    @Test
    public void nextMonthAcrossYearBoundary() {
        assertEquals("2027-01", AnalyticsPeriod.next("2026-12"));
    }

    @Test
    public void shiftsMultipleMonthsBackward() {
        assertEquals("2025-10", AnalyticsPeriod.shift("2026-01", -3));
    }

    @Test
    public void shiftsMultipleMonthsForward() {
        assertEquals("2027-03", AnalyticsPeriod.shift("2026-12", 3));
    }

    @Test
    public void zeroOffsetKeepsSameMonth() {
        assertEquals("2026-12", AnalyticsPeriod.shift("2026-12", 0));
    }

    @Test
    public void earliestMonthHasNoPreviousMonth() {
        assertNull(AnalyticsPeriod.previous("0001-01"));
    }

    @Test
    public void latestMonthHasNoNextMonth() {
        assertNull(AnalyticsPeriod.next("9998-12"));
    }

    @Test
    public void largeOffsetsDoNotOverflow() {
        assertNull(AnalyticsPeriod.shift("2026-12", Integer.MAX_VALUE));
        assertNull(AnalyticsPeriod.shift("2026-12", Integer.MIN_VALUE));
    }

    @Test
    public void currentMonthUsesVietnamTimezone() {
        assertEquals("2026-12", AnalyticsPeriod.currentMonth(
                "2026-11-30T18:00:00Z",
                "Asia/Ho_Chi_Minh"));
    }

    @Test
    public void currentMonthUsesNewYorkTimezone() {
        assertEquals("2026-11", AnalyticsPeriod.currentMonth(
                "2026-12-01T02:00:00Z",
                "America/New_York"));
    }

    @Test
    public void currentDateSupportsFractionalSeconds() {
        assertEquals("2026-12-06", AnalyticsPeriod.currentDate(
                "2026-12-05T18:30:00.123456Z",
                "Asia/Ho_Chi_Minh"));
    }

    @Test
    public void currentDateSupportsLeapYear() {
        assertEquals("2028-02-29", AnalyticsPeriod.currentDate(
                "2028-02-29T08:00:00Z",
                "Asia/Ho_Chi_Minh"));
    }

    @Test
    public void latestCompletedMonthUsesLocalMonth() {
        assertEquals("2026-11", AnalyticsPeriod.latestCompletedMonth(
                "2026-11-30T18:00:00Z",
                "Asia/Ho_Chi_Minh"));
    }

    @Test
    public void latestCompletedMonthAcrossYearBoundary() {
        assertEquals("2026-12", AnalyticsPeriod.latestCompletedMonth(
                "2026-12-31T18:00:00Z",
                "Asia/Ho_Chi_Minh"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsInvalidMonth() {
        AnalyticsPeriod.previous("2026-13");
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsInvalidMonthFormat() {
        AnalyticsPeriod.previous("2026-1");
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNullMonth() {
        AnalyticsPeriod.previous(null);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsYearZero() {
        AnalyticsPeriod.previous("0000-12");
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsUnsupportedYear() {
        AnalyticsPeriod.next("9999-01");
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsInvalidSnapshot() {
        AnalyticsPeriod.currentDate(
                "invalid-snapshot", "Asia/Ho_Chi_Minh");
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsInvalidLeapDate() {
        AnalyticsPeriod.currentDate(
                "2026-02-29T08:00:00Z",
                "Asia/Ho_Chi_Minh");
    }
}