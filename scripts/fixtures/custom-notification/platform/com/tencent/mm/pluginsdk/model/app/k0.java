package com.tencent.mm.pluginsdk.model.app;
public final class k0 {
    public static android.util.Pair M(dx0.r app,String a,String b,String talker,String d,byte[] data,String e,String f,String g,
                                      com.tencent.mm.plugin.msg.MsgIdTalker id,boolean flag,String h,String source){
        if(id.id!=0||!talker.equals(id.talker)||flag)throw new AssertionError("native XML identity contract");
        boolean accepted=com.nice.mm.runtime.NotificationActionFixture.xml(talker,app.xml);
        return android.util.Pair.create(accepted?0:1,accepted?1L:-1L);
    }
}
