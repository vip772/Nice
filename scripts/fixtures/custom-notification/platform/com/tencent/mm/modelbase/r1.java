package com.tencent.mm.modelbase;
public class r1 {
    public boolean h(m1 request,int flags){
        if(flags!=0||!(request instanceof v51.r0 text))throw new AssertionError("foreign notification send request");
        return com.nice.mm.runtime.NotificationActionFixture.text(text.talker,text.text);
    }
}
