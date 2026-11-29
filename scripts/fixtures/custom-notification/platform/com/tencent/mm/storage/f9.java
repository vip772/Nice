package com.tencent.mm.storage;
public class f9 {
    public String Za(String talker){return "message";}
    public e9 O3(String talker,long server){
        com.nice.mm.runtime.NotificationActionFixture.lookups.add(new com.nice.mm.runtime.NotificationActionFixture.Lookup(talker,server));
        com.nice.mm.runtime.NotificationActionFixture.boundary("lookup");
        var other=com.nice.mm.runtime.NotificationActionFixture.lookupOverride;
        return other!=null?other:com.nice.mm.runtime.NotificationJvmBridge.messages.get(server);
    }
    public long Bb(e9 message,boolean notify){return message.field_msgId;}
    public int Ic(long id,e9 message){com.nice.mm.runtime.NotificationActionFixture.voiceSaved.add(id);return 1;}
}
