package com.example.fintrack.ui.finance;

import com.example.fintrack.app.finance.domain.FinanceBook;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.*;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.junit.Assert.*;
import android.content.Context;
import android.content.Intent;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.fintrack.R;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.session.SessionStore;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.finance.data.MockFinanceStore;
import com.example.fintrack.app.transaction.ui.TransactionFormActivity;
import com.example.fintrack.app.budget.ui.BudgetFormActivity;
import com.example.fintrack.app.budget.ui.BudgetListActivity;
import com.example.fintrack.app.transaction.ui.TransactionListActivity;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.Before;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class FinanceFlowTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private SessionStore session;
    private String owner;
    private SessionSnapshot old;
    @Before public void login() {
        session = FintrackApplication.container(context).sessionStore(); old = session.current();
        owner = "finance-flow-" + UUID.randomUUID();
        session.updateProfile(session.login("fixture", "fixture", true, true), owner, "fixture@example.invalid", "Test");
    }
    @After public void restoreSession() throws Exception {
        drain();
        // The store has no unconditional writes: the previous state is restored as a new login (or a cleared one).
        SessionSnapshot restored = session.login(old.accessToken, old.refreshToken, old.setupCompleted, true);
        if (old.loggedIn) session.updateProfile(restored, old.userId, old.email, old.name);
        else session.clear(restored);
        String key = android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256")
                .digest(owner.getBytes(java.nio.charset.StandardCharsets.UTF_8)), android.util.Base64.NO_WRAP | android.util.Base64.URL_SAFE);
        java.io.File file = new java.io.File(context.getNoBackupFilesDir(), "finance/" + key + ".json");
        assertTrue(!file.exists() || file.delete());
    }
    private void drain() throws Exception {
        java.util.concurrent.CountDownLatch idle = new java.util.concurrent.CountDownLatch(1);
        FintrackApplication.container(context).executors().serial().execute(idle::countDown);
        assertTrue(idle.await(20, TimeUnit.SECONDS));
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }
    @Test public void expenseEditAndRotationPreserveTheDraftAndRecalculateBudget() throws Exception {
        MockFinanceStore store = new MockFinanceStore(context, owner);
        long before = store.read().spent(store.read().budget("demo-budget"));
        try (ActivityScenario<TransactionFormActivity> scenario = ActivityScenario.launch(new Intent(context, TransactionFormActivity.class)
                .putExtra(TransactionFormActivity.EXTRA_ID, "demo-expense"))) {
            drain();
            onView(withId(R.id.etAmount)).perform(replaceText("125000"), closeSoftKeyboard());
            scenario.recreate(); drain();
            onView(withId(R.id.etAmount)).check(matches(withText("125.000")));
            onView(withId(R.id.btnSaveTransaction)).perform(click()); drain();
        }
        assertEquals(125_000, store.read().transaction("demo-expense").amount);
        assertEquals(before + 30_000, store.read().spent(store.read().budget("demo-budget")));
    }
    @Test public void aiDraftWithoutWalletStaysUnresolvedAfterRotationAndCannotSave() throws Exception {
        com.example.fintrack.app.ai.remote.TransactionDraft draft = new com.example.fintrack.app.ai.remote.TransactionDraft();
        draft.type = "EXPENSE";
        draft.amountMinor = 10000L;
        draft.categoryId = "food";
        draft.missingFields = java.util.Collections.singletonList("walletId");
        draft.uncertainFields = java.util.Collections.emptyList();
        MockFinanceStore store = new MockFinanceStore(context, owner);
        int before = store.read().snapshot().transactions.size();
        try (ActivityScenario<TransactionFormActivity> scenario = ActivityScenario.launch(
                com.example.fintrack.app.ai.ui.AiDrafts.reviewIntent(context, draft))) {
            drain();
            onView(withId(R.id.tvWalletValue)).check(matches(withText("")));
            scenario.recreate(); drain();
            onView(withId(R.id.tvWalletValue)).check(matches(withText("")));
            onView(withId(R.id.btnSaveTransaction)).perform(click()); drain();
            onView(withId(R.id.feedbackFormError)).check(matches(isDisplayed()));
            assertEquals(before, store.read().snapshot().transactions.size());
        }
    }
    @Test public void manualEntryStillDefaultsToTheCashWallet() throws Exception {
        try (ActivityScenario<TransactionFormActivity> scenario = ActivityScenario.launch(TransactionFormActivity.class)) {
            drain();
            FinanceBook book = new MockFinanceStore(context, owner).read();
            String expected = book.wallet("demo-cash").name + " \u00b7 "
                    + com.example.fintrack.app.finance.ui.FinanceUi.money(book.balance("demo-cash"));
            onView(withId(R.id.tvWalletValue)).check(matches(withText(expected)));
        }
    }
    @Test public void reportMonthSurvivesBudgetListRotationAndCreateNavigation() throws Exception {
        String month = "2025-01";
        String label = com.example.fintrack.app.finance.ui.FinanceUi.monthLabel(context, month).toString();
        try (ActivityScenario<BudgetListActivity> scenario = ActivityScenario.launch(
                new Intent(context, BudgetListActivity.class).putExtra(BudgetListActivity.EXTRA_MONTH, month))) {
            drain();
            onView(withId(R.id.tvMonthlySectionMonth)).check(matches(withText(label)));
            scenario.recreate(); drain();
            onView(withId(R.id.tvMonthlySectionMonth)).check(matches(withText(label)));
            onView(withId(R.id.btnAddBudgetHeader)).perform(click()); drain();
            onView(withId(R.id.tvMonthlyBudgetPeriodValue)).check(matches(withText(label)));
            androidx.test.espresso.Espresso.pressBack(); drain();
        }
    }
    @Test public void reportCategoryIsPreservedInBudgetHistoryLabel() throws Exception {
        MockFinanceStore store = new MockFinanceStore(context, owner);
        String categoryName = store.read().category("food").name;
        try (ActivityScenario<com.example.fintrack.app.budget.ui.BudgetDetailActivity> scenario = ActivityScenario.launch(
                new Intent(context, com.example.fintrack.app.budget.ui.BudgetDetailActivity.class)
                        .putExtra(com.example.fintrack.app.budget.ui.BudgetDetailActivity.EXTRA_MONTHLY_ID, "demo-monthly-budget")
                        .putExtra(com.example.fintrack.app.budget.ui.BudgetDetailActivity.EXTRA_CATEGORY_ID, "food"))) {
            drain();
            onView(withId(R.id.btnBudgetHistory)).check(matches(withText(context.getString(
                    R.string.budget_view_category_history, categoryName))));
        }
    }
    @Test public void budgetEditSavesAndRejectsZeroAmount() throws Exception {
        try (ActivityScenario<BudgetFormActivity> scenario = ActivityScenario.launch(new Intent(context, BudgetFormActivity.class)
                .putExtra(BudgetFormActivity.EXTRA_ID, "demo-budget"))) {
            drain();
            onView(withId(R.id.etAmount)).perform(replaceText("0"), closeSoftKeyboard());
            onView(withId(R.id.btnSaveBudget)).perform(click());
            onView(withId(R.id.tvAmountError)).check(matches(isDisplayed()));
            onView(withId(R.id.etAmount)).perform(replaceText("4500000"), closeSoftKeyboard());
            onView(withId(R.id.btnSaveBudget)).perform(click()); drain();
        }
        assertEquals(4_500_000, new MockFinanceStore(context, owner).read().budget("demo-budget").limit);
    }
    @Test public void rotationDuringInitialLoadStillPopulatesTheEditForm() throws Exception {
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        FintrackApplication.container(context).executors().serial().execute(() -> {
            try { release.await(20, TimeUnit.SECONDS); } catch (InterruptedException error) { Thread.currentThread().interrupt(); }
        });
        try (ActivityScenario<BudgetFormActivity> scenario = ActivityScenario.launch(new Intent(context, BudgetFormActivity.class)
                .putExtra(BudgetFormActivity.EXTRA_ID, "demo-budget"))) {
            scenario.recreate(); release.countDown(); drain();
            onView(withId(R.id.etAmount)).check(matches(withText("3.000.000")));
        } finally { release.countDown(); }
    }
    @Test public void sameWalletTransferIsPreventedInPickerAndMissingDestinationCannotBeSaved() throws Exception {
        try (ActivityScenario<TransactionFormActivity> scenario = ActivityScenario.launch(TransactionFormActivity.class)) {
            drain();
            onView(withId(R.id.btnTypeTransfer)).perform(click());
            onView(withId(R.id.fieldDestinationWallet)).perform(scrollTo(), click());
            onView(withText("Tiền mặt")).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).check(doesNotExist());
            onView(withId(R.id.btnPickerClose)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).perform(click());
            onView(withId(R.id.etAmount)).perform(scrollTo(), replaceText("10000"), closeSoftKeyboard());
            onView(withId(R.id.btnSaveTransaction)).perform(click()); drain();
            assertEquals(2, new MockFinanceStore(context, owner).read().snapshot().transactions.size());
        }
    }
    @Test public void transactionListOpensDetailAndDeleteReversesTheExpense() throws Exception {
        try (ActivityScenario<TransactionListActivity> scenario = ActivityScenario.launch(TransactionListActivity.class)) {
            drain();
            onView(withText("Quán cà phê")).perform(click()); drain();
            onView(withId(R.id.tvDetailAmount)).check(matches(withText("−95.000 đ")));
            onView(withId(R.id.btnDeleteTransaction)).perform(click());
            onView(withId(android.R.id.button1)).perform(click()); drain();
            FinanceBook book = new MockFinanceStore(context, owner).read();
            assertEquals("VOIDED", book.transaction("demo-expense").status);
            assertEquals(0, book.spent(book.budget("demo-budget")));
        }
    }
    @Test public void budgetListOpensDetailAndDeletingBudgetKeepsTransactions() throws Exception {
        try (ActivityScenario<BudgetListActivity> scenario = ActivityScenario.launch(BudgetListActivity.class)) {
            drain();
            onView(withId(R.id.cardCurrentMonthSummary)).perform(click()); drain();
            onView(withId(R.id.tvDetailSpentAmount)).check(matches(withText("95.000 đ")));
            onView(withId(R.id.cardBudget)).perform(click());
            onView(withText(R.string.budget_category_remove)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).perform(click());
            onView(withId(android.R.id.button1)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).perform(click()); drain();
            FinanceBook book = new MockFinanceStore(context, owner).read();
            assertNotNull(book.budget("demo-budget").archivedAt);
            assertEquals(2, book.snapshot().transactions.size());
        }
    }
}
