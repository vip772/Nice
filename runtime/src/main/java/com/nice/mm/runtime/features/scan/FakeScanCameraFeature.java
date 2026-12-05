package com.nice.mm.runtime.features.scan;
import android.app.Activity;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.HostEnvironment;
import java.lang.reflect.Method;
import java.util.List;
/** Business rules ported from pl/dev; installation and ownership use Nice API102. */
public final class FakeScanCameraFeature {
    private static final DexQuery QUERY = DexQuery.exactMethods("fake_scan_camera.qbar", 1,
            List.of("MicroMsg.QBarStringHandler", "key_offline_scan_show_tips"), "void");
    private FakeScanCameraFeature() { }
    public static void install(FeatureContext context) throws Exception {
        HostEnvironment.requireWorker();
        var methods = context.capability(HostDomains.DEX).get().locateAll(QUERY).stream()
                .filter(FakeScanCameraFeature::supported).distinct().toList();
        if (methods.isEmpty()) throw new NoSuchMethodException("QBar handler signature unmatched");
        for (Method method : methods) context.modify(method, call -> {
            patch(call);
            return call.proceed();
        });
    }
    private static boolean supported(Method method) {
        Class<?>[] types = method.getParameterTypes();
        return method.getReturnType() == void.class && (types.length == 15 || types.length == 16)
                && Activity.class.isAssignableFrom(types[0]) && types[1] == String.class;
    }
    private static void patch(FeatureInvocation call) {
        int sourceIndex;
        switch (call.argumentCount()) {
            case 16 -> sourceIndex = 3;
            case 15 -> sourceIndex = 2;
            default -> { return; }
        }
        Object source = call.argument(sourceIndex);
        Object scene = call.argument(sourceIndex + 1);
        if (!(source instanceof Number sourceNumber) || !(scene instanceof Number sceneNumber)) return;
        int sourceValue = sourceNumber.intValue();
        int sceneValue = sceneNumber.intValue();
        if ((sourceValue == 1 && sceneValue == 34) || (sourceValue == 4 && sceneValue == 37)) {
            call.argument(sourceIndex, 0);
            call.argument(sourceIndex + 1, 4);
        }
    }
}
