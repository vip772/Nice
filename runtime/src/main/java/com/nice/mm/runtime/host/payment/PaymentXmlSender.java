package com.nice.mm.runtime.host.payment;

import android.util.Pair;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostEnvironment;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Locale;
import java.util.regex.Pattern;

/** Per-build AppMsg parser and full MsgSource send entry, resolved once on a worker. */
public final class PaymentXmlSender {
    private static final Pattern APPID = Pattern.compile("<appmsg\\b[^>]*\\bappid\\s*=\\s*([\"'])(.*?)\\1", Pattern.CASE_INSENSITIVE);
    private static final Pattern SOURCE = Pattern.compile("<sourcedisplayname>\\s*(?:<!\\[CDATA\\[)?(.*?)(?:]]>)?\\s*</sourcedisplayname>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern MSGSOURCE = Pattern.compile("<msgsource\\b[^>]*>.*?</msgsource>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private final FeatureContext context;
    private final Method parse, send;
    private final Constructor<?> identity;

    public PaymentXmlSender(FeatureContext context, long version, ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        boolean current = com.nice.mm.core.host.versions.HostVersions.uses8080Adapter(version);
        this.context = context;
        Class<?> app = Class.forName(current ? "xx0.r" : "dx0.r", false, loader);
        Class<?> id = Class.forName("com.tencent.mm.plugin.msg.MsgIdTalker", false, loader);
        parse = app.getDeclaredMethod("v", String.class);
        identity = id.getDeclaredConstructor(long.class, String.class);
        send = Class.forName("com.tencent.mm.pluginsdk.model.app.k0", false, loader).getDeclaredMethod(current ? "O" : "M",
                app, String.class, String.class, String.class, String.class, byte[].class,
                String.class, String.class, String.class, id, boolean.class, String.class, String.class);
        if (!Modifier.isStatic(parse.getModifiers()) || parse.getReturnType() != app
                || !Modifier.isStatic(send.getModifiers()) || send.getReturnType() != Pair.class)
            throw new NoSuchMethodException("Payment XML signature");
        parse.setAccessible(true); send.setAccessible(true); identity.setAccessible(true);
    }

    public boolean sendXml(String talker, String content) throws Exception {
        return sendXml(talker, content, () -> true);
    }

    public boolean sendXml(String talker, String content, java.util.function.BooleanSupplier currentOperation) throws Exception {
        HostEnvironment.requireWorker();
        if (!context.isActive() || !currentOperation.getAsBoolean()) return false;
        if (talker == null || talker.isEmpty() || talker.length() > 512
                || content == null || content.length() > 32768) throw new IllegalArgumentException("Payment XML capacity");
        String xml = content.trim();
        String lower = xml.toLowerCase(Locale.ROOT);
        if (lower.startsWith("<appmsg") && lower.contains("</appmsg>")) xml = "<msg>" + xml + "</msg>";
        if (!xml.startsWith("<")) return false;
        Object app = HostReflection.invoke(parse, null, xml);
        if (app == null || !context.isActive() || !currentOperation.getAsBoolean()) return false;
        String msgSource = "";
        var matcher = MSGSOURCE.matcher(xml);
        while (matcher.find()) {
            String prefix = xml.substring(0, matcher.start()).toLowerCase(Locale.ROOT);
            if (prefix.lastIndexOf("<refermsg") > prefix.lastIndexOf("</refermsg>")) continue;
            msgSource = matcher.group(); break;
        }
        Object id;
        try { id = identity.newInstance(0L, talker); }
        catch (java.lang.reflect.InvocationTargetException failure) {
            if (failure.getCause() instanceof Error error) throw error;
            if (failure.getCause() instanceof Exception exception) throw exception;
            throw new IllegalStateException("Payment XML identity failed", failure.getCause());
        }
        if (!context.isActive() || !currentOperation.getAsBoolean()) return false;
        Object result = HostReflection.invoke(send, null, app, match(APPID, xml, 2), match(SOURCE, xml, 1),
                talker, "", null, "Nice_xml_" + System.nanoTime(), "", "", id, false, "", msgSource);
        if (!(result instanceof Pair<?, ?> pair) || !(pair.first instanceof Number code) || code.intValue() != 0) return false;
        return !(pair.second instanceof Number local) || local.longValue() >= 0;
    }

    private static String match(Pattern pattern, String text, int group) {
        var matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(group) : "";
    }
}
