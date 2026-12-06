package com.fintrack.api;

import static org.assertj.core.api.Assertions.*;
import com.fintrack.api.dto.response.analytics.AnalyticsResponse.*;
import com.fintrack.api.repository.AnalyticsRepository;
import com.fintrack.api.repository.BudgetRepository;
import com.fintrack.api.repository.CategoryRepository;
import com.fintrack.api.repository.DashboardRepository;
import com.fintrack.api.service.analytics.AnalyticsService;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.YearMonth;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

class AnalyticsPostgresIT {
    static PostgreSQLContainer<?> postgres;
    static JdbcTemplate jdbc;
    static TransactionTemplate writes;
    static BudgetRepository budgets;
    static AnalyticsService service;
    static Instant snapshotAt;
    UUID user, cash, savings, food, shopping, income;

    @BeforeAll static void start() {
        String url = System.getenv("FINANCE_TEST_JDBC_URL");
        DriverManagerDataSource dataSource;
        if (url != null && !url.isBlank()) {
            dataSource = new DriverManagerDataSource(url,
                    System.getenv("FINANCE_TEST_DB_USER"), System.getenv("FINANCE_TEST_DB_PASSWORD"));
        } else {
            postgres = new PostgreSQLContainer<>("postgres:17.7");
            postgres.start();
            dataSource = new DriverManagerDataSource(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        }
        Flyway.configure().dataSource(dataSource).defaultSchema("fintrack").load().migrate();
        jdbc = new JdbcTemplate(dataSource);
        var manager = new JdbcTransactionManager(dataSource);
        writes = new TransactionTemplate(manager);
        budgets = new BudgetRepository(jdbc);
        var dashboard = new DashboardRepository(jdbc) {
            @Override
            public Profile profile(UUID user) {
                var actual = super.profile(user);

                return new Profile(
                        actual.displayName(),
                        actual.zone(),
                        snapshotAt);
            }
        };

        var factory = new ProxyFactory(new AnalyticsService(
                new AnalyticsRepository(jdbc),
                dashboard,
                budgets,
                new CategoryRepository(jdbc)));
        factory.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        service = (AnalyticsService) factory.getProxy();
    }

    @AfterAll static void stop() {
        if (postgres != null) postgres.stop();
    }

    @BeforeEach void fixtures() {
        snapshotAt = Instant.parse("2027-02-05T00:00:00Z");
        user = owner();
        jdbc.update("INSERT INTO fintrack.user_preferences(user_id,display_name,time_zone) VALUES (?,'Analytics An','Asia/Ho_Chi_Minh')", user);
        jdbc.update("INSERT INTO fintrack.notification_settings(user_id,notifications_enabled,budget_alert_threshold_percent) VALUES (?,false,80)", user);
        cash = wallet(user, "CASH");
        savings = wallet(user, "SAVINGS");
        food = category(user, "EXPENSE");
        shopping = category(user, "EXPENSE");
        income = category(user, "INCOME");
    }

    @Test void aggregatesPostedTransactionsAndExcludesTransfersAndVoids() {
        post(user, cash, income, "INCOME", 15_000_000, "2026-12-02T00:00:00Z", false);
        post(user, cash, food, "EXPENSE", 4_000_000, "2026-12-03T00:00:00Z", false);
        post(user, savings, shopping, "EXPENSE", 6_000_000, "2026-12-16T00:00:00Z", false);
        post(user, cash, food, "EXPENSE", 2_000_000, "2026-12-04T00:00:00Z", true);
        transfer(1_000_000);
        jdbc.update("UPDATE fintrack.categories SET archived_at=now() WHERE id=?", shopping);
        jdbc.update("UPDATE fintrack.wallets SET archived_at=now() WHERE id=?", savings);

        var result = service.get(user, "2026-12");

        assertThat(result.monthlyFlow().incomeMinor()).isEqualTo(15_000_000);
        assertThat(result.monthlyFlow().expenseMinor()).isEqualTo(10_000_000);
        assertThat(result.monthlyFlow().netDifferenceMinor()).isEqualTo(5_000_000);
        assertThat(result.categories()).extracting(CategoryExpense::amountMinor)
                .containsExactly(6_000_000L, 4_000_000L);
        assertThat(result.categories().getFirst().archived()).isTrue();
        assertThat(result.categories().getFirst().sharePercent()).isEqualByComparingTo("60.00");
        assertThat(result.weeks()).extracting(WeekExpense::amountMinor)
                .containsExactly(4_000_000L, 0L, 6_000_000L, 0L, 0L);
        assertThat(result.peakWeekNumber()).isEqualTo(3);
    }

    @Test void respectsLocalMonthAndWeekBoundaries() {
        post(user, cash, food, "EXPENSE", 10, "2026-11-30T16:59:59Z", false);
        post(user, cash, food, "EXPENSE", 20, "2026-11-30T17:00:00Z", false);
        post(user, cash, food, "EXPENSE", 30, "2026-12-07T16:59:59Z", false);
        post(user, cash, food, "EXPENSE", 40, "2026-12-07T17:00:00Z", false);
        post(user, cash, food, "EXPENSE", 50, "2026-12-31T16:59:59Z", false);
        post(user, cash, food, "EXPENSE", 60, "2026-12-31T17:00:00Z", false);

        var result = service.get(user, "2026-12");

        assertThat(result.monthlyFlow().expenseMinor()).isEqualTo(140);
        assertThat(result.weeks()).extracting(WeekExpense::amountMinor)
                .containsExactly(50L, 40L, 0L, 0L, 50L);
        assertThat(result.peakWeekNumber()).isEqualTo(1);
        assertThat(result.comparison().previousFlow().expenseMinor()).isEqualTo(10);
        assertThat(result.comparison().expenseChangePercent()).isEqualByComparingTo("1300.00");

        var next = service.get(user, "2027-01");
        assertThat(next.monthlyFlow().expenseMinor()).isEqualTo(60);
        assertThat(next.comparison().previousMonth()).isEqualTo("2026-12");
        assertThat(next.comparison().previousFlow().expenseMinor()).isEqualTo(140);
    }

    @Test void handlesDaylightSavingTime() {
        jdbc.update("UPDATE fintrack.user_preferences SET time_zone='America/New_York' WHERE user_id=?", user);
        post(user, cash, food, "EXPENSE", 10, "2026-03-01T04:59:59Z", false);
        post(user, cash, food, "EXPENSE", 20, "2026-03-01T05:00:00Z", false);
        post(user, cash, food, "EXPENSE", 30, "2026-04-01T03:59:59Z", false);
        post(user, cash, food, "EXPENSE", 40, "2026-04-01T04:00:00Z", false);

        var result = service.get(user, "2026-03");

        assertThat(result.monthlyFlow().expenseMinor()).isEqualTo(50);
        assertThat(result.weeks()).extracting(WeekExpense::amountMinor)
                .containsExactly(20L, 0L, 0L, 0L, 30L);
        assertThat(result.peakWeekNumber()).isEqualTo(5);
    }

    @Test void budgetRiskMatchesSpendingAndExcludesArchivedBudgets() {
        UUID parent = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 12);
        jdbc.update("INSERT INTO fintrack.monthly_budgets(id,user_id,month) VALUES (?,?,?)",
                parent, user, month.atDay(1));
        UUID foodBudget = budgets.create(user, parent, food, month, 100);
        UUID shoppingBudget = budgets.create(user, parent, shopping, month, 100);
        post(user, cash, food, "EXPENSE", 120, "2026-12-03T00:00:00Z", false);
        post(user, cash, shopping, "EXPENSE", 80, "2026-12-04T00:00:00Z", false);

        var result = service.get(user, "2026-12");

        assertThat(result.budgets()).extracting(BudgetItem::status)
                .containsExactly("EXCEEDED", "WARNING");
        assertThat(result.budgets().getFirst().budgetId()).isEqualTo(foodBudget);
        assertThat(result.budgets().getFirst().usagePercent()).isEqualByComparingTo("120.00");
        assertThat(result.budgets().getFirst().remainingMinor()).isEqualTo(-20);
        assertThat(result.budgets().get(1).usagePercent()).isEqualByComparingTo("80.00");

        jdbc.update("UPDATE fintrack.budgets SET archived_at=now() WHERE id=?", shoppingBudget);
        assertThat(service.get(user, "2026-12").budgets()).hasSize(1);
        jdbc.update("UPDATE fintrack.monthly_budgets SET archived_at=now() WHERE id=?", parent);
        assertThat(service.get(user, "2026-12").budgets()).isEmpty();
    }

    @Test void isolatesUsersAndReturnsRealEmptyValues() {
        post(user, cash, food, "EXPENSE", 500_000, "2026-12-03T00:00:00Z", false);
        UUID other = owner();
        UUID otherWallet = wallet(other, "CASH");
        UUID otherCategory = category(other, "EXPENSE");
        post(other, otherWallet, otherCategory, "EXPENSE", 100_000, "2026-12-03T00:00:00Z", false);

        assertThat(service.get(user, "2026-12").monthlyFlow().expenseMinor()).isEqualTo(500_000);
        assertThat(service.get(other, "2026-12").monthlyFlow().expenseMinor()).isEqualTo(100_000);
        assertThat(service.get(other, "2026-12").categories())
                .extracting(CategoryExpense::categoryId).containsExactly(otherCategory);

        var empty = service.get(owner(), "2026-12");

        assertThat(empty.monthlyFlow().incomeMinor()).isZero();
        assertThat(empty.monthlyFlow().expenseMinor()).isZero();
        assertThat(empty.categories()).isEmpty();
        assertThat(empty.budgets()).isEmpty();
        assertThat(empty.peakWeekNumber()).isNull();
        assertThat(empty.weeks()).allSatisfy(week -> assertThat(week.amountMinor()).isZero());
    }

    @Test void comparesMonthToDateAndExcludesFutureTransactions() {
        snapshotAt = Instant.parse("2026-12-05T03:30:00Z");

        YearMonth month = YearMonth.of(2026, 12);

        UUID parent = UUID.randomUUID();

        jdbc.update("""
            INSERT INTO fintrack.monthly_budgets(id,user_id,month)
            VALUES (?,?,?)
            """, parent, user, month.atDay(1));

        UUID budgetId = budgets.create(
                user, parent, food, month, 1_000_000);

        post(user, cash, income, "INCOME",
                2_000_000, "2026-12-02T00:00:00Z", false);

        post(user, cash, food, "EXPENSE",
                800_000, "2026-12-03T00:00:00Z", false);

        post(user, cash, food, "EXPENSE",
                700_000, "2026-12-15T00:00:00Z", false);

        post(user, cash, income, "INCOME",
                3_000_000, "2026-12-20T00:00:00Z", false);

        post(user, cash, income, "INCOME",
                1_000_000, "2026-11-02T00:00:00Z", false);

        post(user, cash, food, "EXPENSE",
                400_000, "2026-11-03T00:00:00Z", false);

        post(user, cash, food, "EXPENSE",
                1_000_000, "2026-11-15T00:00:00Z", false);

        var result = service.get(user, "2026-12");

        assertThat(result.currentMonth()).isTrue();

        assertThat(result.monthlyFlow().incomeMinor())
                .isEqualTo(2_000_000);

        assertThat(result.monthlyFlow().expenseMinor())
                .isEqualTo(800_000);

        assertThat(result.monthlyFlow().netDifferenceMinor())
                .isEqualTo(1_200_000);

        assertThat(result.comparison().previousMonth())
                .isEqualTo("2026-11");

        assertThat(result.comparison().previousFlow().incomeMinor())
                .isEqualTo(1_000_000);

        assertThat(result.comparison().previousFlow().expenseMinor())
                .isEqualTo(400_000);

        assertThat(result.comparison().incomeChangePercent())
                .isEqualByComparingTo("100.00");

        assertThat(result.comparison().expenseChangePercent())
                .isEqualByComparingTo("100.00");

        assertThat(result.categories()).hasSize(1);

        assertThat(result.categories().getFirst().amountMinor())
                .isEqualTo(800_000);

        assertThat(result.categories().getFirst().sharePercent())
                .isEqualByComparingTo("100.00");

        assertThat(result.weeks()).extracting(WeekExpense::amountMinor)
                .containsExactly(800_000L, 0L, 0L, 0L, 0L);

        assertThat(result.peakWeekNumber()).isEqualTo(1);

        assertThat(result.budgets()).hasSize(1);

        var budget = result.budgets().getFirst();

        assertThat(budget.budgetId()).isEqualTo(budgetId);
        assertThat(budget.spentMinor()).isEqualTo(800_000);
        assertThat(budget.remainingMinor()).isEqualTo(200_000);
        assertThat(budget.usagePercent()).isEqualByComparingTo("80.00");
        assertThat(budget.status()).isEqualTo("WARNING");
    }

    @Test void excludesTransactionsFromFutureMonth() {
        snapshotAt = Instant.parse("2026-12-05T00:00:00Z");

        post(user, cash, food, "EXPENSE",
                500_000, "2027-01-03T00:00:00Z", false);

        var result = service.get(user, "2027-01");

        assertThat(result.currentMonth()).isFalse();

        assertThat(result.monthlyFlow().incomeMinor()).isZero();
        assertThat(result.monthlyFlow().expenseMinor()).isZero();
        assertThat(result.monthlyFlow().netDifferenceMinor()).isZero();

        assertThat(result.comparison()).isNull();
        assertThat(result.categories()).isEmpty();
        assertThat(result.peakWeekNumber()).isNull();

        assertThat(result.weeks()).allSatisfy(week ->
                assertThat(week.amountMinor()).isZero());
    }

    private UUID owner() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO fintrack.users(id,username,email,password_hash) VALUES (?,?,?,'test-only')",
                id, "analytics-" + id, id + "@analytics.test");
        return id;
    }

    private UUID wallet(UUID owner, String type) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO fintrack.wallets(id,user_id,name,wallet_type,opening_balance_minor,include_in_assets) VALUES (?,?,?,?,?,?)",
                id, owner, "Wallet-" + id, type, 20_000_000L, true);
        return id;
    }

    private UUID category(UUID owner, String type) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO fintrack.categories(id,user_id,name,category_type) VALUES (?,?,?,?)",
                id, owner, "Category-" + id, type);
        return id;
    }

    private void post(UUID owner, UUID wallet, UUID category, String type, long amount, String at, boolean voided) {
        UUID id = UUID.randomUUID();
        writes.executeWithoutResult(status -> {
            jdbc.update("INSERT INTO fintrack.transactions(id,user_id,category_id,transaction_type,amount_minor,occurred_at,status,voided_at) VALUES (?,?,?,?,?,?,?,?)",
                    id, owner, category, type, amount, Timestamp.from(Instant.parse(at)),
                    voided ? "VOIDED" : "POSTED", voided ? Timestamp.from(Instant.now()) : null);
            jdbc.update("INSERT INTO fintrack.transaction_entries(user_id,transaction_id,wallet_id,delta_minor) VALUES (?,?,?,?)",
                    owner, id, wallet, "EXPENSE".equals(type) ? -amount : amount);
        });
    }

    private void transfer(long amount) {
        writes.executeWithoutResult(status -> {
            UUID id = UUID.randomUUID();
            jdbc.update("INSERT INTO fintrack.transactions(id,user_id,transaction_type,amount_minor,occurred_at) VALUES (?,?,'TRANSFER',?,'2026-12-10T00:00:00Z')",
                    id, user, amount);
            jdbc.update("INSERT INTO fintrack.transaction_entries(user_id,transaction_id,wallet_id,delta_minor) VALUES (?,?,?,?),(?,?,?,?)",
                    user, id, cash, -amount, user, id, savings, amount);
        });
    }
}