package com.fintrack.api.service.notification;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fintrack.api.config.NotificationPushSchedulingConfig;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

class NotificationPushContextTest {
    @Test void disabledPushStartsWithoutCredentialsAndKeepsSchedulersSeparate() {
        new ApplicationContextRunner()
                .withUserConfiguration(FcmPushSender.class,NotificationPushSchedulingConfig.class)
                .withBean(ObjectMapper.class,ObjectMapper::new)
                .withBean(NotificationPushWorker.class,()->mock(NotificationPushWorker.class))
                .withBean(MeterRegistry.class,SimpleMeterRegistry::new)
                .withPropertyValues("app.notifications.push-enabled=false","app.notifications.fcm-project-id=")
                .run(context->{
                    assertThat(context).hasNotFailed().hasSingleBean(FcmPushSender.class);
                    assertThat(context.getBean("notificationPushScheduler")).isNotSameAs(context.getBean("taskScheduler"));
                    assertThat(context.getBean("notificationPushScheduler",ThreadPoolTaskScheduler.class).getScheduledThreadPoolExecutor().getCorePoolSize()).isEqualTo(1);
                    context.getBean(NotificationPushSchedulingConfig.class).deliver();
                    verifyNoInteractions(context.getBean(NotificationPushWorker.class));
                });
    }
}
