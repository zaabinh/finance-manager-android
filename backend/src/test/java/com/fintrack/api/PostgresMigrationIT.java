package com.fintrack.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.ArrayList;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class PostgresMigrationIT {
    @Container
    private static final org.testcontainers.containers.GenericContainer<?> REDIS =
            new org.testcontainers.containers.GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.7");

    @Test
    void upgradesAdminV15ToPushV16WithoutRewritingHistory() {
        try (var upgradeDatabase = new PostgreSQLContainer<>("postgres:17.7")) {
            upgradeDatabase.start();
            var admin = Flyway.configure().dataSource(upgradeDatabase.getJdbcUrl(), upgradeDatabase.getUsername(),
                    upgradeDatabase.getPassword()).defaultSchema("fintrack").target("15").load();
            admin.migrate();
            var adminMigration = admin.info().current();
            assertThat(adminMigration.getDescription()).isEqualTo("admin notification idempotency");

            var push = Flyway.configure().dataSource(upgradeDatabase.getJdbcUrl(), upgradeDatabase.getUsername(),
                    upgradeDatabase.getPassword()).defaultSchema("fintrack").target("16").load();
            assertThat(push.migrate().migrationsExecuted).isEqualTo(1);
            assertThat(push.info().current().getDescription()).isEqualTo("notification push");
            var preserved = java.util.Arrays.stream(push.info().applied())
                    .filter(info -> info.getVersion() != null && info.getVersion().getVersion().equals("15"))
                    .findFirst().orElseThrow();
            assertThat(preserved.getChecksum()).isEqualTo(adminMigration.getChecksum());
            assertThat(push.migrate().migrationsExecuted).isZero();
        }
    }

    @Test
    void walletRenamePreservesExistingPostingsAndBalances() throws Exception {
        try (var upgradeDatabase = new PostgreSQLContainer<>("postgres:17.7")) {
            upgradeDatabase.start();
            Flyway.configure().dataSource(upgradeDatabase.getJdbcUrl(), upgradeDatabase.getUsername(),
                    upgradeDatabase.getPassword()).defaultSchema("fintrack").target("2").load().migrate();
            try (var connection = DriverManager.getConnection(upgradeDatabase.getJdbcUrl(),
                    upgradeDatabase.getUsername(), upgradeDatabase.getPassword());
                 var statement = connection.createStatement()) {
                connection.setAutoCommit(false);
                statement.execute("""
                        INSERT INTO fintrack.users(id, username, email, password_hash)
                        VALUES ('00000000-0000-0000-0000-000000000001', 'wallet_upgrade',
                            'wallet-upgrade@example.test', 'test-only-hash');
                        INSERT INTO fintrack.accounts(id, user_id, name, account_type, opening_balance_minor)
                        VALUES ('00000000-0000-0000-0000-000000000002',
                            '00000000-0000-0000-0000-000000000001', 'Migration wallet', 'CASH', 1000000);
                        INSERT INTO fintrack.transactions(id, user_id, transaction_type, amount_minor,
                            adjustment_direction, occurred_at)
                        VALUES ('00000000-0000-0000-0000-000000000003',
                            '00000000-0000-0000-0000-000000000001', 'ADJUSTMENT', 125000, 'IN', now());
                        INSERT INTO fintrack.transaction_entries(user_id, transaction_id, account_id, delta_minor)
                        VALUES ('00000000-0000-0000-0000-000000000001',
                            '00000000-0000-0000-0000-000000000003',
                            '00000000-0000-0000-0000-000000000002', 125000);
                        """);
                connection.commit();
            }
            var flyway = Flyway.configure().dataSource(upgradeDatabase.getJdbcUrl(), upgradeDatabase.getUsername(),
                    upgradeDatabase.getPassword()).defaultSchema("fintrack").load();
            int pending = flyway.info().pending().length;
            assertThat(pending).isPositive();
            assertThat(flyway.migrate().migrationsExecuted).isEqualTo(pending);
            try (var connection = DriverManager.getConnection(upgradeDatabase.getJdbcUrl(),
                    upgradeDatabase.getUsername(), upgradeDatabase.getPassword());
                 var statement = connection.createStatement()) {
                try (var result = statement.executeQuery("""
                        SELECT wallet.wallet_type, balance.balance_minor, entry.delta_minor
                        FROM fintrack.wallets wallet
                        JOIN fintrack.wallet_balances balance ON balance.wallet_id = wallet.id
                        JOIN fintrack.transaction_entries entry ON entry.wallet_id = wallet.id
                        WHERE wallet.id = '00000000-0000-0000-0000-000000000002'
                        """)) {
                    assertThat(result.next()).isTrue();
                    assertThat(result.getString("wallet_type")).isEqualTo("CASH");
                    assertThat(result.getBigDecimal("balance_minor")).isEqualByComparingTo("1125000");
                    assertThat(result.getLong("delta_minor")).isEqualTo(125000);
                    assertThat(result.next()).isFalse();
                }
                try (var result = statement.executeQuery("""
                        SELECT count(*) FROM pg_constraint
                        WHERE connamespace = 'fintrack'::regnamespace AND conname LIKE '%account%'
                        """)) {
                    assertThat(result.next()).isTrue();
                    assertThat(result.getInt(1)).isZero();
                }
            }
            assertThat(flyway.migrate().migrationsExecuted).isZero();
        }
    }

    @Test
    void migratesOnceAndRestartsWithHealthyDatabase() throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            try (var context = new SpringApplicationBuilder(FinanceManagerApplication.class).run(
                    "--spring.profiles.active=dev",
                    "--spring.config.import=",
                    "--spring.data.redis.host=" + REDIS.getHost(),
                    "--spring.data.redis.port=" + REDIS.getMappedPort(6379),
                    "--spring.data.redis.username=",
                    "--spring.data.redis.password=",
                    "--spring.data.redis.ssl.enabled=false",
                    "--app.auth.rate-limit-key-prefix=it-migration:",
                    "--server.port=0",
                    "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                    "--spring.datasource.username=" + POSTGRES.getUsername(),
                    "--spring.datasource.password=" + POSTGRES.getPassword())) {
                var webContext = (ServletWebServerApplicationContext) context;
                int port = webContext.getWebServer().getPort();
                try (var client = HttpClient.newHttpClient()) {
                    for (String path : new String[]{"/actuator/health", "/actuator/health/readiness",
                            "/swagger-ui/index.html", "/v3/api-docs"}) {
                        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
                        assertThat(client.send(request, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
                    }
                }
                var flyway = context.getBean(Flyway.class);
                assertThat(flyway.info().pending()).isEmpty();
                assertThat(flyway.migrate().migrationsExecuted).isZero();
                try (var connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                        POSTGRES.getPassword());
                     var statement = connection.createStatement();
                     var result = statement.executeQuery(
                             "SELECT count(*) FROM fintrack.flyway_schema_history WHERE version IS NOT NULL AND success")) {
                    assertThat(result.next()).isTrue();
                    // all() also lists Flyway's unversioned schema-creation marker; compare versioned migrations only.
                    assertThat(result.getInt(1)).isEqualTo((int) java.util.Arrays.stream(flyway.info().applied())
                            .filter(info -> info.getVersion() != null).count());
                }
                try (var connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                        POSTGRES.getPassword());
                     var statement = connection.createStatement()) {
                    var tables = new ArrayList<String>();
                    try (var result = statement.executeQuery("""
                            SELECT table_name FROM information_schema.tables
                            WHERE table_schema = 'fintrack' AND table_type = 'BASE TABLE'
                            AND table_name <> 'flyway_schema_history'
                            """)) {
                        while (result.next()) {
                            tables.add(result.getString(1));
                        }
                    }
                    assertThat(tables).containsExactlyInAnyOrder(
                        "users", "user_preferences", "refresh_sessions","wallets", "categories", "transactions",
                        "transaction_entries", "budgets", "monthly_budgets","verification_challenges", "notification_settings",
                        "notifications", "notification_outbox","budget_notification_state", "notification_finance_events",
                        "daily_notification_schedule", "default_categories","admin_notifications", "notification_devices",
                        "notification_push_outbox", "ai_usage_events");
                    try (var script = getClass().getResourceAsStream("/db/core-schema-smoke.sql")) {
                        assertThat(script).isNotNull();
                        statement.execute(new String(script.readAllBytes(), StandardCharsets.UTF_8));
                    }
                }
            }
        }
    }
}
