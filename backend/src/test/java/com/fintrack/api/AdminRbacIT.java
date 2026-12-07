package com.fintrack.api;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fintrack.api.entity.enums.UserRole;
import com.fintrack.api.service.auth.TokenService;
import com.fintrack.api.service.notification.EmailSenderService;
import com.fintrack.api.dto.request.admin.AdminNotificationRequest;
import com.fintrack.api.service.admin.AdminNotificationService;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {
    "spring.config.import=",
    "logging.level.root=WARN",
    "logging.level.com.fintrack.api=WARN"
})
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@DirtiesContext
@Testcontainers
class AdminRbacIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:17.7");

    @Container
    static final GenericContainer<?> REDIS =
        new GenericContainer<>("redis:7.4-alpine")
            .withExposedPorts(6379);

    private static final String REDIS_PREFIX =
        "it-admin-rbac:" + UUID.randomUUID() + ":";

    private static final String BASE = "/api/v1/admin";

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {

        registry.add("spring.datasource.url",
            POSTGRES::getJdbcUrl);

        registry.add("spring.datasource.username",
            POSTGRES::getUsername);

        registry.add("spring.datasource.password",
            POSTGRES::getPassword);

        registry.add("spring.data.redis.host",
            REDIS::getHost);

        registry.add("spring.data.redis.port",
            () -> REDIS.getMappedPort(6379));

        registry.add("spring.data.redis.username", () -> "");
        registry.add("spring.data.redis.password", () -> "");

        registry.add("spring.data.redis.ssl.enabled",
            () -> false);

        registry.add("app.auth.rate-limit-key-prefix",
            () -> REDIS_PREFIX);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TokenService tokens;

    @Autowired
    AdminNotificationService notificationService;

    @MockitoBean
    EmailSenderService mail;

    UUID adminId;
    UUID userId;
    UUID categoryId;
    UUID notificationId;
    UUID idempotencyKey;

    String adminToken;
    String userToken;

    @BeforeEach
    void fixtures() {

        adminId = createUser(UserRole.ADMIN);
        userId = createUser(UserRole.USER);

        adminToken = tokens.createAccessToken(
            adminId, UserRole.ADMIN);

        userToken = tokens.createAccessToken(
            userId, UserRole.USER);

        categoryId = UUID.randomUUID();
        idempotencyKey = UUID.randomUUID();

        jdbc.update("""
            INSERT INTO fintrack.default_categories
                (id, name, category_type, icon_key)
            VALUES (?, ?, 'EXPENSE', 'coffee')
            """,
            categoryId,
            "RBAC-" + categoryId
        );

        notificationId = notificationService.sendNotification(
            adminId,
            UUID.randomUUID(),
            new AdminNotificationRequest(
                "RBAC test",
                "Integration test notification",
                "SPECIFIC",
                List.of(userId)
            )
        ).id();
    }

    @Test
    void anonymousCannotAccessAdminEndpoints() throws Exception {

        for (var endpoint : endpoints()) {
            mvc.perform(endpoint.request())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode")
                    .value("UNAUTHORIZED"));
        }

        assertNoUnauthorizedChanges();
    }

    @Test
    void userCannotAccessAdminEndpoints() throws Exception {

        for (var endpoint : endpoints()) {
            mvc.perform(endpoint.request()
                    .header("Authorization",
                        "Bearer " + userToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode")
                    .value("FORBIDDEN"));
        }

        assertNoUnauthorizedChanges();
    }

    @Test
    void adminCanAccessAdminEndpoints() throws Exception {

        for (var endpoint : endpoints()) {
            mvc.perform(endpoint.request()
                    .header("Authorization",
                        "Bearer " + adminToken))
                .andExpect(status()
                    .is(endpoint.expectedStatus()));
        }
    }

    @Test
    void invalidAccessTokenIsRejected() throws Exception {

        mvc.perform(get(BASE + "/dashboard")
                .header("Authorization", "Bearer invalid"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode")
                .value("AUTH_ACCESS_TOKEN_INVALID"));
    }

    @Test
    void adminClaimCannotOverrideDatabaseUserRole()
            throws Exception {

        String mismatchedToken = tokens.createAccessToken(
            userId, UserRole.ADMIN);

        mvc.perform(get(BASE + "/dashboard")
                .header("Authorization",
                    "Bearer " + mismatchedToken))
            .andExpect(status().isForbidden());
    }

    @Test
    void demotedAdminLosesAccessWithExistingToken()
            throws Exception {

        jdbc.update("""
            UPDATE fintrack.users
            SET role = 'USER'
            WHERE id = ?
            """, adminId);

        mvc.perform(get(BASE + "/dashboard")
                .header("Authorization",
                    "Bearer " + adminToken))
            .andExpect(status().isForbidden());
    }

    @Test
    void lockedAdminCannotAccessAdminApi()
            throws Exception {

        jdbc.update("""
            UPDATE fintrack.users
            SET status = 'LOCKED'
            WHERE id = ?
            """, adminId);

        mvc.perform(get(BASE + "/dashboard")
                .header("Authorization",
                    "Bearer " + adminToken))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void disabledAdminCannotAccessAdminApi()
            throws Exception {

        jdbc.update("""
            UPDATE fintrack.users
            SET status = 'DISABLED'
            WHERE id = ?
            """, adminId);

        mvc.perform(get(BASE + "/dashboard")
                .header("Authorization",
                    "Bearer " + adminToken))
            .andExpect(status().isUnauthorized());
    }

    private List<Endpoint> endpoints() {

        String categories = BASE + "/default-categories";
        String notifications = BASE + "/notifications";

        String categoryBody = """
            {
                "name": "RBAC-new-%s",
                "categoryType": "EXPENSE",
                "iconKey": "coffee",
                "colorHex": "#123456"
            }
            """.formatted(categoryId);

        String updateBody = """
            {
                "name": "RBAC-updated-%s",
                "categoryType": "EXPENSE",
                "iconKey": "coffee",
                "colorHex": "#654321"
            }
            """.formatted(categoryId);

        String notificationBody = """
            {
                "title": "RBAC new notification",
                "body": "Integration test",
                "targetType": "SPECIFIC",
                "recipientIds": ["%s"]
            }
            """.formatted(userId);

        return List.of(

            new Endpoint(
                get(BASE + "/dashboard"), 200),

            new Endpoint(
                get(BASE + "/users"), 200),

            new Endpoint(
                get(BASE + "/users/" + userId), 200),

            new Endpoint(
                get(BASE + "/users/" + userId
                    + "/activities"), 200),

            new Endpoint(
                get(categories), 200),

            new Endpoint(
                post(categories)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(categoryBody), 201),

            new Endpoint(
                put(categories + "/" + categoryId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(updateBody), 200),

            new Endpoint(
                delete(categories + "/" + categoryId), 204),

            new Endpoint(
                get(notifications), 200),

            new Endpoint(
                get(notifications + "/" + notificationId), 200),

            new Endpoint(
                post(notifications)
                    .header("Idempotency-Key",
                        idempotencyKey.toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(notificationBody), 201),

            new Endpoint(
                delete(notifications + "/" + notificationId),
                204)
        );
    }

    private void assertNoUnauthorizedChanges() {

        assertThat(jdbc.queryForObject("""
            SELECT name
            FROM fintrack.default_categories
            WHERE id = ?
              AND archived_at IS NULL
            """, String.class, categoryId))
            .isEqualTo("RBAC-" + categoryId);

        assertThat(jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM fintrack.default_categories
            WHERE name = ?
            """, Long.class, "RBAC-new-" + categoryId))
            .isZero();

        assertThat(jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM fintrack.admin_notifications
            WHERE sender_id = ?
              AND idempotency_key = ?
            """, Long.class, adminId, idempotencyKey))
            .isZero();

        assertThat(jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM fintrack.admin_notifications
            WHERE idempotency_key = ?
            """, Long.class, idempotencyKey))
            .isZero();

        assertThat(jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM fintrack.admin_notifications
            WHERE id = ?
              AND deleted_at IS NULL
            """, Long.class, notificationId))
            .isEqualTo(1);

        assertThat(jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM fintrack.notifications
            WHERE user_id = ?
              AND type = 'SYSTEM'
            """, Long.class, userId))
            .isEqualTo(1);
    }

    private UUID createUser(UserRole role) {

        UUID id = UUID.randomUUID();

        jdbc.update("""
            INSERT INTO fintrack.users
                (id, username, email, password_hash,
                 role, status, email_verified)
            VALUES (?, ?, ?, 'hash', ?, 'ACTIVE', true)
            """,
            id,
            "rbac-" + id,
            "rbac-" + id + "@example.test",
            role.name()
        );

        jdbc.update("""
            INSERT INTO fintrack.user_preferences
                (user_id, display_name, time_zone)
            VALUES (?, 'RBAC Test', 'Asia/Ho_Chi_Minh')
            """, id);

        return id;
    }

    private record Endpoint(
        MockHttpServletRequestBuilder request,
        int expectedStatus
    ) {}
}