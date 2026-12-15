package com.nice.mm.runtime.features.voice;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FakeVoiceDurationSettings;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.voice.FakeVoiceDurationAdapter;
/** pl/dev dual-anchor -> recorder class -> unique duration getter, using Nice API102 ownership. */
public final class FakeVoiceDurationFeature {
    private FakeVoiceDurationFeature() { }
    public static void install(FeatureContext context) throws Exception {
        HostEnvironment.requireWorker();
        Long millis = FakeVoiceDurationSettings.durationMillis(context.setting(FakeVoiceDurationSettings.SECONDS));
        // FeatureContext invalidates old callbacks before unhooking; settings changes reinstall this snapshot.
        context.modify(FakeVoiceDurationAdapter.target(context), call -> millis);
    }
}
