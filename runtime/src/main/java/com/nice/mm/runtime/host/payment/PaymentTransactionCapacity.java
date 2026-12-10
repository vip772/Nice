package com.nice.mm.runtime.host.payment;

import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.core.lifecycle.StateCapacity;

/** Cross-generation reservations. Existing redpacket journals retain their original independent
 * envelopes; group monitoring has its own combined wrapper/raw journal partition. */
public final class PaymentTransactionCapacity {
    public record Domain(StateCapacity events, StateCapacity bytes, StateCapacity transactions) { }

    private static final Domain RED_PACKET_WRAPPER = legacyDomain();
    private static final Domain RED_PACKET_SQL = legacyDomain();
    private static final Domain GROUP_LEAVE = new Domain(new StateCapacity(256),
            new StateCapacity(512L * 1024), new StateCapacity(16));

    private static final Domain SCRIPT_ROSTER = new Domain(new StateCapacity(ScriptPluginSettings.PL_ROOM_JOURNAL_EVENTS),
            new StateCapacity(ScriptPluginSettings.PL_ROOM_JOURNAL_EVENT_BYTES),
            new StateCapacity(ScriptPluginSettings.PL_ROOM_JOURNAL_TRANSACTIONS));

    private PaymentTransactionCapacity() { }

    private static Domain legacyDomain() {
        return new Domain(new StateCapacity(512), new StateCapacity(4L * 1024 * 1024), new StateCapacity(32));
    }

    static Domain redPacketWrapper() { return RED_PACKET_WRAPPER; }
    static Domain redPacketSql() { return RED_PACKET_SQL; }
    public static Domain groupLeaveMonitor() { return GROUP_LEAVE; }
    public static Domain scriptRoster() { return SCRIPT_ROSTER; }
}
