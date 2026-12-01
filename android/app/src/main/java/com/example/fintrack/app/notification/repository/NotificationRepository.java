package com.example.fintrack.app.notification.repository;

import com.example.fintrack.app.core.network.ApiCalls;
import com.example.fintrack.app.core.network.RequestHandle;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.notification.remote.MarkNotificationReadRequest;
import com.example.fintrack.app.notification.remote.NotificationApiService;
import com.example.fintrack.app.notification.remote.NotificationDto;
import com.example.fintrack.app.notification.remote.NotificationPageResponse;
import com.example.fintrack.app.notification.remote.NotificationReadAllResponse;
import com.example.fintrack.app.notification.remote.NotificationUnreadCountResponse;
import com.example.fintrack.app.notification.remote.ReadAllNotificationsRequest;

import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** Transport only for notification inbox endpoints; ViewModel owns pagination, snapshot and session state. */
public class NotificationRepository {
    private final NotificationApiService apiService;
    private final Executor delivery;

    public NotificationRepository(NotificationApiService apiService, Executor delivery) {
        this.apiService = apiService;
        this.delivery = delivery;
    }

    public RequestHandle list(int page, int size, String readStatus, Consumer<Resource<NotificationPageResponse>> result) {
        return ApiCalls.enqueueBody(apiService.list(page, size, readStatus), true, delivery, result);
    }

    public RequestHandle unreadCount(Consumer<Resource<NotificationUnreadCountResponse>> result) {
        return ApiCalls.enqueueBody(apiService.unreadCount(), true, delivery, result);
    }

    public RequestHandle detail(String id, Consumer<Resource<NotificationDto>> result) {
        return ApiCalls.enqueueBody(apiService.detail(id), true, delivery, result);
    }

    public RequestHandle markRead(String id, Consumer<Resource<NotificationDto>> result) {
        return ApiCalls.enqueueBody(apiService.markRead(id, new MarkNotificationReadRequest(true)), true, delivery, result);
    }

    public RequestHandle readAll(String throughUtc, Consumer<Resource<NotificationReadAllResponse>> result) {
        return ApiCalls.enqueueBody(apiService.readAll(new ReadAllNotificationsRequest(throughUtc)), true, delivery, result);
    }

    public RequestHandle delete(String id, Consumer<Resource<Void>> result) {
        return ApiCalls.enqueueBody(apiService.delete(id), false, delivery, result);
    }
}
