package com.tencent.mm.ui.chatting;

public class ChattingUIFragment extends com.tencent.mm.ui.MMFragment {
    public String talker;
    public int reads;
    public String getStringExtra(String key) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper() || !"Chat_User".equals(key))
            throw new AssertionError("invalid fragment access");
        reads++;
        return talker;
    }
}
