package com.example.fintrack.app.notification.remote;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.Path;
import retrofit2.http.Query;

/**
 * Retrofit contract for {@code /api/v1/notifications}.
 * Responses are direct JSON without the ApiResponse envelope.
 */
public interface NotificationApiService {

    @GET("api/v1/notifications")
    Call<NotificationPageResponse> list(
            @Query("page") int page,
            @Query("size") int size,
            @Query("readStatus") String readStatus);

    @GET("api/v1/notifications/unread-count")
    Call<NotificationUnreadCountResponse> unreadCount();

    @GET("api/v1/notifications/{id}")
    Call<NotificationDto> detail(@Path("id") String id);

    @PATCH("api/v1/notifications/{id}/read")
    Call<NotificationDto> markRead(@Path("id") String id, @Body MarkNotificationReadRequest body);

    @POST("api/v1/notifications/read-all")
    Call<NotificationReadAllResponse> readAll(@Body ReadAllNotificationsRequest body);

    @DELETE("api/v1/notifications/{id}")
    Call<Void> delete(@Path("id") String id);
}
