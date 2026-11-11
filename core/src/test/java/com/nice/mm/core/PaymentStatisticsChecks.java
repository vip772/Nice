package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.HashMap;
import java.util.Map;

/** Source identity and counter semantics; disk atomicity is checked separately. */
public final class PaymentStatisticsChecks {
    private static void check(boolean condition) { if (!condition) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var schema = new ConfigSchema(AutoRedPacketSettings.ALL_SETTINGS);
        Map<String, Object> config = new HashMap<>(schema.defaults());
        String first = PaymentStatistics.amountIdentity("wx://packet?sendid=alpha&token=one");
        check(first.equals(PaymentStatistics.amountIdentity("wx://other?sendId=alpha&token=two")));
        check(!first.equals(PaymentStatistics.amountIdentity("wx://packet?sendid=beta")));
        check(!PaymentStatistics.amountIdentity("literal-one").equals(PaymentStatistics.amountIdentity("literal-two")));
        var success = PaymentStatistics.success(AutoRedPacketSettings.snapshot(config));
        config.putAll(AutoRedPacketSettings.patch(config, success));
        config.putAll(AutoRedPacketSettings.patch(config, PaymentStatistics.failure(AutoRedPacketSettings.snapshot(config))));
        check(AutoRedPacketSettings.snapshot(config).getInt("hb_stats_count", 0) == 1);
        check(AutoRedPacketSettings.snapshot(config).getInt("hb_stats_today", 0) == 1);
        check(AutoRedPacketSettings.snapshot(config).getInt("hb_stats_failed", 0) == 1);
        check(PaymentStatistics.success(new PaymentSettingSnapshot(
                Map.of("hb_stats_count", Integer.MAX_VALUE), java.util.Set.of("hb_stats_count")))
                .get("hb_stats_count").equals(Integer.MIN_VALUE));
        var restored = ConfigCodec.decode(schema, ConfigCodec.encode(schema, config, false), false);
        check(AutoRedPacketSettings.snapshot(restored).getInt("hb_stats_count", 0) == 1);
        var backup = AutoRedPacketSettings.snapshot(ConfigCodec.decode(schema, ConfigCodec.encode(schema, config, true), true));
        check(!backup.contains("hb_stats_count") && !backup.contains("hb_stats_failed"));
        String successId=PaymentStatistics.eventIdentity("success", "wx://packet?sendid=alpha&token=one");
        check(successId.equals(PaymentStatistics.eventIdentity("success", "wx://other?sendId=alpha&token=two")));
        check(!successId.equals(PaymentStatistics.eventIdentity("failure", "wx://packet?sendid=alpha")));
        check(!successId.equals(first));
        PaymentStatistics.validateIdentity(first);
        for (String invalid : new String[] {"", "bad", first + "\n", "!".repeat(43)}) {
            try {
                PaymentStatistics.validateIdentity(invalid);
                throw new AssertionError("Invalid identity accepted");
            } catch (IllegalArgumentException expected) { }
        }
        check(PaymentStatistics.amountIdentity("sendid=alpha").equals(first));
        check(PaymentStatistics.amountIdentity("?sendid=&sendId=alpha").equals(first));
        check(!PaymentStatistics.amountIdentity("?sendid=%61lpha").equals(first));
        System.out.println("PASS: statistics source identity, counters, integer arithmetic, local persistence and backup exclusion");
    }
}
