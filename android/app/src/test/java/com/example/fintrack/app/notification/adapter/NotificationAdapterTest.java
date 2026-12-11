package com.example.fintrack.app.notification.adapter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class NotificationAdapterTest {
    @Test
    public void previewBodyCollapsesNewlinesAndWhitespace() {
        assertEquals("Chào bạn, Hệ thống bảo trì lúc 22:00.",
                NotificationAdapter.previewBody("  Chào bạn,\n\nHệ thống   bảo trì\tlúc 22:00.  "));
    }

    @Test
    public void previewBodyReturnsNullForNullOrBlank() {
        assertNull(NotificationAdapter.previewBody(null));
        assertNull(NotificationAdapter.previewBody("   \n\t  "));
    }
}
