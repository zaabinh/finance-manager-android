package com.example.fintrack.app.analytics.remote;

import retrofit2.Call;
import retrofit2.http.GET;
import retrofit2.http.Query;

public interface AnalyticsApiService {
    @GET("api/v1/analytics")
    Call<AnalyticsResponse> analytics(@Query("month") String month);
}