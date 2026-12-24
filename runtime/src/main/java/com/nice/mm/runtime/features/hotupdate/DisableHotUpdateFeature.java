package com.nice.mm.runtime.features.hotupdate;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.hotupdate.DisableHotUpdateAdapter;

/** Stop new patch downloads and catch pending files before application, not after completion. */
public final class DisableHotUpdateFeature {
    private DisableHotUpdateFeature() { }

    public static void install(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        var targets = DisableHotUpdateAdapter.targets(context, application.getClassLoader());
        // Install the backstops first. Never short-circuit the response handler: it also runs rollback.
        context.modify(targets.autoApply(), call -> targets.autoPatch(call.receiver()) ? null : call.proceed());
        context.modify(targets.manualApply(), call -> targets.hotPatch(call.argument(1)) ? null : call.proceed());
        context.modify(targets.autoDownload(), call -> targets.autoPatch(call.receiver()) ? null : call.proceed());
        context.modify(targets.manualDownload(), call -> targets.hotPatch(call.argument(0)) ? null : call.proceed());
    }
}
