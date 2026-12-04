package com.tencent.mm.ui.chatting.component;
/** Only records callback registration; native dispatch and weak-map cleanup are not emulated. */
public class hm implements ak5.x1 {
    public static boolean fail;
    public static Runnable duringRegister;
    public static final java.util.List<String> sessions = new java.util.ArrayList<>();
    public void w0(String session) {
        if (fail) throw new IllegalArgumentException("Register fixture");
        sessions.add(session);
        if (duringRegister != null) duringRegister.run();
    }
}
