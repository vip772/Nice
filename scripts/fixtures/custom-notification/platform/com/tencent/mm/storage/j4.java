package com.tencent.mm.storage;

/** Native contact lookup boundary, including its real thread requirement and deterministic DND gate. */
public class j4 {
    public y3 n(String id,boolean cached) {
        com.nice.mm.runtime.NotificationActionFixture.dndQueries.add(id);
        com.nice.mm.runtime.NotificationActionFixture.boundary("dnd-query");
        Boolean mute=com.nice.mm.runtime.host.HostDirectory.dnd.get(id);
        if(mute==null)return null;
        var contact=new y3();contact.muted=mute;return contact;
    }
}
