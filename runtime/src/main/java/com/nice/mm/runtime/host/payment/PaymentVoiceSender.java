package com.nice.mm.runtime.host.payment;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostEnvironment;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Files;

/** Native voice record lifecycle and upload request. All file work stays on the shared worker. */
public final class PaymentVoiceSender {
    private final FeatureContext owner;
    private final PaymentVoiceCodec codec;
    private final PaymentNetwork network;
    private final Class<?> voiceService;
    private final Method service, start, fullPath, finish, remove;
    private final Object resourceKey;
    private final Constructor<?> normalUpload, cdnUpload;
    public PaymentVoiceSender(FeatureContext owner, android.content.Context context, long version, ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        boolean current = com.nice.mm.core.host.versions.HostVersions.uses8080Adapter(version);
        this.owner = owner; codec = new PaymentVoiceCodec(owner, context); network = new PaymentNetwork(owner, version, loader);
        Class<?> logic = Class.forName(current ? "q71.e1" : "v61.d1", false, loader);
        start = logic.getDeclaredMethod("h", String.class, String.class);
        finish = logic.getDeclaredMethod("u", String.class, int.class, int.class,
                Class.forName(current ? "com.tencent.mm.storage.f9" : "com.tencent.mm.storage.e9", false, loader), String.class);
        remove = logic.getDeclaredMethod("b", String.class);
        voiceService = Class.forName(current ? "vv.h1" : "qv.h1", false, loader);
        service = Class.forName(current ? "fi5.n0" : "ph5.n0", false, loader).getDeclaredMethod("c", Class.class);
        Class<?> key = Class.forName(current ? "jv5.x" : "ou5.x", false, loader);
        resourceKey = key.getField("j").get(null);
        fullPath = Class.forName(current ? "uv.p0" : "pv.p0", false, loader).getDeclaredMethod(current ? "Hj" : "ej", key, String.class, boolean.class);
        Class<?> upload = Class.forName(current ? "q71.o" : "v61.o", false, loader);
        normalUpload = upload.getDeclaredConstructor(String.class, int.class);
        cdnUpload = upload.getDeclaredConstructor(String.class, boolean.class);
        for (Method method : new Method[]{service,start,fullPath,finish,remove}) method.setAccessible(true);
        normalUpload.setAccessible(true); cdnUpload.setAccessible(true);
    }
    public boolean send(String talker, String path) throws Exception {
        return send(talker, path, () -> true);
    }
    public boolean send(String talker, String path, java.util.function.BooleanSupplier currentOperation) throws Exception {
        HostEnvironment.requireWorker();
        if (currentOperation == null) throw new IllegalArgumentException("Payment voice operation guard");
        if (!owner.isActive() || !currentOperation.getAsBoolean()) return false;
        if (talker == null || talker.isEmpty() || talker.length() > 512 || path == null || path.length() > 4096) return false;
        File source = new File(path);
        if (!source.isFile() || !source.canRead() || source.length() <= 0 || source.length() > 10L * 1024 * 1024) return false;
        try (PaymentVoiceCodec.Prepared prepared = codec.prepare(source)) {
        if (prepared == null) return false;
        source = prepared.file();
        int duration = prepared.duration();
        String prefix = "silk_";
        Object current = HostReflection.invoke(service, null, voiceService);
         if (!fullPath.getDeclaringClass().isInstance(current) || !owner.isActive() || !currentOperation.getAsBoolean()) return false;
        String name = (String) HostReflection.invoke(start, null, talker, prefix);
        if (name == null || name.isEmpty()) return false;
        boolean handedOff = false;
        try {
            String destination = (String) HostReflection.invoke(fullPath, current, resourceKey, name, true);
            if (destination == null || destination.isEmpty() || !owner.isActive() || !currentOperation.getAsBoolean()) return false;
            Files.copy(source.toPath(), new File(destination).toPath());
            if (!owner.isActive() || !currentOperation.getAsBoolean()) return false;
            if (!Boolean.TRUE.equals(HostReflection.invoke(finish, null, name, Math.min(60000, duration), 0, null, null))) return false;
            Object request = duration > 60000 || source.length() >= 460000
                    ? cdnUpload.newInstance(name, true) : normalUpload.newInstance(name, 0);
            handedOff = owner.isActive() && currentOperation.getAsBoolean() && network.send(request, currentOperation);
            return handedOff;
        } finally {
            if (!handedOff && !Boolean.TRUE.equals(HostReflection.invoke(remove, null, name)))
                owner.report(new IllegalStateException("Payment voice rollback rejected"));
        }
    }
    }
}
