package android.app;

/** Platform ABI only: retains action flags and cancellation without sending an Android intent. */
public final class PendingIntent {
    public static final int FLAG_UPDATE_CURRENT=0x08000000, FLAG_IMMUTABLE=0x04000000, FLAG_MUTABLE=0x02000000;
    public static final java.util.List<PendingIntent> created=new java.util.concurrent.CopyOnWriteArrayList<>();
    public final int code, flags;
    public final android.content.Intent intent;
    public final android.content.Intent[] stack;
    public volatile boolean cancelled;
    private PendingIntent(int code, android.content.Intent[] stack, int flags) {
        this.code=code;this.stack=stack;this.intent=stack[stack.length-1];this.flags=flags;created.add(this);
    }
    public static PendingIntent getActivities(android.content.Context c,int n,android.content.Intent[] i,int f){return new PendingIntent(n,i,f);}
    public static PendingIntent getBroadcast(android.content.Context c,int n,android.content.Intent i,int f){return new PendingIntent(n,new android.content.Intent[]{i},f);}
    public void cancel(){cancelled=true;}
}
