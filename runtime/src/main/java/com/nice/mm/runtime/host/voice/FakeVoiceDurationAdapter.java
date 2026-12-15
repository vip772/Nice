package com.nice.mm.runtime.host.voice;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.host.MethodDescriptor;
import com.nice.mm.runtime.host.HostDomains;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

/** Version-scoped recorder lookup; the 8.0.80 getter is a reviewed fixed descriptor. */
public final class FakeVoiceDurationAdapter {
    public static final DexQuery QUERY = DexQuery.exactMethods("fake_voice_duration.recorder", 1,
            List.of("MicroMsg.SceneVoice.Recorder", "Stop file success: "), "boolean");
    private static final String V8080_DURATION = "Lbm/y0;->c()J";

    private FakeVoiceDurationAdapter() { }

    public static Method target(FeatureContext context) throws Exception {
        var candidates = context.capability(HostDomains.DEX).get().locateAll(QUERY);
        if (context.hostProfile() == HostProfile.V8080_3220) {
            if (candidates.size() != 1 || !is8080Anchor(candidates.get(0)))
                throw new NoSuchMethodException("8.0.80 recorder anchor missing or ambiguous");
            Method expected = MethodDescriptor.resolve(V8080_DURATION,
                    candidates.get(0).getDeclaringClass().getClassLoader());
            if (!expected.getDeclaringClass().getName().equals("bm.y0")
                    || Modifier.isStatic(expected.getModifiers()) || expected.getParameterCount() != 0
                    || expected.getReturnType() != long.class)
                throw new NoSuchMethodException("8.0.80 recorder duration getter changed");
            return expected;
        }
        if (context.hostProfile() != HostProfile.V8078_3180)
            throw new UnsupportedOperationException("Recorder adapter unavailable");
        var owners = candidates.stream().map(Method::getDeclaringClass).distinct().toList();
        var getters = new java.util.LinkedHashSet<Method>();
        for (Class<?> owner : owners) for (Method method : owner.getDeclaredMethods())
            if (!Modifier.isStatic(method.getModifiers()) && method.getParameterCount() == 0
                    && method.getReturnType() == long.class) getters.add(method);
        if (getters.size() != 1) throw new NoSuchMethodException("Recorder duration is missing or ambiguous");
        return getters.iterator().next();
    }

    private static boolean is8080Anchor(Method method) {
        return method.getDeclaringClass().getName().equals("bm.y0") && method.getName().equals("stop")
                && Modifier.isPublic(method.getModifiers()) && !Modifier.isStatic(method.getModifiers())
                && !Modifier.isAbstract(method.getModifiers()) && method.getParameterCount() == 0
                && method.getReturnType() == boolean.class;
    }
}
