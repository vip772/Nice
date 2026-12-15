package com.nice.mm.runtime.features.redpacket.core;

import android.app.Application;
import com.nice.mm.core.feature.AutoRedPacketSettings;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.payment.ManagedPaymentConfiguration;

/** Assembles the generation on the control worker; the registry owns rollback. */
public final class AutoRedPacketFeature {
    private AutoRedPacketFeature() { }

    public static void install(FeatureContext feature, Application application) throws Exception {
        feature.requireHostCapability(com.nice.mm.core.host.HostCapability.PAYMENT_AUTO_REDPACKET);
        var host = HostEnvironment.capture(application);
        if (!"com.tencent.mm".equals(host.process())
                || !feature.setting(AutoRedPacketSettings.ENABLED)) {
            throw new IllegalStateException("Payment installation outside supported configuration");
        }
        var configuration = ManagedPaymentConfiguration.open(feature, application);
        if (!configuration.snapshot().getBoolean("hb_auto_enable", false))
            throw new IllegalStateException("Payment configuration changed during installation");
        new RedPacketHooker(feature, application, host.loader(), host.version(), configuration).hookAll();
    }
}
