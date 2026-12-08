package com.fintrack.api.config;

import com.fintrack.api.service.notification.NotificationPushWorker;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@Profile("!test")
public class NotificationPushSchedulingConfig {
    private final NotificationPushWorker worker;
    private final MeterRegistry metrics;
    private final boolean enabled;
    public NotificationPushSchedulingConfig(NotificationPushWorker worker,MeterRegistry metrics,@Value("${app.notifications.push-enabled:false}") boolean enabled) {
        this.worker=worker;this.metrics=metrics;this.enabled=enabled;
    }
    @Bean public ThreadPoolTaskScheduler notificationPushScheduler() {
        var scheduler=new ThreadPoolTaskScheduler();scheduler.setPoolSize(1);scheduler.setThreadNamePrefix("notification-push-");return scheduler;
    }
    // Keep unqualified finance/email schedules on their original single scheduler thread.
    @Bean public ThreadPoolTaskScheduler taskScheduler() {
        var scheduler=new ThreadPoolTaskScheduler();scheduler.setPoolSize(1);scheduler.setThreadNamePrefix("notification-core-");return scheduler;
    }
    @Scheduled(scheduler="notificationPushScheduler",fixedDelayString="${app.notifications.push-delay-ms:5000}") public void deliver() {
        if(!enabled)return;
        try {worker.drain(20);}catch(RuntimeException error) {metrics.counter("fintrack.notification.push.poll.failure").increment();}
    }
}
