package v51;

/** Constructor and queue shape only. This fixture never creates or sends a real message. */
public class r0 extends com.tencent.mm.modelbase.m1 {
    public static volatile Runnable onConstruct;
    public static int constructs;
    public final String room, text, extra;
    public final int type, flag;
    public final long time;
    public final Object source;

    public r0(String room, String text, int type, int flag, long time, String extra) {
        this(room, text, type, flag, time, null, extra);
    }
    public r0(String room, String text, int type, int flag, Object source, String extra) {
        this(room, text, type, flag, 0L, source, extra);
    }
    private r0(String room, String text, int type, int flag, long time, Object source, String extra) {
        this.room = room; this.text = text; this.type = type; this.flag = flag;
        this.time = time; this.source = source; this.extra = extra;
        constructs++;
        Runnable after = onConstruct;
        if (after != null) after.run();
    }
}
