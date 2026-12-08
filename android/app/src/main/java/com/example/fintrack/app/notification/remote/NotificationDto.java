package com.example.fintrack.app.notification.remote;

import java.util.Map;

public class NotificationDto {
    public String notificationId;
    public String type;
    public String title;
    public String body;
    public String createdAt;
    public String readAt;
    public Long amountMinor;
    public Map<String, Object> target;
}
