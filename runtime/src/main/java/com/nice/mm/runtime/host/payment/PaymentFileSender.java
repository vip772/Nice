package com.nice.mm.runtime.host.payment;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostEnvironment;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;

/** Version-pinned AppMsg attachment preparation and send. No retained attachments or workers. */
public final class PaymentFileSender {
    private final FeatureContext owner;
    private final Method directory, attachPath, send;
    private final Constructor<?> fileConstructor, messageConstructor;
    private final Field mediaObject, title, description;
    private final Constructor<?> miniConstructor;
    private final Field miniUser, miniPath, miniWeb, miniType;
    public PaymentFileSender(FeatureContext owner, long version, ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        boolean current = com.nice.mm.core.host.versions.HostVersions.uses8080Adapter(version);
        this.owner = owner;
        Class<?> logic = Class.forName("com.tencent.mm.pluginsdk.model.app.k0", false, loader);
        Class<?> message = Class.forName("com.tencent.mm.opensdk.modelmsg.WXMediaMessage", false, loader);
        Class<?> file = Class.forName("com.tencent.mm.opensdk.modelmsg.WXFileObject", false, loader);
        directory = logic.getDeclaredMethod("k");
        attachPath = logic.getDeclaredMethod("f", String.class, String.class, String.class);
        send = logic.getDeclaredMethod(current ? "F" : "D", message, String.class, String.class, String.class, int.class, String.class);
        if (!Modifier.isStatic(send.getModifiers()) || send.getReturnType() != int.class
                || !Modifier.isStatic(directory.getModifiers()) || directory.getReturnType() != String.class
                || !Modifier.isStatic(attachPath.getModifiers()) || attachPath.getReturnType() != String.class)
            throw new NoSuchMethodException("Payment file signature");
        fileConstructor = file.getDeclaredConstructor(String.class);
        messageConstructor = message.getDeclaredConstructor();
        mediaObject = message.getField("mediaObject"); title = message.getField("title");
        description = message.getField("description");
        Class<?> mini = Class.forName("com.tencent.mm.opensdk.modelmsg.WXMiniProgramObject", false, loader);
        miniConstructor = mini.getDeclaredConstructor(); miniConstructor.setAccessible(true);
        miniUser = mini.getField("userName"); miniPath = mini.getField("path");
        miniWeb = mini.getField("webpageUrl"); miniType = mini.getField("miniprogramType");
        if (!mediaObject.getType().isAssignableFrom(file) || title.getType() != String.class)
            throw new NoSuchFieldException("Payment file message signature");
        directory.setAccessible(true); attachPath.setAccessible(true); send.setAccessible(true);
        fileConstructor.setAccessible(true); messageConstructor.setAccessible(true);
    }
    public boolean send(String talker, String path) throws Exception {
        return send(talker, path, () -> true);
    }
    public boolean send(String talker, String path, java.util.function.BooleanSupplier currentOperation) throws Exception {
        HostEnvironment.requireWorker();
        if (currentOperation == null) throw new IllegalArgumentException("Payment file operation guard");
        if (!owner.isActive() || !currentOperation.getAsBoolean()) return false;
        if (talker == null || talker.isEmpty() || talker.length() > 512 || path == null || path.length() > 4096)
            throw new IllegalArgumentException("Payment file capacity");
        File source = new File(path);
        if (!source.isFile() || !source.canRead() || source.length() <= 0 || source.length() > 100L * 1024 * 1024) return false;
        String dir = (String) HostReflection.invoke(directory, null);
        if (dir == null || dir.isEmpty()) return false;
        String name = source.getName();
        int dot = name.lastIndexOf('.');
        String ext = dot >= 0 && dot < name.length() - 1 ? name.substring(dot + 1) : "";
        String destination = (String) HostReflection.invoke(attachPath, null, dir, name, ext);
        if (destination == null || destination.isEmpty() || !owner.isActive() || !currentOperation.getAsBoolean()) return false;
        File target = new File(destination);
        boolean copied = !source.getCanonicalFile().equals(target.getCanonicalFile());
        boolean handedOff = false;
        boolean created = false;
        try {
            if (copied) {
                File parent = target.getParentFile();
                if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) return false;
                // The native path allocator selects a collision-free destination. Never replace host data.
                Files.copy(source.toPath(), target.toPath());
                created = true;
            }
            if (!owner.isActive() || !currentOperation.getAsBoolean()) return false;
            Object message = messageConstructor.newInstance();
            mediaObject.set(message, fileConstructor.newInstance(target.getAbsolutePath()));
            title.set(message, name.length() > 512 ? name.substring(0, 512) : name);
            Object result = HostReflection.invoke(send, null, message, "wx4310bbd51be7d979", "WeChat", talker, 2,
                    "Nice_file_" + System.nanoTime());
            handedOff = result instanceof Number value && value.intValue() >= 0;
            return handedOff;
        } finally {
            if (created && !handedOff) Files.deleteIfExists(target.toPath());
        }
    }
    public boolean sendMiniProgram(String recipient, String name, String details, String user, String path, String appId) throws Exception {
        HostEnvironment.requireWorker();
        if (!owner.isActive() || recipient == null || recipient.isEmpty() || recipient.length() > 512
                || user == null || user.isBlank() || user.length() > 512 || path == null || path.length() > 4096
                || appId == null || appId.length() > 512) return false;
        Object mini = miniConstructor.newInstance();
        miniUser.set(mini, user); miniPath.set(mini, path); miniType.setInt(mini, 0);
        String webUser = user.endsWith("@app") ? user.substring(0, user.length() - 4) : user;
        miniWeb.set(mini, "https://servicewechat.com/" + webUser + "/0/page-frame.html");
        Object message = messageConstructor.newInstance();
        mediaObject.set(message, mini); title.set(message, name); description.set(message, details);
        message.getClass().getField("thumbData").set(message, new byte[0]);
        if (!owner.isActive()) return false;
        Object result = HostReflection.invoke(send, null, message, appId.isEmpty() ? "wx4310bbd51be7d979" : appId,
                "WeChat", recipient, 2, "Nice_mini_" + System.nanoTime());
        return result instanceof Number code && code.intValue() >= 0;
    }
}
