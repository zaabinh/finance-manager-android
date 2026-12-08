package com.example.fintrack.app.notification.model;

import java.io.Serializable;
import java.util.Map;

public class NotificationItem implements Serializable {
    private String id;
    private String type;
    private String title;
    private String body;
    private String time;
    private String amount; // optional, e.g. "+300.000 đ"
    private String section; // "Hôm nay", "Hôm qua", "Trước đó"
    private int iconResId;
    private boolean isRead;
    private transient Map<String, Object> target;

    public NotificationItem() {}

    public NotificationItem(String id, String title, String time, String amount, String section, int iconResId, boolean isRead) {
        this(id, null, title, null, time, amount, section, iconResId, isRead, null);
    }

    public NotificationItem(String id, String type, String title, String body, String time, String amount,
                            String section, int iconResId, boolean isRead, Map<String, Object> target) {
        this.id = id;
        this.type = type;
        this.title = title;
        this.body = body;
        this.time = time;
        this.amount = amount;
        this.section = section;
        this.iconResId = iconResId;
        this.isRead = isRead;
        this.target = target;
    }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }
    public Map<String, Object> getTarget() { return target; }
    public void setTarget(Map<String, Object> target) { this.target = target; }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getTime() {
        return time;
    }

    public void setTime(String time) {
        this.time = time;
    }

    public String getAmount() {
        return amount;
    }

    public void setAmount(String amount) {
        this.amount = amount;
    }

    public String getSection() {
        return section;
    }

    public void setSection(String section) {
        this.section = section;
    }

    public int getIconResId() {
        return iconResId;
    }

    public void setIconResId(int iconResId) {
        this.iconResId = iconResId;
    }

    public boolean isRead() {
        return isRead;
    }

    public void setRead(boolean read) {
        isRead = read;
    }
}
