package com.nice.mm.runtime.host.groupleave;

import android.content.Context;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostEnvironment;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.function.BooleanSupplier;

/** Profile-bound native webpage-card sender owned by group-leave replies. */
final class GroupLeaveReplyCardSender {
    private static final String APP_ID = "wx4310bbd51be7d979";
    private final FeatureContext owner;
    private final Constructor<?> pageConstructor, messageConstructor;
    private final Field pageUrl, mediaObject, title, description, thumbData;
    private final Method send;

    GroupLeaveReplyCardSender(FeatureContext owner, Context context, long version, ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        boolean current = com.nice.mm.core.host.versions.HostVersions.uses8080Adapter(version);
        this.owner = owner;
        Class<?> message = Class.forName("com.tencent.mm.opensdk.modelmsg.WXMediaMessage", false, loader);
        Class<?> webpage = Class.forName("com.tencent.mm.opensdk.modelmsg.WXWebpageObject", false, loader);
        pageConstructor = webpage.getDeclaredConstructor();
        messageConstructor = message.getDeclaredConstructor();
        pageUrl = webpage.getField("webpageUrl");
        mediaObject = message.getField("mediaObject");
        title = message.getField("title");
        description = message.getField("description");
        thumbData = message.getField("thumbData");
        send = Class.forName("com.tencent.mm.pluginsdk.model.app.k0", false, loader).getDeclaredMethod(current ? "F" : "D",
                message, String.class, String.class, String.class, int.class, String.class);
        if (!Modifier.isStatic(send.getModifiers()) || send.getReturnType() != int.class
                || pageUrl.getType() != String.class || title.getType() != String.class
                || description.getType() != String.class || thumbData.getType() != byte[].class
                || !mediaObject.getType().isAssignableFrom(webpage))
            throw new NoSuchMethodException("Group leave webpage signature");
        pageConstructor.setAccessible(true);
        messageConstructor.setAccessible(true);
        send.setAccessible(true);
    }

    boolean send(String talker, String cardTitle, String cardDescription, String url, byte[] thumbnail,
                 BooleanSupplier currentOperation) throws Exception {
        HostEnvironment.requireWorker();
        if (!owner.isActive() || currentOperation == null || !currentOperation.getAsBoolean()) return false;
        if (talker == null || talker.isEmpty() || talker.length() > 512 || url == null || url.length() > 4096
                || cardTitle == null || cardTitle.length() > 4096
                || cardDescription == null || cardDescription.length() > 8192
                || thumbnail != null && thumbnail.length > 256 * 1024)
            throw new IllegalArgumentException("Group leave webpage capacity");
        Object page = pageConstructor.newInstance();
        pageUrl.set(page, url);
        Object message = messageConstructor.newInstance();
        mediaObject.set(message, page);
        title.set(message, cardTitle);
        description.set(message, cardDescription);
        thumbData.set(message, thumbnail == null ? new byte[0] : thumbnail);
        if (!owner.isActive() || !currentOperation.getAsBoolean()) return false;
        Object result = HostReflection.invoke(send, null, message, APP_ID, "WeChat", talker, 2,
                "Nice_group_leave_" + System.nanoTime());
        return result instanceof Number code && code.intValue() >= 0;
    }
}
