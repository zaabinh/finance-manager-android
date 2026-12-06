package com.fintrack.api;

import static org.assertj.core.api.Assertions.*;

import com.fintrack.api.dto.request.admin.AdminNotificationRequest;
import com.fintrack.api.dto.response.admin.AdminNotificationResponse;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.repository.NotificationRepository;
import com.fintrack.api.repository.admin.AdminNotificationRepository;
import com.fintrack.api.service.admin.AdminNotificationService;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

class AdminNotificationPostgresIT {

    static PostgreSQLContainer<?> postgres;
    static JdbcTemplate jdbc;
    static JdbcTransactionManager manager;
    static NamedParameterJdbcTemplate namedJdbc;
    static AdminNotificationRepository repository;
    static AdminNotificationService service;
    static TransactionTemplate tx;

    UUID senderId;
    UUID recipientId;
    UUID idempotencyKey;

    @BeforeAll
    static void start() {
        postgres = new PostgreSQLContainer<>("postgres:17.7");
        postgres.start();

        var dataSource = new DriverManagerDataSource(
            postgres.getJdbcUrl(),
            postgres.getUsername(),
            postgres.getPassword()
        );

        Flyway.configure()
            .dataSource(dataSource)
            .defaultSchema("fintrack")
            .load()
            .migrate();

        jdbc = new JdbcTemplate(dataSource);
        namedJdbc = new NamedParameterJdbcTemplate(dataSource);
        manager = new JdbcTransactionManager(dataSource);
        tx = new TransactionTemplate(manager);

        repository = new AdminNotificationRepository(
            namedJdbc, new NotificationRepository(jdbc));

        service = proxied(repository);
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    @BeforeEach
    void fixtures() {
        senderId = createUser("ADMIN");
        recipientId = createUser("USER");
        idempotencyKey = UUID.randomUUID();
    }

    @Test
    void createsNotificationAndRecipientOnFirstRequest() {
        var result = service.sendNotification(
            senderId, idempotencyKey, request());

        assertThat(result.id()).isNotNull();
        assertThat(result.senderId()).isEqualTo(senderId);
        assertThat(result.recipientCount()).isEqualTo(1);
        assertThat(result.status()).isEqualTo("SENT");

        assertThat(notificationCount(senderId, idempotencyKey))
            .isEqualTo(1);

        assertThat(inboxCount()).isEqualTo(1);

        String type = jdbc.queryForObject("""
            SELECT type
            FROM fintrack.notifications
            WHERE admin_notification_id = ?
              AND user_id = ?
            """, String.class, result.id(), recipientId);

        assertThat(type).isEqualTo("SYSTEM");
    }

    @Test
    void sameKeyReturnsOriginalNotification() {
        var first = service.sendNotification(
            senderId, idempotencyKey, request());

        var retry = service.sendNotification(
            senderId, idempotencyKey, request());

        assertThat(retry.id()).isEqualTo(first.id());
        assertThat(retry.sentAt()).isEqualTo(first.sentAt());
        assertThat(retry).isEqualTo(first);

        assertThat(notificationCount(senderId, idempotencyKey))
            .isEqualTo(1);

        assertThat(inboxCount()).isEqualTo(1);
    }

    @Test
    void sameKeyWithDifferentContentReturnsConflict() {
        service.sendNotification(
            senderId, idempotencyKey, request());

        var changed = new AdminNotificationRequest(
            "Thông báo khác",
            "Nội dung kiểm thử",
            "SPECIFIC",
            List.of(recipientId)
        );

        assertThatThrownBy(() ->
            service.sendNotification(
                senderId, idempotencyKey, changed))
            .isInstanceOfSatisfying(
                AppException.class,
                error -> assertThat(error.getStatus())
                    .isEqualTo(HttpStatus.CONFLICT));

        assertThat(notificationCount(senderId, idempotencyKey))
            .isEqualTo(1);

        assertThat(inboxCount()).isEqualTo(1);
    }

    @Test
    void concurrentRequestsWithSameKeyCreateOnlyOneNotification()
            throws Exception {

        var gate = new CountDownLatch(1);

        try (var pool = Executors.newFixedThreadPool(2)) {

            var first = pool.submit(() -> {
                await(gate);

                return service.sendNotification(
                    senderId, idempotencyKey, request());
            });

            var second = pool.submit(() -> {
                await(gate);

                return service.sendNotification(
                    senderId, idempotencyKey, request());
            });

            gate.countDown();

            var firstResult = first.get(10, TimeUnit.SECONDS);
            var secondResult = second.get(10, TimeUnit.SECONDS);

            assertThat(firstResult.id())
                .isEqualTo(secondResult.id());

            assertThat(firstResult).isEqualTo(secondResult);
        }

        assertThat(notificationCount(senderId, idempotencyKey))
            .isEqualTo(1);

        assertThat(inboxCount()).isEqualTo(1);
    }

    @Test
    void differentKeysCreateSeparateNotifications() {
        UUID secondKey = UUID.randomUUID();

        var first = service.sendNotification(
            senderId, idempotencyKey, request());

        var second = service.sendNotification(
            senderId, secondKey, request());

        assertThat(first.id()).isNotEqualTo(second.id());

        assertThat(notificationCount(senderId, idempotencyKey))
            .isEqualTo(1);

        assertThat(notificationCount(senderId, secondKey))
            .isEqualTo(1);

        assertThat(inboxCount()).isEqualTo(2);
    }

    @Test
    void retryAfterDeletingHistoryDoesNotResendNotification() {
        var first = service.sendNotification(
            senderId, idempotencyKey, request());

        service.deleteNotification(first.id());

        assertThat(repository.findById(first.id())).isEmpty();

        var retry = service.sendNotification(
            senderId, idempotencyKey, request());

        assertThat(retry.id()).isEqualTo(first.id());

        assertThat(notificationCount(senderId, idempotencyKey))
            .isEqualTo(1);

        assertThat(inboxCount()).isEqualTo(1);
        assertThat(repository.findById(first.id())).isEmpty();
    }

    @Test
    void rollbackAllowsRetryWithSameKey() {
        var failingRepository = new AdminNotificationRepository(
            namedJdbc, new NotificationRepository(jdbc)) {

            @Override
            public int insertRecipients(
                    AdminNotificationResponse notification,
                    List<UUID> recipientIds) {

                super.insertRecipients(
                    notification, recipientIds);

                return 0;
            }
        };

        var failingService = proxied(failingRepository);

        assertThatThrownBy(() ->
            failingService.sendNotification(
                senderId, idempotencyKey, request()))
            .isInstanceOf(AppException.class)
            .hasMessage(
                "Recipient status changed. Please try again");

        assertThat(notificationCount(senderId, idempotencyKey))
            .isZero();

        assertThat(inboxCount()).isZero();

        var retry = service.sendNotification(
            senderId, idempotencyKey, request());

        assertThat(retry.id()).isNotNull();

        assertThat(notificationCount(senderId, idempotencyKey))
            .isEqualTo(1);

        assertThat(inboxCount()).isEqualTo(1);
    }

    @Test
    void differentAdminsCanUseSameKeyIndependently() {
        UUID secondSender = createUser("ADMIN");

        var first = service.sendNotification(
            senderId, idempotencyKey, request());

        var second = service.sendNotification(
            secondSender, idempotencyKey, request());

        assertThat(first.id()).isNotEqualTo(second.id());

        assertThat(notificationCount(senderId, idempotencyKey))
            .isEqualTo(1);

        assertThat(notificationCount(secondSender, idempotencyKey))
            .isEqualTo(1);

        assertThat(inboxCount()).isEqualTo(2);
    }

    private static AdminNotificationService proxied(
            AdminNotificationRepository repository) {

        var factory = new ProxyFactory(
            new AdminNotificationService(repository));

        factory.addAdvice(new TransactionInterceptor(
            manager,
            new AnnotationTransactionAttributeSource()
        ));

        return (AdminNotificationService) factory.getProxy();
    }

    private UUID createUser(String role) {
        UUID id = UUID.randomUUID();

        jdbc.update("""
            INSERT INTO fintrack.users
                (id, username, email, password_hash,
                 role, status, email_verified)
            VALUES (?, ?, ?, 'hash', ?, 'ACTIVE', true)
            """,
            id,
            "test-" + id,
            "test-" + id + "@example.test",
            role
        );

        return id;
    }

    private AdminNotificationRequest request() {
        return new AdminNotificationRequest(
            "Thông báo kiểm thử",
            "Nội dung kiểm thử",
            "SPECIFIC",
            List.of(recipientId)
        );
    }

    private long notificationCount(UUID sender, UUID key) {
        return jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM fintrack.admin_notifications
            WHERE sender_id = ?
              AND idempotency_key = ?
            """, Long.class, sender, key);
    }

    private long inboxCount() {
        return jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM fintrack.notifications
            WHERE user_id = ?
              AND type = 'SYSTEM'
            """, Long.class, recipientId);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException(
                    "Timed out waiting for concurrent request");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }
}