package com.nice.mm.runtime.features.plugin;

import android.app.Application;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.payment.PaymentMessagePayload;
import com.nice.mm.runtime.plugin.HostPluginRuntime;

import java.util.Map;

/** Fixed version-3180 message entry points only; no script chooses a native Hook target. */
public final class ScriptPluginFeature {
    private ScriptPluginFeature() {}

    public static void install(FeatureContext feature, Application application) throws Exception {
        var profile = feature.requireHostCapability(com.nice.mm.core.host.HostCapability.LEGACY_CONTRACTS);
        HostPluginRuntime runtime = HostPluginRuntime.open(feature, application);
        PaymentMessagePayload payloads =
                new PaymentMessagePayload(profile.versionCode(), application.getClassLoader());
        for (var method : payloads.entryPoints())
            feature.modify(
                    method,
                    call -> {
                        if (!runtime.hasRunning() || !runtime.beginMessage()) return call.proceed();
                        try {
                            Map<String, String> snapshot = null;
                            try {
                                Object payload = payloads.unwrap(call.argument(0));
                                if (payload != null) {
                                    String content = payloads.content(payload),
                                            from = payloads.from(payload),
                                            to = payloads.to(payload);
                                    if (content != null
                                            && content.length() <= 16384
                                            && from != null
                                            && from.length() <= 512
                                            && to != null
                                            && to.length() <= 512) {
                                        String talker =
                                                from.endsWith("@chatroom")
                                                        ? from
                                                        : to.endsWith("@chatroom") ? to : from;
                                        String sender = from;
                                        if (talker.endsWith("@chatroom")) {
                                            int prefix = content.indexOf(":\n");
                                            if (prefix > 0 && prefix <= 512)
                                                sender = content.substring(0, prefix);
                                        }
                                        snapshot =
                                                Map.of(
                                                        "talker",
                                                        talker,
                                                        "sender",
                                                        sender,
                                                        "content",
                                                        content,
                                                        "createTime",
                                                        Long.toString(
                                                                payloads.createTime(payload)));
                                    }
                                }
                            } catch (Exception failure) {
                                feature.report(failure);
                            }
                            Object result = call.proceed();
                            if (snapshot != null) runtime.event("onHandleMsg", snapshot);
                            return result;
                        } finally {
                            runtime.endMessage();
                        }
                    });
        // Separate read-only subscriptions share one physical Activity.onResume hook.
        com.nice.mm.runtime.plugin.PluginResumeEvents.attach(feature, runtime);
        runtime.enablePlStoredInserts();
    }
}
