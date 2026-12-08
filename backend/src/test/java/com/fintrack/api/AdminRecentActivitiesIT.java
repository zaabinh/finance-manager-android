package com.fintrack.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fintrack.api.dto.request.auth.LoginRequest;
import com.fintrack.api.dto.request.transaction.TransactionRequest;
import com.fintrack.api.entity.enums.UserRole;
import com.fintrack.api.service.auth.AuthOperations;
import com.fintrack.api.service.auth.ClientMetadata;
import com.fintrack.api.service.auth.TokenService;
import com.fintrack.api.service.notification.EmailSenderService;
import com.fintrack.api.service.transaction.TransactionService;
import com.jayway.jsonpath.JsonPath;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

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
class AdminRecentActivitiesIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:17.7");

    @Container
    static final GenericContainer<?> REDIS =
        new GenericContainer<>("redis:7.4-alpine")
            .withExposedPorts(6379);

    private static final String REDIS_PREFIX =
        "it-admin-activities:" + UUID.randomUUID() + ":";

    private static final String BASE =
        "/api/v1/admin/users/";

    private static final String PASSWORD = "Strong@123";

    private static final String PRIVATE_WALLET =
        "PRIVATE-WALLET-NAME";

    private static final String PRIVATE_CATEGORY =
        "PRIVATE-CATEGORY-NAME";

    private static final String PRIVATE_NOTE =
        "PRIVATE-TRANSACTION-NOTE";

    private static final String PRIVATE_PAYEE =
        "PRIVATE-TRANSACTION-PAYEE";

    private static final String PRIVATE_DEVICE =
        "PRIVATE-DEVICE-USER-AGENT";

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
    TransactionService transactionService;

    @Autowired
    AuthOperations auth;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSenderService mail;

    UUID adminId;
    UUID userId;
    UUID otherUserId;

    String adminToken;

    @BeforeEach
    void fixtures() {

        adminId = createUser(UserRole.ADMIN);
        userId = createUser(UserRole.USER);
        otherUserId = createUser(UserRole.USER);

        adminToken = tokens.createAccessToken(
            adminId, UserRole.ADMIN);
    }

    @Test
    void returnsOnlyAllowedActivityFields() throws Exception {

        createPrivateActivities(userId);

        String body = getActivities(userId);

        List<Map<String, Object>> activities =
            JsonPath.read(body, "$.data");

        assertThat(activities).hasSize(4);

        for (Map<String, Object> activity : activities) {

            assertThat(activity.keySet())
                .containsExactlyInAnyOrder(
                    "activityType",
                    "activityAt"
                );

            assertThat(activity.get("activityAt"))
                .isInstanceOf(String.class);

            assertThat(activity.get("activityType"))
                .isIn(
                    "TRANSACTION_CREATED",
                    "WALLET_CREATED",
                    "CATEGORY_CREATED",
                    "LOGIN_SESSION"
                );
        }

        assertThat(activities)
            .extracting(activity ->
                activity.get("activityType"))
            .containsExactlyInAnyOrder(
                "TRANSACTION_CREATED",
                "WALLET_CREATED",
                "CATEGORY_CREATED",
                "LOGIN_SESSION"
            );
    }

    @Test
    void doesNotExposeSensitiveData() throws Exception {

        String refreshToken =
            createPrivateActivities(userId);

        String body = getActivities(userId);

        assertThat(body).doesNotContain(
            PRIVATE_WALLET,
            PRIVATE_CATEGORY,
            PRIVATE_NOTE,
            PRIVATE_PAYEE,
            PRIVATE_DEVICE,
            refreshToken,
            "987654321"
        );

        List<Map<String, Object>> activities =
            JsonPath.read(body, "$.data");

        assertThat(activities).hasSize(4);

        for (Map<String, Object> activity : activities) {

            assertThat(activity.keySet())
                .containsExactlyInAnyOrder(
                    "activityType",
                    "activityAt"
                );

            assertThat(activity)
                .doesNotContainKeys(
                    "amount",
                    "amountMinor",
                    "balance",
                    "balanceMinor",
                    "note",
                    "payee",
                    "walletId",
                    "walletName",
                    "categoryId",
                    "categoryName",
                    "transactionId",
                    "sessionId",
                    "accessToken",
                    "refreshToken",
                    "tokenHash",
                    "passwordHash",
                    "ipAddress",
                    "userAgent"
                );
        }
    }

    @Test
    void returnsOnlySelectedUserActivities()
            throws Exception {

        createWallet(userId, "Target wallet", 0);

        createCategory(
            otherUserId,
            "Other user category"
        );

        createWallet(
            otherUserId,
            "Other user wallet",
            0
        );

        login(otherUserId);

        String body = getActivities(userId);

        List<Map<String, Object>> activities =
            JsonPath.read(body, "$.data");

        assertThat(activities).hasSize(1);

        assertThat(activities.get(0)
            .get("activityType"))
            .isEqualTo("WALLET_CREATED");
    }

    @Test
    void limitsActivitiesToTen() throws Exception {

        Instant base =
            Instant.parse("2026-11-01T08:00:00Z");

        List<Instant> expected = new ArrayList<>();

        for (int i = 0; i < 15; i++) {

            Instant createdAt = base.plusSeconds(i * 60L);

            UUID walletId = createWallet(
                userId,
                "Limit wallet " + i,
                0
            );

            setWalletCreatedAt(walletId, createdAt);

            expected.add(createdAt);
        }

        String body = getActivities(userId);

        List<String> timestamps =
            JsonPath.read(body, "$.data[*].activityAt");

        assertThat(timestamps).hasSize(10);

        List<Instant> actual = timestamps.stream()
            .map(Instant::parse)
            .toList();

        List<Instant> newestTen = expected.stream()
            .sorted(Comparator.reverseOrder())
            .limit(10)
            .toList();

        assertThat(actual).isEqualTo(newestTen);
    }

    @Test
    void sortsActivitiesByNewestFirst()
            throws Exception {

        Instant oldest =
            Instant.parse("2026-11-01T08:00:00Z");

        Instant middle =
            Instant.parse("2026-11-02T08:00:00Z");

        Instant newest =
            Instant.parse("2026-11-03T08:00:00Z");

        UUID wallet1 =
            createWallet(userId, "Wallet A", 0);

        UUID wallet2 =
            createWallet(userId, "Wallet B", 0);

        UUID wallet3 =
            createWallet(userId, "Wallet C", 0);

        setWalletCreatedAt(wallet1, middle);
        setWalletCreatedAt(wallet2, oldest);
        setWalletCreatedAt(wallet3, newest);

        String body = getActivities(userId);

        List<String> timestamps =
            JsonPath.read(body, "$.data[*].activityAt");

        List<Instant> actual = timestamps.stream()
            .map(Instant::parse)
            .toList();

        assertThat(actual)
            .containsExactly(newest, middle, oldest);
    }

    private String getActivities(UUID targetUserId)
            throws Exception {

        return mvc.perform(
                get(BASE + targetUserId + "/activities")
                    .header(
                        "Authorization",
                        "Bearer " + adminToken
                    )
            )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data").isArray())
            .andReturn()
            .getResponse()
            .getContentAsString();
    }

    private String createPrivateActivities(UUID owner) {

        UUID walletId = createWallet(
            owner,
            PRIVATE_WALLET,
            1_000_000_000L
        );

        UUID categoryId = createCategory(
            owner,
            PRIVATE_CATEGORY
        );

        TransactionRequest request =
            new TransactionRequest();

        request.transactionType = "EXPENSE";
        request.amountMinor = 987_654_321L;
        request.categoryId = categoryId;
        request.walletId = walletId;
        request.occurredAt = Instant.now().toString();
        request.clientRequestId = UUID.randomUUID();
        request.note = PRIVATE_NOTE;
        request.payee = PRIVATE_PAYEE;

        transactionService.create(owner, request);

        return login(owner);
    }

    private String login(UUID owner) {

        String email = jdbc.queryForObject("""
            SELECT email
            FROM fintrack.users
            WHERE id = ?
            """, String.class, owner);

        return auth.login(
            new LoginRequest(email, PASSWORD),
            new ClientMetadata(
                "127.0.0.1",
                PRIVATE_DEVICE
            )
        ).token().refreshToken();
    }

    private UUID createUser(UserRole role) {

        UUID id = UUID.randomUUID();

        String username =
            "act-" + id.toString().replace("-", "")
                .substring(0, 20);

        jdbc.update("""
            INSERT INTO fintrack.users
                (id, username, email, password_hash,
                 role, status, email_verified)
            VALUES (?, ?, ?, ?, ?, 'ACTIVE', true)
            """,
            id,
            username,
            username + "@example.test",
            passwordEncoder.encode(PASSWORD),
            role.name()
        );

        jdbc.update("""
            INSERT INTO fintrack.user_preferences
                (user_id, display_name, time_zone)
            VALUES (?, 'Activities Test',
                    'Asia/Ho_Chi_Minh')
            """, id);

        return id;
    }

    private UUID createWallet(
            UUID owner,
            String name,
            long openingBalance) {

        UUID id = UUID.randomUUID();

        jdbc.update("""
            INSERT INTO fintrack.wallets
                (id, user_id, name, wallet_type,
                 opening_balance_minor)
            VALUES (?, ?, ?, 'CASH', ?)
            """,
            id,
            owner,
            name,
            openingBalance
        );

        return id;
    }

    private UUID createCategory(
            UUID owner,
            String name) {

        UUID id = UUID.randomUUID();

        jdbc.update("""
            INSERT INTO fintrack.categories
                (id, user_id, name, category_type)
            VALUES (?, ?, ?, 'EXPENSE')
            """,
            id,
            owner,
            name
        );

        return id;
    }

    private void setWalletCreatedAt(
            UUID walletId,
            Instant createdAt) {

        jdbc.update("""
            UPDATE fintrack.wallets
            SET created_at = ?
            WHERE id = ?
            """,
            Timestamp.from(createdAt),
            walletId
        );
    }
}