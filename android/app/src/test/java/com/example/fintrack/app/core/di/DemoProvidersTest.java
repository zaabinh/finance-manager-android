package com.example.fintrack.app.core.di;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.example.fintrack.BuildConfig;
import com.example.fintrack.app.notification.provider.DemoNotificationProvider;

import org.junit.Test;

public class DemoProvidersTest {
    @Test
    public void demoNotificationProviderOnlyInMockFlavor() {
        AppContainer container = new AppContainer(null,
                new AppExecutors(Runnable::run, Runnable::run, Runnable::run, Runnable::run));

        if (BuildConfig.USE_MOCK) {
            assertTrue(container.notificationProvider() instanceof DemoNotificationProvider);
            assertSame(container.notificationProvider(), container.notificationProvider());
        } else {
            assertNull(container.notificationProvider());
        }
    }
}