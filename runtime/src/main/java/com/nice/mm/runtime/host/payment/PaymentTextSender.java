package com.nice.mm.runtime.host.payment;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostEnvironment;
import java.lang.reflect.Constructor;
import java.util.HashMap;
import java.util.List;

/** Reviewed per-build native text request. No retained account queue, private worker or retry. */
public final class PaymentTextSender {
    private final FeatureContext context;
    private final PaymentNetwork network;
    private final Constructor<?> plain;
    private final Constructor<?> mention;

    public PaymentTextSender(FeatureContext context, long version, ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        boolean current = com.nice.mm.core.host.versions.HostVersions.uses8080Adapter(version);
        this.context = context;
        network = new PaymentNetwork(context, version, loader);
        Class<?> type = Class.forName(current ? "q61.s0" : "v51.r0", false, loader);
        if (!Class.forName(current ? "com.tencent.mm.modelbase.n1" : "com.tencent.mm.modelbase.m1", false, loader).isAssignableFrom(type))
            throw new NoSuchMethodException("Payment text request signature");
        plain = type.getDeclaredConstructor(String.class, String.class, int.class, int.class, long.class, String.class);
        mention = type.getDeclaredConstructor(String.class, String.class, int.class, int.class, Object.class, String.class);
        plain.setAccessible(true);
        mention.setAccessible(true);
    }

    public boolean sendText(String talker, String text) throws Exception {
        return sendText(talker, text, () -> true);
    }

    public boolean sendText(String talker, String text, java.util.function.BooleanSupplier currentOperation) throws Exception {
        return sendTextWithAtList(talker, text, List.of(), currentOperation);
    }

    public boolean sendTextWithAtList(String talker, String text, List<String> members) throws Exception {
        return sendTextWithAtList(talker, text, members, () -> true);
    }

    public boolean sendTextWithAtList(String talker, String text, List<String> members,
                                     java.util.function.BooleanSupplier currentOperation) throws Exception {
        HostEnvironment.requireWorker();
        if (!context.isActive() || !currentOperation.getAsBoolean()) return false;
        if (talker == null || talker.isEmpty() || talker.length() > 512
                || text == null || text.isEmpty() || text.length() > 32768
                || members == null || members.size() > 64) throw new IllegalArgumentException("Payment text capacity");
        Object request;
        if (members.isEmpty()) {
            request = construct(plain, talker, text, 1, 0, 0L, "");
        } else {
            StringBuilder ids = new StringBuilder();
            for (String member : members) {
                if (member == null || member.isEmpty() || member.length() > 512
                        || member.contains(",") || member.contains("]]>") || member.indexOf('<') >= 0)
                    throw new IllegalArgumentException("Payment mention identity");
                if (ids.length() != 0) ids.append(',');
                ids.append(member);
            }
            HashMap<String, String> source = new HashMap<>(1);
            source.put("atuserlist", "<![CDATA[" + ids + "]]>");
            request = construct(mention, talker, text, 1, 1, source, "");
        }
        return context.isActive() && currentOperation.getAsBoolean() && network.send(request, currentOperation);
    }

    private static Object construct(Constructor<?> constructor, Object... arguments) throws Exception {
        try { return constructor.newInstance(arguments); }
        catch (java.lang.reflect.InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof Error error) throw error;
            if (cause instanceof Exception exception) throw exception;
            throw new IllegalStateException("Payment text constructor failed", cause);
        }
    }
}
