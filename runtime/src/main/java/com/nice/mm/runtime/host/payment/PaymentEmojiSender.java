package com.nice.mm.runtime.host.payment;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostEnvironment;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.security.MessageDigest;

/** 3180 emoji manager, including local GIF/static image import. No retained host manager. */
public final class PaymentEmojiSender {
    private final FeatureContext owner;
    private final Class<?> feature;
    private final Method service, manager, lookup, base, path, send;
    private final Constructor<?> transientInfo;
    private final Field[] fields;
    private static final String[] NAMES = {"field_md5","field_catalog","field_type","field_size","field_start",
            "field_state","field_groupId","field_name","field_content","field_reserved4","field_temp"};
    public PaymentEmojiSender(FeatureContext owner, long version, ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        boolean current = com.nice.mm.core.host.versions.HostVersions.uses8080Adapter(version);
        this.owner = owner;
        feature = Class.forName("com.tencent.mm.feature.emoji.b0", false, loader);
        Class<?> info = Class.forName("com.tencent.mm.storage.emotion.EmojiInfo", false, loader);
        Class<?> mgr = Class.forName(current ? "i82.h" : "b72.h", false, loader);
        service = Class.forName(current ? "fi5.n0" : "ph5.n0", false, loader).getDeclaredMethod("c", Class.class);
        manager = feature.getDeclaredMethod(current ? "Ij" : "fj"); lookup = mgr.getDeclaredMethod("N", String.class);
        base = mgr.getDeclaredMethod(current ? "w" : "v");
        path = Class.forName("com.tencent.mm.plugin.emoji.model.EmojiLogic", false, loader)
                .getDeclaredMethod("p", String.class, String.class, String.class);
        send = mgr.getDeclaredMethod(current ? "Z" : "Y", String.class, info,
                Class.forName(current ? "com.tencent.mm.storage.f9" : "com.tencent.mm.storage.e9", false, loader),
                Class.forName(current ? "ga5.d" : "p95.d", false, loader), int.class);
        transientInfo = info.getDeclaredConstructor(String.class);
        fields = new Field[NAMES.length];
        for (int i = 0; i < fields.length; i++) fields[i] = info.getField(NAMES[i]);
        for (Method method : new Method[]{service,manager,lookup,base,path,send}) method.setAccessible(true);
        transientInfo.setAccessible(true);
    }
    public boolean send(String talker, String content) throws Exception {
        return send(talker, content, () -> true);
    }
    public boolean send(String talker, String content, java.util.function.BooleanSupplier currentOperation) throws Exception {
        HostEnvironment.requireWorker();
        if (currentOperation == null) throw new IllegalArgumentException("Payment emoji operation guard");
        if (!owner.isActive() || !currentOperation.getAsBoolean()) return false;
        if (talker == null || talker.isEmpty() || talker.length() > 512 || content == null || content.length() > 4096) return false;
        Object featureObject = HostReflection.invoke(service, null, feature);
        if (featureObject == null || !owner.isActive() || !currentOperation.getAsBoolean()) return false;
        Object current = HostReflection.invoke(manager, featureObject);
        if (current == null || !owner.isActive() || !currentOperation.getAsBoolean()) return false;
        File file = new File(content);
        String md5 = content.trim().toLowerCase(java.util.Locale.ROOT);
        Object info;
        File created = null;
        boolean handedOff = false;
        try {
        if (file.isFile()) {
            if (!file.canRead() || file.length() <= 0 || file.length() > 10L * 1024 * 1024) return false;
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] header = new byte[6];
            try (InputStream input = Files.newInputStream(file.toPath())) {
                int count = input.read(header); if (count < 3) return false;
                digest.update(header, 0, count);
                byte[] buffer = new byte[8192];
                while ((count = input.read(buffer)) != -1) {
                    if (!owner.isActive() || !currentOperation.getAsBoolean()) return false;
                    digest.update(buffer, 0, count);
                }
            }
            StringBuilder hex = new StringBuilder(32);
            for (byte value : digest.digest()) { hex.append(Character.forDigit((value >>> 4) & 15, 16)); hex.append(Character.forDigit(value & 15, 16)); }
            md5 = hex.toString();
            info = HostReflection.invoke(lookup, current, md5);
            if (info == null) {
                String root = (String) HostReflection.invoke(base, current);
                if (root == null || root.isEmpty()) return false;
                if (!root.endsWith("/")) root += "/";
                String targetPath = (String) HostReflection.invoke(path, null, root, "", md5);
                if (targetPath == null || targetPath.isEmpty() || !owner.isActive()) return false;
                File target = new File(targetPath);
                if (!target.isFile()) {
                    File parent = target.getParentFile();
                    if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) return false;
                    try { Files.copy(file.toPath(), target.toPath()); created = target; }
                    catch (java.nio.file.FileAlreadyExistsException raced) { if (!target.isFile()) throw raced; }
                }
                info = transientInfo.newInstance(root);
                int type = header[0] == 'G' && header[1] == 'I' && header[2] == 'F' ? 2 : 1;
                Object[] values = {md5,65,type,(int)file.length(),0,0,"","","",0,1};
                for (int i = 0; i < fields.length; i++) fields[i].set(info, values[i]);
            }
        } else {
            if (!md5.matches("[a-f0-9]{32}")) return false;
            info = HostReflection.invoke(lookup, current, md5);
        }
        if (info == null || !owner.isActive() || !currentOperation.getAsBoolean()) return false;
        HostReflection.invoke(send, current, talker, info, null, null, 0);
        handedOff = true;
        return true;
        } finally {
            if (!handedOff && created != null) Files.deleteIfExists(created.toPath());
        }
    }
}
