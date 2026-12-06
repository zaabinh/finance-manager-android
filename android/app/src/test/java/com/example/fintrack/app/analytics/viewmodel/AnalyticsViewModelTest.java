package com.example.fintrack.app.analytics.viewmodel;

import com.example.fintrack.app.analytics.remote.AnalyticsApiService;
import com.example.fintrack.app.analytics.remote.AnalyticsResponse;
import com.example.fintrack.app.analytics.repository.AnalyticsRepository;
import com.example.fintrack.app.core.error.AppError;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.session.SessionStore;
import com.example.fintrack.app.testing.FakeApi;
import com.example.fintrack.app.testing.FakeSessionStorage;
import com.example.fintrack.app.testing.InstantLiveData;
import com.example.fintrack.app.testing.StubCall;

import org.junit.Rule;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;

import static org.junit.Assert.*;

public class AnalyticsViewModelTest {

    @Rule
    public final InstantLiveData instantLiveData = new InstantLiveData();

    private final SessionStore store =
            new SessionStore(new FakeSessionStorage());

    private final FakeApi api = new FakeApi();

    private final AnalyticsRepository repository =
            new AnalyticsRepository(
                    api.create(AnalyticsApiService.class),
                    Runnable::run);

    private final AnalyticsViewModel model =
            new AnalyticsViewModel(repository, store);

    @Test
    public void loadSetsLoadingState() {
        loggedIn("a1");

        model.load("2026-12");

        assertEquals(Resource.Status.LOADING, state().getStatus());
        assertEquals("2026-12", model.selectedMonth());
        assertNull(state().getData());
        assertEquals(1, api.count("analytics"));
        assertEquals("2026-12", requestedMonth(0));
    }

    @Test
    public void loadDeliversServerResponseUnchanged() {
        loggedIn("a1");

        AnalyticsResponse body = report("2026-12");

        model.load("2026-12");
        call(0).succeed(body);

        assertEquals(Resource.Status.SUCCESS, state().getStatus());
        assertSame(body, state().getData());
        assertEquals("2026-12", model.selectedMonth());
        assertEquals(10_200_000L,
                state().getData().monthlyFlow.netDifferenceMinor);
    }

    @Test
    public void defaultLoadUsesMonthReturnedByServer() {
        loggedIn("a1");

        model.load(null);

        assertNull(requestedMonth(0));

        call(0).succeed(report("2026-12"));

        assertEquals(Resource.Status.SUCCESS, state().getStatus());
        assertEquals("2026-12", model.selectedMonth());
    }

    @Test
    public void refreshKeepsSelectedMonth() {
        loggedIn("a1");

        model.load("2026-10");
        call(0).succeed(report("2026-10"));

        model.refresh();

        assertEquals(Resource.Status.LOADING, state().getStatus());
        assertEquals("2026-10", requestedMonth(1));

        call(1).succeed(report("2026-10"));

        assertEquals(Resource.Status.SUCCESS, state().getStatus());
        assertEquals("2026-10", model.selectedMonth());
    }

    @Test
    public void refreshUsesResolvedDefaultMonth() {
        loggedIn("a1");

        model.load(null);
        call(0).succeed(report("2026-12"));

        model.refresh();

        assertEquals("2026-12", requestedMonth(1));
    }

    @Test
    public void onlyLatestMonthResponseIsDelivered() {
        loggedIn("a1");

        model.load("2026-12");
        model.load("2026-11");

        AnalyticsResponse latest = report("2026-11");

        call(1).succeed(latest);
        call(0).succeed(report("2026-12"));

        assertSame(latest, state().getData());
        assertEquals("2026-11", model.selectedMonth());
    }

    @Test
    public void obsoleteFailureDoesNotReplaceLatestSuccess() {
        loggedIn("a1");

        model.load("2026-12");
        model.load("2026-11");

        AnalyticsResponse latest = report("2026-11");

        call(1).succeed(latest);
        call(0).fail(new IOException("offline"));

        assertEquals(Resource.Status.SUCCESS, state().getStatus());
        assertSame(latest, state().getData());
    }

    @Test
    public void networkFailureProducesTypedError() {
        loggedIn("a1");

        model.load("2026-12");
        call(0).fail(new IOException("offline"));

        assertEquals(Resource.Status.ERROR, state().getStatus());
        assertEquals(AppError.Category.NETWORK,
                state().getError().category);
        assertNull(state().getData());
    }

    @Test
    public void httpFailureProducesTypedError() {
        loggedIn("a1");

        model.load("2026-12");
        call(0).reject(503);

        assertEquals(Resource.Status.ERROR, state().getStatus());
        assertEquals(Integer.valueOf(503),
                state().getError().httpStatus);
        assertNull(state().getData());
    }

    @Test
    public void missingResponseBodyIsRejected() {
        loggedIn("a1");

        model.load("2026-12");
        call(0).succeed(null);

        assertMissingData();
    }

    @Test
    public void incompleteResponseIsRejected() {
        loggedIn("a1");

        model.load("2026-12");
        call(0).succeed(new AnalyticsResponse());

        assertMissingData();
    }

    @Test
    public void nullComparisonIsAccepted() {
        loggedIn("a1");

        AnalyticsResponse body = report("0001-01");

        body.comparison = null;
        body.monthlyFlow.incomeMinor = 0;
        body.monthlyFlow.expenseMinor = 0;
        body.monthlyFlow.netDifferenceMinor = 0;

        model.load("0001-01");
        call(0).succeed(body);

        assertEquals(Resource.Status.SUCCESS, state().getStatus());
        assertNull(state().getData().comparison);
        assertEquals("0001-01", model.selectedMonth());
    }

    @Test
    public void nullComparisonPercentagesAreAccepted() {
        loggedIn("a1");

        AnalyticsResponse body = report("2026-12");

        body.comparison = new AnalyticsResponse.Comparison();
        body.comparison.previousMonth = "2026-11";
        body.comparison.previousFlow =
                new AnalyticsResponse.MonthlyFlow();

        model.load("2026-12");
        call(0).succeed(body);

        assertEquals(Resource.Status.SUCCESS, state().getStatus());
        assertNull(state().getData().comparison.incomeChangePercent);
        assertNull(state().getData().comparison.expenseChangePercent);
    }

    @Test
    public void incompleteComparisonIsRejected() {
        loggedIn("a1");

        AnalyticsResponse body = report("2026-12");
        body.comparison = new AnalyticsResponse.Comparison();

        model.load("2026-12");
        call(0).succeed(body);

        assertMissingData();
    }

    @Test
    public void refreshRecoversAfterFailure() {
        loggedIn("a1");

        model.load("2026-12");
        call(0).fail(new IOException("offline"));

        assertEquals(Resource.Status.ERROR, state().getStatus());

        model.refresh();

        assertEquals(Resource.Status.LOADING, state().getStatus());

        call(1).succeed(report("2026-12"));

        assertEquals(Resource.Status.SUCCESS, state().getStatus());
    }

    @Test
    public void loadWithoutSessionDoesNotCallApi() {
        model.load("2026-12");

        assertExpired();
        assertEquals(0, api.count("analytics"));
    }

    @Test
    public void logoutDuringRequestPreventsDelivery() {
        SessionSnapshot origin = loggedIn("a1");

        model.load("2026-12");

        store.clear(origin);
        call(0).succeed(report("2026-12"));

        assertExpired();
    }

    @Test
    public void oldSessionResponseIsRejectedAfterNewLogin() {
        SessionSnapshot origin = loggedIn("a1");

        model.load("2026-12");

        store.clear(origin);
        loggedIn("a2");

        call(0).succeed(report("2026-12"));

        assertExpired();
    }

    @Test
    public void clearedModelIgnoresSuccessfulResponse() {
        loggedIn("a1");

        model.load("2026-12");
        model.onCleared();

        call(0).succeed(report("2026-12"));

        assertEquals(Resource.Status.LOADING, state().getStatus());
        assertNull(state().getData());
    }

    @Test
    public void clearedModelIgnoresFailedResponse() {
        loggedIn("a1");

        model.load("2026-12");
        model.onCleared();

        call(0).fail(new IOException("offline"));

        assertEquals(Resource.Status.LOADING, state().getStatus());
        assertNull(state().getData());
    }

    private SessionSnapshot loggedIn(String access) {
        SessionSnapshot session = store.login(
                access, "refresh-" + access, true, true);

        store.updateProfile(
                session,
                "user-1",
                "user-1@example.com",
                "Demo User");

        return session;
    }

    private Resource<AnalyticsResponse> state() {
        return model.report().getValue();
    }

    private StubCall<AnalyticsResponse> call(int index) {
        return api.call("analytics", index);
    }

    private String requestedMonth(int index) {
        return api.body("analytics", index);
    }

    private void assertExpired() {
        assertEquals(Resource.Status.ERROR, state().getStatus());
        assertEquals(AppError.SESSION_EXPIRED, state().getError().code);
        assertNull(state().getData());
    }

    private void assertMissingData() {
        assertEquals(Resource.Status.ERROR, state().getStatus());
        assertEquals("LOCAL_MISSING_DATA", state().getError().code);
        assertNull(state().getData());
    }

    private static AnalyticsResponse report(String month) {
        AnalyticsResponse body = new AnalyticsResponse();

        body.month = month;
        body.timeZone = "Asia/Ho_Chi_Minh";
        body.currencyCode = "VND";
        body.snapshotAt = "2026-12-06T09:00:00Z";
        body.currentMonth = "2026-12".equals(month);

        body.monthlyFlow = new AnalyticsResponse.MonthlyFlow();

        body.monthlyFlow.incomeMinor = 15_000_000;
        body.monthlyFlow.expenseMinor = 4_800_000;
        body.monthlyFlow.netDifferenceMinor = 10_200_000;

        body.categories = new ArrayList<>();
        body.weeks = new ArrayList<>();
        body.budgets = new ArrayList<>();

        return body;
    }
}