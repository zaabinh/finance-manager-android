package com.example.fintrack.app.analytics.repository;

import com.example.fintrack.app.analytics.mock.MockAnalyticsAggregator;
import com.example.fintrack.app.analytics.remote.AnalyticsApiService;
import com.example.fintrack.app.analytics.remote.AnalyticsResponse;
import com.example.fintrack.app.core.di.AppExecutors;
import com.example.fintrack.app.core.error.AppError;
import com.example.fintrack.app.core.network.ApiCalls;
import com.example.fintrack.app.core.network.RequestHandle;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.session.SessionStore;
import com.example.fintrack.app.finance.data.FinanceRepository;
import com.example.fintrack.app.finance.domain.FinanceBook;

import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;

public class AnalyticsRepository {

    private final AnalyticsApiService apiService;
    private final Executor delivery;

    private final SessionStore sessionStore;
    private final Function<SessionSnapshot, FinanceRepository> mockFinance;
    private final AppExecutors executors;

    public AnalyticsRepository(
            AnalyticsApiService apiService, Executor delivery) {

        this.apiService = apiService;
        this.delivery = delivery;

        this.sessionStore = null;
        this.mockFinance = null;
        this.executors = null;
    }

    public AnalyticsRepository(
            SessionStore sessionStore,
            Function<SessionSnapshot, FinanceRepository> mockFinance,
            AppExecutors executors) {

        this.apiService = null;
        this.delivery = executors.main();

        this.sessionStore = sessionStore;
        this.mockFinance = mockFinance;
        this.executors = executors;
    }

    public RequestHandle analytics(
            String month, Consumer<Resource<AnalyticsResponse>> result) {

        if (mockFinance != null) {
            return mockAnalytics(month, result);
        }

        return ApiCalls.enqueueBody(
                apiService.analytics(month), true, delivery,
                response -> deliver(response, result));
    }

    private RequestHandle mockAnalytics(
            String month, Consumer<Resource<AnalyticsResponse>> callback) {

        SessionSnapshot origin = sessionStore.current();
        AtomicBoolean canceled = new AtomicBoolean(false);

        executors.serial().execute(() -> {

            if (canceled.get()) return;

            Resource<AnalyticsResponse> result;

            try {

                if (!sessionStore.isCurrent(origin)) {
                    result = Resource.error(
                            AppError.sessionExpired(), null);
                } else {

                    FinanceBook book = mockFinance.apply(origin).read();

                    AnalyticsResponse response =
                            MockAnalyticsAggregator.build(
                                    book, month, System.currentTimeMillis());

                    result = Resource.success(response);
                }

            } catch (Exception failure) {
                result = Resource.error(
                        FinanceRepository.error(failure), null);
            }

            Resource<AnalyticsResponse> terminal = result;

            delivery.execute(() -> {

                if (canceled.get()) return;

                if (!sessionStore.isCurrent(origin)) {
                    callback.accept(Resource.error(
                            AppError.sessionExpired(), null));
                    return;
                }

                deliver(terminal, callback);
            });
        });

        return () -> canceled.set(true);
    }

    private void deliver(
            Resource<AnalyticsResponse> response,
            Consumer<Resource<AnalyticsResponse>> result) {

        AnalyticsResponse body = response.getData();

        if (response.getStatus() == Resource.Status.SUCCESS
                && !isValid(body)) {

            result.accept(Resource.error(
                    new AppError(AppError.Category.HTTP,
                            null, "LOCAL_MISSING_DATA",
                            null, null, null), null));

            return;
        }

        result.accept(response);
    }

    private boolean isValid(AnalyticsResponse body) {
        return body != null
                && body.month != null
                && body.timeZone != null
                && body.currencyCode != null
                && body.snapshotAt != null
                && body.monthlyFlow != null
                && body.categories != null
                && body.weeks != null
                && body.budgets != null
                && (body.comparison == null
                || (body.comparison.previousMonth != null
                && body.comparison.previousFlow != null));
    }
}