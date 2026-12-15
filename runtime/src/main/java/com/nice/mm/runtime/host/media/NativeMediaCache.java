package com.nice.mm.runtime.host.media;

import android.content.ContentValues;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.host.HostProfile;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.io.StringReader;
import org.xmlpull.v1.XmlPullParser;

/** Exact profile-bound native downloads; no host scenes or records are retained here. */
final class NativeMediaCache {
    private final CacheStore store;
    private final Constructor<?> image, file;
    private final Method init, length, videoInfo, videoValues, downloadVideo, queue, send;
    private final Field attachment, attachmentId, attachmentChat, status, total, offset, path;
    private final Object callback;

    NativeMediaCache(CacheStore store, ClassLoader loader) throws Exception {
        this(store, loader, HostProfile.V8078_3180);
    }
    NativeMediaCache(CacheStore store, ClassLoader loader, HostProfile profile) throws Exception {
        this.store = store;
        boolean modern = switch (profile) {
            case V8078_3180 -> false;
            case V8080_3220 -> true;
            default -> throw new UnsupportedOperationException("Native cache profile unsupported");
        };
        Class<?> callbackType = Class.forName("com.tencent.mm.modelbase.v0", false, loader);
        if (!callbackType.isInterface()) throw new NoSuchMethodException("Cache callback type");
        image = Class.forName(modern ? "g61.s0" : "l51.t0", false, loader).getDeclaredConstructor(long.class, long.class, String.class, int.class, callbackType, int.class);
        file = Class.forName(modern ? "l14.l0" : "k04.l0", false, loader).getDeclaredConstructor(long.class, String.class, String.class, callbackType);
        image.setAccessible(true); file.setAccessible(true);
        Class<?> request = Class.forName(modern ? "com.tencent.mm.modelbase.n1" : "com.tencent.mm.modelbase.m1", false, loader);
        if (!request.isAssignableFrom(image.getDeclaringClass()) || !request.isAssignableFrom(file.getDeclaringClass()))
            throw new NoSuchMethodException("Cache scene inheritance");
        init = CacheStore.exact(Class.forName("com.tencent.mm.pluginsdk.model.app.k0", false, loader), modern ? "u" : "s", String.class, true, long.class, String.class, String.class, String.class);
        length = CacheStore.exact(Class.forName("com.tencent.mm.vfs.z6", false, loader), "l", long.class, true, String.class);
        Class<?> logic = Class.forName(modern ? "n71.b2" : "s61.d3", false, loader), info = Class.forName(modern ? "n71.u1" : "s61.v2", false, loader);
        videoInfo = CacheStore.exact(logic, "h", info, true, String.class);
        videoValues = CacheStore.exact(info, "b", ContentValues.class, false);
        downloadVideo = CacheStore.exact(logic, modern ? "F" : "K", int.class, true, String.class);
        Class<?> queueType = Class.forName(modern ? "com.tencent.mm.modelbase.s1" : "com.tencent.mm.modelbase.r1", false, loader);
        queue = CacheStore.exact(Class.forName(modern ? "zp0.j1" : "gp0.j1", false, loader), "e", queueType, true);
        send = CacheStore.exact(queueType, "h", boolean.class, false, request, int.class);
        Class<?> record = Class.forName("com.tencent.mm.pluginsdk.model.app.d", false, loader);
        attachment = CacheStore.field(file.getDeclaringClass(), "g", record);
        attachmentId = CacheStore.field(record, "field_msgInfoId", long.class);
        attachmentChat = CacheStore.field(record, "field_msgInfoTalker", String.class);
        status = CacheStore.field(record, "field_status", long.class);
        total = CacheStore.field(record, "field_totalLen", long.class);
        offset = CacheStore.field(record, "field_offset", long.class);
        path = CacheStore.field(record, "field_fileFullPath", String.class);
        // Stateless handler: no outer instance, generation, message or account is captured by host scenes.
        callback = Proxy.newProxyInstance(callbackType.getClassLoader(), new Class<?>[]{callbackType}, NativeMediaCache::callback);
    }
    private static Object callback(Object proxy, Method method, Object[] args) {
        return switch (method.getName()) {
            case "toString" -> "NiceMediaCache";
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> args != null && args.length == 1 && proxy == args[0];
            default -> null; // verified v0.S(J,J,m1):void
        };
    }
    private boolean send(Object scene) throws Exception {
        store.verify();
        Object current = HostReflection.invoke(queue, null);
        if (current == null) return false;
        store.verify();
        return Boolean.TRUE.equals(HostReflection.invoke(send, current, scene, 0));
    }
    /** Returns true when already complete, or when native submission was accepted. */
    boolean check(CacheMessage message, boolean submit) throws Exception {
        store.verify();
        if (message.localId() <= 0 || message.serverId() <= 0) return false;
        return switch (CacheMessage.normalize(message.type())) {
            case 3 -> image(message, submit);
            case 43 -> video(message, submit);
            case 49 -> file(message, submit);
            default -> false;
        };
    }
    boolean complete(CacheMessage message) throws Exception { return check(message, false); }
    private boolean image(CacheMessage message, boolean submit) throws Exception {
        long[] values = store.image(message.serverId(), false);
        if (values == null || values[0] <= 0) return false;
        long[] original = values[1] > 0 ? store.image(values[1], true) : values;
        if (original != null && original[3] > 0 && original[2] >= original[3]) return true;
        if (!submit) return false;
        store.verify();
        Object scene = image.newInstance(values[0], message.localId(), message.talker(), values[1] > 0 ? 1 : 0, callback, 0);
        return send(scene);
    }
    private boolean video(CacheMessage message, boolean submit) throws Exception {
        if (message.imagePath().isBlank()) return false;
        Object info = HostReflection.invoke(videoInfo, null, message.imagePath());
        if (info == null) return false;
        ContentValues values = (ContentValues) HostReflection.invoke(videoValues, info);
        if (values == null) return false;
        String xml = values.getAsString("reserved4");
        long size = videoLength(xml);
        if (size <= 0) size = numeric(values, "totallen");
        if (size > 0 && numeric(values, "filenowsize") >= size) return true;
        if (!submit) return false;
        store.verify();
        return Integer.valueOf(0).equals(HostReflection.invoke(downloadVideo, null, message.imagePath()));
    }
    /** Match native reserved4 attributes/text, with bounded work on the shared worker. */
    static long videoLength(String xml) throws Exception {
        if (xml == null || xml.isBlank()) return 0;
        if (xml.length() > 1024 * 1024) throw new IllegalStateException("Cache video XML capacity");
        long length = 0, total = 0;
        int start = xml.indexOf('<');
        if (start < 0) return 0;
        var parser = android.util.Xml.newPullParser();
        try {
            parser.setInput(new StringReader(xml.substring(start)));
            String tag = null;
            for (int events = 0, event = parser.getEventType(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
                if (++events > 32768) throw new IllegalStateException("Cache video XML event capacity");
                if (event == XmlPullParser.START_TAG) {
                    tag = parser.getName();
                    for (int i = 0; i < parser.getAttributeCount(); i++) {
                        String name = parser.getAttributeName(i);
                        long value = CacheMessage.number(parser.getAttributeValue(i));
                        if (length <= 0 && "length".equalsIgnoreCase(name) && value > 0) length = value;
                        if (total <= 0 && "totallen".equalsIgnoreCase(name) && value > 0) total = value;
                    }
                } else if (event == XmlPullParser.TEXT) {
                    long value = CacheMessage.number(parser.getText());
                    if (length <= 0 && "length".equalsIgnoreCase(tag) && value > 0) length = value;
                    if (total <= 0 && "totallen".equalsIgnoreCase(tag) && value > 0) total = value;
                } else if (event == XmlPullParser.END_TAG) tag = null;
            }
        } catch (org.xmlpull.v1.XmlPullParserException | java.io.IOException malformed) {
            // Source keeps already parsed values when trailing XML is malformed.
        }
        return length > 0 ? length : total;
    }
    private static long numeric(ContentValues values, String key) {
        Long value = values.getAsLong(key); return value == null ? 0 : value;
    }
    private boolean owns(Object record, CacheMessage message) throws Exception {
        return record != null && attachmentId.getLong(record) == message.localId() && message.talker().equals(attachmentChat.get(record));
    }
    private boolean ready(Object record, CacheMessage message) throws Exception {
        if (!owns(record, message) || status.getLong(record) != 199) return false;
        long size = total.getLong(record);
        String location = (String) path.get(record);
        if (size <= 0 || offset.getLong(record) != size || location == null || location.isBlank()) return false;
        store.verify();
        return Long.valueOf(size).equals(HostReflection.invoke(length, null, location));
    }
    private boolean file(CacheMessage message, boolean submit) throws Exception {
        String mediaId = CacheMessage.tag(message.content(), "attachid");
        Object scene = file.newInstance(message.localId(), message.talker(), mediaId, callback);
        Object record = attachment.get(scene);
        if (ready(record, message)) return true;
        if (!submit) return false;
        if (!owns(record, message)) {
            store.verify();
            mediaId = (String) HostReflection.invoke(init, null, message.localId(), message.talker(), message.content(), null);
            if (mediaId == null || mediaId.isBlank()) return false;
            store.verify();
            scene = file.newInstance(message.localId(), message.talker(), mediaId, callback);
            record = attachment.get(scene);
            if (!owns(record, message)) return false;
            if (ready(record, message)) return true;
        }
        return send(scene);
    }
}
