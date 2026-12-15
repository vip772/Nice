package com.nice.mm.runtime.features.scan;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.scan.FakeScanCameraAdapter;
/** Business rules ported from pl/dev; installation and ownership use Nice API102. */
public final class FakeScanCameraFeature {
    private FakeScanCameraFeature() { }
    public static void install(FeatureContext context) throws Exception {
        HostEnvironment.requireWorker();
        for (var method : FakeScanCameraAdapter.targets(context)) context.modify(method, call -> {
            patch(call);
            return call.proceed();
        });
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
