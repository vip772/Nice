package com.nice.mm.runtime.features.securemessage;
import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.runtime.host.securemessage.SecureMessageRuntime;
/** 安全信息：两个主开关各自独立，全部由宿主适配器持有资源。 */
public final class SecureMessageFeature {
    private SecureMessageFeature() { }
    public static void install(FeatureContext context, Application application) throws Exception {
        context.requireHostCapability(HostCapability.SECURE_MESSAGE);
        SecureMessageRuntime.install(context, application);
    }
}