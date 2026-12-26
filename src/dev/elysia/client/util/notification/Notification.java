package dev.elysia.client.util.notification;

import dev.elysia.client.util.client.SmoothFloat;

public class Notification {

    public enum Type { INFO, SUCCESS, WARNING, ERROR }

    public final String title;
    public final String message;
    public final Type type;
    public final long duration;
    public final long createdAt;

    public final SmoothFloat slide = new SmoothFloat(0f, 14f);
    public final SmoothFloat alpha = new SmoothFloat(0f, 14f);

    public Notification(String title, Type type, long duration) {
        this(title, "", type, duration);
    }

    public Notification(String title, String message, Type type, long duration) {
        this.title = title == null ? "" : title;
        this.message = message == null ? "" : message;
        this.type = type == null ? Type.INFO : type;
        this.duration = Math.max(500L, duration);
        this.createdAt = System.currentTimeMillis();
    }

    public boolean isExpired(long now) {
        return now - createdAt >= duration;
    }

    public int accentColor() {
        switch (type) {
            case SUCCESS: return 0xFF55D98A;
            case WARNING: return 0xFFF2C14E;
            case ERROR:   return 0xFFE06C6C;
            case INFO:
            default:      return 0xFFFFFFFF;
        }
    }
}