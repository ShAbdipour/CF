package com.creditfraudee.models;

import java.time.LocalDateTime;
import java.util.Objects;

public class ActivityLog {
    private Long id;
    private Long userId;
    private String username;
    private String action;
    private String entity;
    private String entityId;
    private String details;
    private String ipAddress;
    private String userAgent;
    private LogLevel level;
    private LocalDateTime timestamp;
    private String sessionId;
    private boolean successful;
    private String errorMessage;
    private Long duration; // in milliseconds

    public enum LogLevel {
        INFO("اطلاعات"),
        WARNING("هشدار"),
        ERROR("خطا"),
        CRITICAL("بحرانی"),
        DEBUG("دیباگ"),
        AUDIT("حسابرسی");

        private final String persianName;

        LogLevel(String persianName) {
            this.persianName = persianName;
        }

        public String getPersianName() {
            return persianName;
        }
    }

    // Constructors
    public ActivityLog() {
        this.timestamp = LocalDateTime.now();
        this.level = LogLevel.INFO;
        this.successful = true;
    }

    public ActivityLog(Long userId, String action, String entity) {
        this();
        this.userId = userId;
        this.action = action;
        this.entity = entity;
    }

    public ActivityLog(String username, String action, String details) {
        this();
        this.username = username;
        this.action = action;
        this.details = details;
    }

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public String getEntity() { return entity; }
    public void setEntity(String entity) { this.entity = entity; }

    public String getEntityId() { return entityId; }
    public void setEntityId(String entityId) { this.entityId = entityId; }

    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }

    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }

    public String getUserAgent() { return userAgent; }
    public void setUserAgent(String userAgent) { this.userAgent = userAgent; }

    public LogLevel getLevel() { return level; }
    public void setLevel(LogLevel level) { this.level = level; }

    public LocalDateTime getTimestamp() { return timestamp; }
    public void setTimestamp(LocalDateTime timestamp) { this.timestamp = timestamp; }

    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }

    public boolean isSuccessful() { return successful; }
    public void setSuccessful(boolean successful) { this.successful = successful; }

    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }

    public Long getDuration() { return duration; }
    public void setDuration(Long duration) { this.duration = duration; }

    // Helper methods
    public String getActionPersian() {
        if (action == null) return "";
        switch (action.toLowerCase()) {
            case "login": return "ورود";
            case "logout": return "خروج";
            case "create": return "ایجاد";
            case "update": return "بروزرسانی";
            case "delete": return "حذف";
            case "view": return "مشاهده";
            case "export": return "خروجی";
            case "import": return "وارد کردن";
            case "analyze": return "تحلیل";
            default: return action;
        }
    }

    public String getEntityPersian() {
        if (entity == null) return "";
        switch (entity.toLowerCase()) {
            case "user": return "کاربر";
            case "transaction": return "تراکنش";
            case "customer": return "مشتری";
            case "report": return "گزارش";
            case "setting": return "تنظیمات";
            default: return entity;
        }
    }

    public boolean isRecent() {
        return timestamp.isAfter(LocalDateTime.now().minusHours(24));
    }

    public String getDurationDisplay() {
        if (duration == null) return "";
        if (duration < 1000) {
            return duration + " ms";
        } else if (duration < 60000) {
            return String.format("%.2f s", duration / 1000.0);
        } else {
            return String.format("%.2f min", duration / 60000.0);
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ActivityLog that = (ActivityLog) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "ActivityLog{" +
                "id=" + id +
                ", userId=" + userId +
                ", username='" + username + '\'' +
                ", action='" + action + '\'' +
                ", entity='" + entity + '\'' +
                ", level=" + level +
                ", timestamp=" + timestamp +
                '}';
    }
}