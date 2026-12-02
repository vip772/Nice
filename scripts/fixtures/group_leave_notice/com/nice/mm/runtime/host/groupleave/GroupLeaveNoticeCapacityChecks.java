package com.nice.mm.runtime.host.groupleave;

import android.app.Application;
import android.content.ContentResolver;
import android.os.Bundle;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.GroupLeaveMonitorSettings;
import com.nice.mm.runtime.platform.LocalSystemMessages;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

public final class GroupLeaveNoticeCapacityChecks {
    private static final String ROOM = "capacity@chatroom";
    private static final String EPOCH = "01234567-89ab-cdef-0123-456789abcdef";
    private GroupLeaveNoticeCapacityChecks() { }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }

    private static Map<String, Object> settings(boolean invite) {
        Map<String, Object> values = new HashMap<>();
        values.put(GroupLeaveMonitorSettings.ENABLED.id(), false);
        values.put(GroupLeaveMonitorSettings.INVITE_DETAIL_ENABLE.id(), invite);
        values.put(GroupLeaveMonitorSettings.COUNT_EPOCH.id(), EPOCH);
        values.put(GroupLeaveMonitorSettings.NOTICE_SCOPE.id(), "all");
        return values;
    }
    private static void approachByteLimit(GroupLeaveNoticeRuntime runtime) throws Exception {
        Field retained = GroupLeaveNoticeRuntime.class.getDeclaredField("retained");
        retained.setAccessible(true);
        // Model existing valid entries while leaving room for one small value only.
        retained.setLong(runtime, GroupLeaveNoticeRuntime.RETAINED_BYTES - 400);
    }
    private static Bundle reply(boolean ok, boolean tracked, int count) {
        Bundle result = new Bundle();
        result.putBoolean("ok", ok); result.putBoolean("tracked", tracked); result.putInt("count", count);
        return result;
    }

    public static void main(String[] args) throws Exception {
        ContentResolver.calls = 0;
        ContentResolver.lastRequest = null;
        LocalSystemMessages.inserts = 0;
        FeatureContext feature = new FeatureContext(settings(true));
        GroupLeaveNoticeRuntime runtime = new GroupLeaveNoticeRuntime(feature, new Application());
        approachByteLimit(runtime);
        String large = "L".repeat(400);
        String medium = "M".repeat(500);
        String xml = "<member username=\"large@wx\" name=\"" + large + "\"/>"
                + "<member username=\"medium@wx\" name=\"" + medium + "\"/>"
                + "<member username=\"small@wx\" name=\"ok\"/>";
        runtime.onObservedInviteMessage(ROOM, "sender@wx", "joined the group chat", xml);
        check(feature.reports == 1, "capacity overflow reports at most once per source message");
        check(runtime.observedMemberName(ROOM, "large@wx").isEmpty()
                && runtime.observedMemberName(ROOM, "medium@wx").isEmpty(), "oversized names are individually rejected");
        check(runtime.observedMemberName(ROOM, "small@wx").equals("ok"),
                "a later small name is accepted after earlier capacity rejections");
        check(ContentResolver.calls == 0 && LocalSystemMessages.inserts == 0,
                "observed names alone neither persist counts nor send notices");

        ContentResolver.nextReply = reply(true, true, 4);
        runtime.onMemberJoined(ROOM, "invitee@wx", "chosen-inviter@wx");
        check(ContentResolver.calls == 1 && ContentResolver.lastRequest != null
                && ROOM.equals(ContentResolver.lastRequest.get("room"))
                && "chosen-inviter@wx".equals(ContentResolver.lastRequest.get("inviter"))
                && Integer.valueOf(1).equals(ContentResolver.lastRequest.get("delta"))
                && EPOCH.equals(ContentResolver.lastRequest.get("epoch")),
                "name-cache overflow leaves membership inviter and count request unchanged");
        check(LocalSystemMessages.inserts == 1, "successful persisted count may send its notice");

        ContentResolver.nextReply = reply(false, false, 0);
        runtime.onMemberJoined(ROOM, "failed-invitee@wx", "chosen-inviter@wx");
        check(ContentResolver.calls == 2 && LocalSystemMessages.inserts == 1,
                "current-generation persistence failure never sends an invitation notice");
        ContentResolver.nextReply = reply(true, false, 0);
        runtime.onMemberJoined(ROOM, "stale-invitee@wx", "chosen-inviter@wx");
        check(ContentResolver.calls == 3 && LocalSystemMessages.inserts == 1,
                "stale-generation acknowledgement never sends an invitation notice");
        runtime.close();
        System.out.println("PASS production GroupLeaveNoticeRuntime capacity isolation: large and medium names rejected independently, smaller later name cached, one diagnostic per source event, no count/notice from observed-name source, unchanged inviter/delta/epoch request, failed current epoch and stale epoch both suppress notices");
    }
}
