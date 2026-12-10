package android.app;
public final class Notification {
    public static final int PRIORITY_HIGH=1,DEFAULT_ALL=-1;
    public CharSequence title,body,ticker;
    public PendingIntent intent;
    public boolean autoCancel;
    public int icon;
    public String channel;
    public static final class Builder {
        private final Notification n=new Notification();
        public Builder(android.content.Context context,String channel) { n.channel=channel; }
        public Builder setSmallIcon(int value) { n.icon=value;return this; }
        public Builder setContentTitle(CharSequence value) { n.title=value;return this; }
        public Builder setContentText(CharSequence value) { n.body=value;return this; }
        public Builder setTicker(CharSequence value) { n.ticker=value;return this; }
        public Builder setAutoCancel(boolean value) { n.autoCancel=value;return this; }
        public Builder setWhen(long value) { return this; }
        public Builder setShowWhen(boolean value) { return this; }
        public Builder setPriority(int value) { return this; }
        public Builder setDefaults(int value) { return this; }
        public Builder setContentIntent(PendingIntent value) { n.intent=value;return this; }
        public Notification build() { return n; }
    }
}
