package com.tencent.mm.ui.chatting;

public class ChattingUI extends android.app.Activity {
    public ChattingUIFragment fragment;
    public ChattingUIFragment o7() {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) throw new AssertionError("off-main activity read");
        return fragment;
    }
}
