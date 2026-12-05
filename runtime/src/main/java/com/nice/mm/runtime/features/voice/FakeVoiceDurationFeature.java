package com.nice.mm.runtime.features.voice;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FakeVoiceDurationSettings;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.HostEnvironment;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashSet;
import java.util.List;
/** pl/dev dual-anchor -> recorder class -> unique duration getter, using Nice API102 ownership. */
public final class FakeVoiceDurationFeature {
    private static final DexQuery QUERY = DexQuery.exactMethods("fake_voice_duration.recorder", 1,
            List.of("MicroMsg.SceneVoice.Recorder", "Stop file success: "), "boolean");
    private FakeVoiceDurationFeature() { }
    public static void install(FeatureContext context) throws Exception {
        HostEnvironment.requireWorker();
        var anchors = context.capability(HostDomains.DEX).get().locateAll(QUERY);
        var owners = new LinkedHashSet<Class<?>>();
        var candidates = new LinkedHashSet<Method>();
        for (Method anchor : anchors) owners.add(anchor.getDeclaringClass());
        for (Class<?> owner : owners) for (Method method : owner.getDeclaredMethods()) {
            if (!Modifier.isStatic(method.getModifiers()) && method.getParameterCount() == 0
                    && method.getReturnType() == long.class) candidates.add(method);
        }
        if (candidates.size() != 1) throw new NoSuchMethodException("Recorder duration is missing or ambiguous");
        Long millis = FakeVoiceDurationSettings.durationMillis(context.setting(FakeVoiceDurationSettings.SECONDS));
        // FeatureContext invalidates old callbacks before unhooking; settings changes reinstall this snapshot.
        context.modify(candidates.iterator().next(), call -> millis);
    }
}
