package com.example.fintrack.app.analytics.repository;

import com.example.fintrack.app.analytics.remote.AnalyticsApiService;
import com.example.fintrack.app.analytics.remote.AnalyticsResponse;
import com.example.fintrack.app.core.error.AppError;
import com.example.fintrack.app.core.network.ApiCalls;
import com.example.fintrack.app.core.network.RequestHandle;
import com.example.fintrack.app.core.network.Resource;

import java.util.concurrent.Executor;
import java.util.function.Consumer;

public class AnalyticsRepository {
    private final AnalyticsApiService apiService;
    private final Executor delivery;

    public AnalyticsRepository(AnalyticsApiService apiService, Executor delivery) {
        this.apiService = apiService;
        this.delivery = delivery;
    }

    public RequestHandle analytics(String month, Consumer<Resource<AnalyticsResponse>> result) {
        return ApiCalls.enqueueBody(apiService.analytics(month), true, delivery, response -> {
            AnalyticsResponse body = response.getData();

            if (response.getStatus() == Resource.Status.SUCCESS && !isValid(body)) {
                result.accept(Resource.error(new AppError(AppError.Category.HTTP,
                        null, "LOCAL_MISSING_DATA", null, null, null), null));
                return;
            }

            result.accept(response);
        });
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