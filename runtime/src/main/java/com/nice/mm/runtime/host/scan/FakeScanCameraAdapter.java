package com.nice.mm.runtime.host.scan;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.MethodDescriptor;
import com.nice.mm.runtime.host.HostDomains;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

/** Resolves only reviewed QBar handlers for the selected host generation. */
public final class FakeScanCameraAdapter {
    public static final DexQuery QUERY = DexQuery.exactMethods("fake_scan_camera.qbar", 1,
            List.of("MicroMsg.QBarStringHandler", "key_offline_scan_show_tips"), "void");
    private static final String CURRENT = "Lr84/v;->g(Landroid/app/Activity;Ljava/lang/String;IIILjava/lang/String;IILb84/d;Lcom/tencent/mm/plugin/scanner/view/s;Landroid/os/Bundle;ZIZLcom/tencent/qbar/ScanIdentifyReportInfo;Lgd5/tc0;)V";
    private FakeScanCameraAdapter() { }

    public static List<Method> targets(FeatureContext context) throws Exception {
        context.requireHostCapability(HostCapability.FAKE_SCAN_CAMERA);
        HostProfile profile = context.hostProfile();
        if (profile != HostProfile.V8078_3180 && profile != HostProfile.V8080_3220)
            throw new UnsupportedOperationException("QBar adapter unavailable");
        var dex = context.capability(HostDomains.DEX).get();
        var candidates = dex.locateAll(QUERY);
        if (profile == HostProfile.V8080_3220) {
            for (Method method : candidates) {
                if (method.getDeclaringClass().getName().equals("r84.v")
                        && !Modifier.isStatic(method.getModifiers())
                        && method.equals(MethodDescriptor.resolve(CURRENT, method.getDeclaringClass().getClassLoader())))
                    return List.of(method);
            }
            throw new NoSuchMethodException("QBar 8080 handler signature unmatched");
        }
        var supported = candidates.stream().filter(FakeScanCameraAdapter::supportedLegacy).distinct().toList();
        if (supported.isEmpty()) throw new NoSuchMethodException("QBar handler signature unmatched");
        return supported;
    }

    private static boolean supportedLegacy(Method method) {
        Class<?>[] types = method.getParameterTypes();
        return method.getReturnType() == void.class && (types.length == 15 || types.length == 16)
                && android.app.Activity.class.isAssignableFrom(types[0]) && types[1] == String.class;
    }
}
