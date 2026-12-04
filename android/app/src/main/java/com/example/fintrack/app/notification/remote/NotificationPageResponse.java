package com.example.fintrack.app.notification.remote;

import java.util.List;

public class NotificationPageResponse {
    public List<NotificationDto> items;
    public int page;
    public long totalPages;
    public long unreadCount;
    public String snapshotAt;
}
