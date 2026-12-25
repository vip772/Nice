package com.nice.mm.runtime.features.antirecall;

import android.app.Application;
import com.nice.mm.core.feature.AntiRecallPolicy;
import com.nice.mm.core.feature.AntiRecallSettings;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Blocks the verified incoming revoke entry before native mutation or media cleanup. */
public final class AntiRecallFeature {
    private AntiRecallFeature() { }

    public static void install(FeatureContext context, Application application) throws Exception {
        context.requireHostCapability(HostCapability.ANTI_RECALL);
        // Remember retained messages even when both decorations are hidden, without installing a row observer.
        var records = new com.nice.mm.runtime.platform.RecallRecords(context, application);
        boolean visible = context.setting(AntiRecallSettings.NOTICE_MARKER) || context.setting(AntiRecallSettings.DYNAMIC);
        RecallRendering rendering = visible ? new RecallRendering(context, application, records) : null;
        install(context, application.getClassLoader(), records, rendering);
    }

    public static void install(FeatureContext context, ClassLoader loader) throws Exception {
        context.requireHostCapability(HostCapability.ANTI_RECALL);
        install(context, loader, null, null);
    }
    private static void install(FeatureContext context, ClassLoader loader,
                                com.nice.mm.runtime.platform.RecallRecords records, RecallRendering rendering) throws Exception {
        Class<?> payload = Class.forName("com.tencent.mm.modelbase.p0", false, loader);
        boolean modern = context.hostProfile() == HostProfile.V8080_3220;
        Class<?> consumer = Class.forName(modern ? "w41.u" : "b41.t", false, loader);
        Method revoke = consumer.getDeclaredMethod("c", String.class, long.class, payload,
                String.class, String.class, String.class);
        if (revoke.getReturnType() != void.class || Modifier.isStatic(revoke.getModifiers())
                || Modifier.isAbstract(revoke.getModifiers())) throw new NoSuchMethodException("Revoke descriptor");
        revoke.setAccessible(true);
        RecallNotices prepared = null;
        if (context.setting(AntiRecallSettings.NOTICE) || records != null) {
            prepared = new RecallNotices(context, loader, records, rendering);
            if (rendering != null) {
                RecallNotices recovery = prepared;
                com.nice.mm.runtime.platform.FeatureUi.observeResumes(context, call -> recovery.loadRecords());
                prepared.loadRecords();
            }
        }
        final RecallNotices notices = prepared;
        if (context.setting(AntiRecallSettings.KEEP_SELF)) new SelfRecallProtection(context, loader, notices);
        context.modify(revoke, call -> {
            String talker = (String) call.argument(0);
            long serverId = ((Number) call.argument(1)).longValue();
            String replacement = (String) call.argument(3);
            if (!AntiRecallPolicy.shouldBlock(talker, serverId, replacement, context.setting(AntiRecallSettings.KEEP_SELF)))
                return call.proceed();
            // Optional work must not escape and trigger native revocation in the adapter.
            if (notices != null) {
                try { notices.enqueue(talker, serverId, replacement); }
                catch (Throwable failure) {
                    try { context.report(failure); } catch (Throwable ignored) { /* Preserve interception. */ }
                }
            }
            return null;
        });
    }
}
