package com.nice.mm.runtime.features.quotexiaowei;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.quotexiaowei.QuoteXiaoweiRuntime;

/** Independent, opt-in entry. The runtime admits only the verified 3220 contract. */
public final class QuoteXiaoweiFeature {
    private QuoteXiaoweiFeature() { }

    public static void install(FeatureContext context, Application application) throws Exception {
        QuoteXiaoweiRuntime.install(context, application);
    }
}
