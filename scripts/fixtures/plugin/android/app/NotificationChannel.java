package android.app;
public final class NotificationChannel {
    public final String id;
    public final int importance;
    public NotificationChannel(String id, CharSequence name, int importance) { this.id=id; this.importance=importance; }
}
