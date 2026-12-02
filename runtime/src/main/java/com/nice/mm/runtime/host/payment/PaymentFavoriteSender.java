package com.nice.mm.runtime.host.payment;

import android.content.Context;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostEnvironment;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Native favorite lookup by local identity, without retaining favorite content or account storage. */
public final class PaymentFavoriteSender implements com.nice.mm.core.lifecycle.DeferredCleanup {
    private final FeatureContext owner;
    private final PaymentDirectory accountDirectory;
    private final Context application;
    private final Class<?> serviceType;
    private final Method service, storage, get, send;
    private final Field localId, type, proto, data, xml;
    private final PaymentFileSender files;
    private final Method voicePath, download, vfsRead, vfsExists;
    private final PaymentComponentQueue main;
    private static final com.nice.mm.core.lifecycle.ResourceBudget DOWNLOADS = new com.nice.mm.core.lifecycle.ResourceBudget(32, 32, 8);
    // In-flight calls retain their permits until they really return, including after generation close.
    private static final com.nice.mm.core.lifecycle.ResourceBudget ACTIVE_DOWNLOADS = new com.nice.mm.core.lifecycle.ResourceBudget(4, 4, 8);
    private static final com.nice.mm.core.lifecycle.ResourceBudget VFS_COPIES = new com.nice.mm.core.lifecycle.ResourceBudget(2, 2, 8);
    private final java.util.Map<String, AutoCloseable> pending = new java.util.HashMap<>();
    // Monitor capacity is independent of the existing payment/friend consumers, across generations.
    private static final com.nice.mm.core.lifecycle.ResourceBudget MONITOR_DOWNLOADS =
            new com.nice.mm.core.lifecycle.ResourceBudget(java.util.Map.of("group_leave_monitor", 32L));
    private static final com.nice.mm.core.lifecycle.ResourceBudget MONITOR_ACTIVE_DOWNLOADS =
            new com.nice.mm.core.lifecycle.ResourceBudget(java.util.Map.of("group_leave_monitor", 4L));
    private static final com.nice.mm.core.lifecycle.ResourceBudget MONITOR_VFS_COPIES =
            new com.nice.mm.core.lifecycle.ResourceBudget(java.util.Map.of("group_leave_monitor", 2L));
    private final java.util.Map<String, MonitorPending> monitorPending = new java.util.HashMap<>();
    private boolean monitorClosed;
    private static final class MonitorPending {
        final String key, recipient;
        final long id, deadline;
        final AutoCloseable permit;
        boolean inFlight, terminal, pollAfterExit;
        MonitorPending(String key, String recipient, long id, long deadline, AutoCloseable permit) {
            this.key = key; this.recipient = recipient; this.id = id; this.deadline = deadline; this.permit = permit;
        }
    }
    private boolean monitor() { return "group_leave_monitor".equals(owner.id()); }
    private final PaymentVoiceSender voices;
    public PaymentFavoriteSender(FeatureContext owner, Context context, long version, ClassLoader loader, PaymentDirectory accountDirectory) throws Exception {
        HostEnvironment.requireWorker();
        if (version != 3180L) throw new IllegalArgumentException("Payment favorite version unsupported");
        this.owner = owner;
        this.accountDirectory = java.util.Objects.requireNonNull(accountDirectory);
        Context app = context.getApplicationContext(); application = app == null ? context : app;
        serviceType = Class.forName("tc2.h6", false, loader);
        service = Class.forName("ph5.n0", false, loader).getDeclaredMethod("c", Class.class);
        storage = Class.forName("com.tencent.mm.plugin.fav.o", false, loader).getDeclaredMethod("sj");
        get = Class.forName("tc2.h5", false, loader).getDeclaredMethod("H", long.class);
        Class<?> item = Class.forName("tc2.m3", false, loader);
        localId = item.getField("field_localId");
        type = item.getField("field_type");
        xml = item.getField("field_xml");
        files = new PaymentFileSender(owner, version, loader);
        proto = item.getField("field_favProto");
        data = Class.forName("pc5.mr0", false, loader).getField("f");
        voicePath = Class.forName("tc2.s2", false, loader).getDeclaredMethod("y", Class.forName("pc5.rq0", false, loader));
        voicePath.setAccessible(true);
        download = Class.forName("tc2.s2", false, loader).getDeclaredMethod("F0", item, boolean.class);
        download.setAccessible(true);
        Class<?> vfs = Class.forName("com.tencent.mm.vfs.z6", false, loader);
        vfsRead = vfs.getDeclaredMethod("E", String.class);
        vfsExists = vfs.getDeclaredMethod("j", String.class);
        if (vfsRead.getReturnType() != java.io.InputStream.class || vfsExists.getReturnType() != boolean.class)
            throw new NoSuchMethodException("Payment favorite VFS signature");
        vfsRead.setAccessible(true); vfsExists.setAccessible(true);
        main = new PaymentComponentQueue(owner);
        owner.own(this);
        voices = new PaymentVoiceSender(owner, context, version, loader);
        send = Class.forName("com.tencent.mm.plugin.fav.ui.x5", false, loader).getDeclaredMethod("j",
                Context.class, String.class, String.class, boolean.class, item, Runnable.class);
        if (!Modifier.isStatic(service.getModifiers()) || !Modifier.isStatic(send.getModifiers())
                || send.getReturnType() != void.class || get.getReturnType() != item || localId.getType() != long.class)
            throw new NoSuchMethodException("Payment favorite signature");
        service.setAccessible(true); storage.setAccessible(true); get.setAccessible(true); send.setAccessible(true);
    }
    @Override public void close() {
        main.close();
        synchronized (pending) {
            for (AutoCloseable permit : pending.values()) try { permit.close(); } catch (Exception failure) { owner.report(failure); }
            pending.clear();
        }
        synchronized (monitorPending) {
            monitorClosed = true;
            for (MonitorPending item : java.util.List.copyOf(monitorPending.values())) finishMonitor(item);
        }
    }
    @Override public boolean cleanupComplete() {
        synchronized (monitorPending) { return monitorPending.isEmpty(); }
    }
    public boolean send(String talker, String content) throws Exception {
        HostEnvironment.requireWorker();
        if (!owner.isActive()) return false;
        accountDirectory.verifyAccount();
        if (talker == null || talker.isEmpty() || talker.length() > 512 || content == null || !content.matches("[0-9]{1,19}")) return false;
        long id;
        try { id = Long.parseLong(content); } catch (NumberFormatException invalid) { return false; }
        if (id <= 0) return false;
        Object current = HostReflection.invoke(service, null, serviceType);
        if (!storage.getDeclaringClass().isInstance(current) || !owner.isActive()) return false;
        Object database = HostReflection.invoke(storage, current);
        if (database == null || !owner.isActive()) return false;
        Object favorite = HostReflection.invoke(get, database, id);
        if (favorite == null || localId.getLong(favorite) != id || !owner.isActive()) return false;
        if (type.getInt(favorite) == 3) {
            Object protocol = proto.get(favorite);
            Object entries = protocol == null ? null : data.get(protocol);
            if (!(entries instanceof java.util.List<?> list) || list.isEmpty()) return false;
            String path = resolveVoicePath(favorite, list.get(0));
            if (available(path)) return sendVoice(talker, path);
            if (monitor()) return startMonitorDownload(talker, id);
            String key = talker + ":" + id;
            synchronized (pending) {
                if (pending.containsKey(key)) return true;
                if (pending.size() >= 32 || !owner.isActive()) return false;
                pending.put(key, DOWNLOADS.reserve(owner.id(), 1));
            }
            long deadline = android.os.SystemClock.elapsedRealtime() + 60000;
            try {
                owner.submit(() -> {
                    try {
                        if (!owner.isActive() || android.os.SystemClock.elapsedRealtime() >= deadline) { releasePending(key); return; }
                        accountDirectory.verifyAccount();
                        try (AutoCloseable active = ACTIVE_DOWNLOADS.reserve(owner.id(), 1)) {
                            if (!owner.isActive()) { releasePending(key); return; }
                            HostReflection.invoke(download, null, favorite, true);
                        }
                        poll(talker, id, key, deadline);
                    } catch (Exception failure) { releasePending(key); owner.report(failure); }
                });
                return true;
            } catch (RuntimeException failure) {
                releasePending(key);
                throw failure;
            }
        }
        if (type.getInt(favorite) == 19) {
            String text = (String) xml.get(favorite);
            if (text != null && text.length() <= 131072) {
                String brand = section(text, "appbranditem");
                String user = value(brand, "username");
                if (!user.isBlank()) {
                    String title = value(text, "desc", "datatitle", "title");
                    String details = value(text, "datadesc", "sourcedisplayname");
                    return files.sendMiniProgram(talker, title.isBlank() ? "小程序" : title.substring(0, Math.min(128, title.length())),
                            details.substring(0, Math.min(256, details.length())), user, value(brand, "pagepath"), value(brand, "appid"));
                }
            }
        }
        HostReflection.invoke(send, null, application, talker, "", false, favorite, null);
        return true;
    }
    /** One admitted monitor task per pending favorite; only its afterExit may schedule another. */
    private boolean startMonitorDownload(String recipient, long id) throws Exception {
        String key = recipient + ":" + id;
        MonitorPending item;
        synchronized (monitorPending) {
            if (monitorPending.containsKey(key)) return true;
            if (monitorClosed || !owner.isActive() || monitorPending.size() >= 32) return false;
            item = new MonitorPending(key, recipient, id, android.os.SystemClock.elapsedRealtime() + 60000L,
                    MONITOR_DOWNLOADS.reserve(owner.id(), 1));
            monitorPending.put(key, item);
        }
        submitMonitor(item, () -> {
            accountDirectory.verifyAccount();
            // Reacquire on entry: a queued monitor task retains identities, never a host favorite graph.
            Object current = HostReflection.invoke(service, null, serviceType);
            Object database = HostReflection.invoke(storage, current);
            Object favorite = HostReflection.invoke(get, database, id);
            if (favorite == null || localId.getLong(favorite) != id) { finishMonitor(item); return; }
            try (AutoCloseable active = MONITOR_ACTIVE_DOWNLOADS.reserve(owner.id(), 1)) {
                if (!monitorCurrent(item)) { finishMonitor(item); return; }
                HostReflection.invoke(download, null, favorite, true);
            }
            synchronized (monitorPending) { if (monitorCurrent(item)) item.pollAfterExit = true; }
        });
        return true;
    }

    private boolean monitorCurrent(MonitorPending item) {
        synchronized (monitorPending) {
            return !monitorClosed && !item.terminal && owner.isActive()
                    && monitorPending.get(item.key) == item
                    && android.os.SystemClock.elapsedRealtime() < item.deadline;
        }
    }

    @FunctionalInterface private interface MonitorAction { void run() throws Exception; }

    private void submitMonitor(MonitorPending item, MonitorAction action) {
        synchronized (monitorPending) {
            if (!monitorCurrent(item)) { finishMonitor(item); return; }
            if (item.inFlight) throw new IllegalStateException("Group leave favorite task overlap");
            item.inFlight = true;
        }
        try {
            owner.submit(() -> {
                try {
                    if (!monitorCurrent(item)) { finishMonitor(item); return; }
                    action.run();
                } catch (Throwable failure) { finishMonitor(item); owner.report(failure); }
            }, () -> monitorExited(item));
        } catch (RuntimeException | Error failure) {
            finishMonitor(item);
            monitorExited(item);
            throw failure;
        }
    }

    private void monitorExited(MonitorPending item) {
        boolean poll;
        synchronized (monitorPending) {
            item.inFlight = false;
            if (!monitorCurrent(item)) item.terminal = true;
            poll = !item.terminal && item.pollAfterExit;
            item.pollAfterExit = false;
            if (item.terminal) finishMonitor(item);
        }
        if (poll && !main.postDelayed(() -> {
            try { submitMonitor(item, () -> pollMonitor(item)); }
            catch (RuntimeException | Error failure) { owner.report(failure); }
        }, 500L)) finishMonitor(item);
    }

    private void pollMonitor(MonitorPending item) throws Exception {
        accountDirectory.verifyAccount();
        Object current = HostReflection.invoke(service, null, serviceType);
        Object db = HostReflection.invoke(storage, current);
        Object favorite = HostReflection.invoke(get, db, item.id);
        if (favorite == null || localId.getLong(favorite) != item.id) { finishMonitor(item); return; }
        Object protocol = proto.get(favorite);
        Object entries = protocol == null ? null : data.get(protocol);
        if (!(entries instanceof java.util.List<?> list) || list.isEmpty()) { finishMonitor(item); return; }
        String path = resolveVoicePath(favorite, list.get(0));
        if (available(path)) {
            try {
                if (monitorCurrent(item) && !sendVoice(item.recipient, path))
                    owner.report(new IllegalStateException("Group leave favorite voice send failed"));
            } finally { finishMonitor(item); }
        } else synchronized (monitorPending) { if (monitorCurrent(item)) item.pollAfterExit = true; }
    }

    private void finishMonitor(MonitorPending item) {
        synchronized (monitorPending) {
            item.terminal = true;
            item.pollAfterExit = false;
            if (item.inFlight || !monitorPending.remove(item.key, item)) return;
            try { item.permit.close(); } catch (Exception failure) { owner.reportCleanup(failure); }
        }
    }

    private void poll(String recipient, long id, String key, long deadline) {
        if (!owner.isActive() || android.os.SystemClock.elapsedRealtime() >= deadline) { releasePending(key); return; }
        if (!main.postDelayed(() -> {
            try { owner.submit(() -> {
                try {
                    if (!owner.isActive() || android.os.SystemClock.elapsedRealtime() >= deadline) { releasePending(key); return; }
                    accountDirectory.verifyAccount();
                    Object current = HostReflection.invoke(service, null, serviceType);
                    Object db = HostReflection.invoke(storage, current);
                    Object favorite = HostReflection.invoke(get, db, id);
                    if (favorite == null || localId.getLong(favorite) != id) { releasePending(key); return; }
                    Object protocol = proto.get(favorite);
                    Object entries = protocol == null ? null : data.get(protocol);
                    if (!(entries instanceof java.util.List<?> list) || list.isEmpty()) { releasePending(key); return; }
                    String path = resolveVoicePath(favorite, list.get(0));
                    if (available(path)) {
                        try {
                            if (!sendVoice(recipient, path)) owner.report(new IllegalStateException("Payment favorite voice send failed"));
                        } finally { releasePending(key); }
                    } else poll(recipient, id, key, deadline);
                } catch (Exception failure) { releasePending(key); owner.report(failure); }
            }); } catch (RuntimeException failure) { releasePending(key); owner.report(failure); }
        }, 500)) releasePending(key);
    }
    private void releasePending(String key) {
        AutoCloseable permit;
        synchronized (pending) { permit = pending.remove(key); }
        if (permit != null) try { permit.close(); } catch (Exception failure) { owner.report(failure); }
    }
    private String resolveVoicePath(Object favorite, Object entry) throws Exception {
        String canonical = (String) HostReflection.invoke(voicePath, null, entry);
        if (available(canonical)) return canonical;
        java.util.Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        java.util.ArrayDeque<Object[]> queue = new java.util.ArrayDeque<>();
        queue.add(new Object[] {entry, 0}); queue.add(new Object[] {favorite, 0});
        String dataId = "";
        for (String fieldName : new String[] {"T", "Z"}) {
            try { Object id = entry.getClass().getField(fieldName).get(entry);
                if (id instanceof String text && !text.isBlank() && text.length() <= 4096) { dataId = text; break; }
            } catch (ReflectiveOperationException ignored) { }
        }
        String selected = null; int best = Integer.MIN_VALUE;
        long deadline = android.os.SystemClock.elapsedRealtime() + 1000;
        while (!queue.isEmpty() && seen.size() < 256 && owner.isActive()
                && !Thread.currentThread().isInterrupted() && android.os.SystemClock.elapsedRealtime() < deadline) {
            Object[] next = queue.removeFirst(); Object value = next[0]; int depth = (Integer) next[1];
            if (value == null || depth > 4 || !seen.add(value)) continue;
            if (value instanceof String path) {
                if (path.length() > 4096 || !path.contains("/") || !available(path)) continue;
                String lower = path.toLowerCase(java.util.Locale.US);
                String filename = new java.io.File(path).getName();
                int score = lower.endsWith("_t") ? -30 : 12;
                if (!dataId.isEmpty()) {
                    if (filename.equals(dataId)) score += 30;
                    if (filename.startsWith(dataId)) score += 24;
                    if (path.contains(dataId)) score += 18;
                }
                if (new java.io.File(path).isFile() && new java.io.File(path).length() > 0) score += 2;
                if (lower.endsWith(".silk") || lower.endsWith(".slk") || lower.endsWith(".amr")
                        || lower.endsWith(".spx") || lower.endsWith(".speex") || lower.endsWith(".mp3")) score += 16;
                if (lower.contains("/favorite") || lower.contains("/fav/")) score += 4;
                if (lower.contains("voice")) score += 4;
                if (score > best) { best = score; selected = path; }
                continue;
            }
            if (depth == 4) continue;
            if (value instanceof java.util.Collection<?> items) {
                for (Object item : items) { if (queue.size() >= 256) break; if (item != null) queue.add(new Object[] {item, depth + 1}); }
                continue;
            }
            if (value instanceof Object[] items) {
                for (Object item : items) { if (queue.size() >= 256) break; if (item != null) queue.add(new Object[] {item, depth + 1}); }
                continue;
            }
            String name = value.getClass().getName();
            if (name.startsWith("android.") || name.startsWith("java.")) continue;
            for (Class<?> cls = value.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
                for (Field field : cls.getDeclaredFields()) {
                    if (field.getType().isPrimitive() || Modifier.isStatic(field.getModifiers()) || queue.size() >= 256) continue;
                    try { field.setAccessible(true); Object child = field.get(value);
                        if (child != null) queue.add(new Object[] {child, depth + 1});
                    } catch (IllegalAccessException | RuntimeException ignored) { }
                }
            }
        }
        return selected == null ? canonical : selected;
    }
    private boolean available(String path) throws Exception {
        return path != null && !path.isEmpty() && path.length() <= 4096
                && (new java.io.File(path).isFile() || Boolean.TRUE.equals(HostReflection.invoke(vfsExists, null, path)));
    }
    private boolean sendVoice(String recipient, String path) throws Exception {
        if (!owner.isActive()) return false;
        accountDirectory.verifyAccount();
        if (new java.io.File(path).isFile()) return voices.send(recipient, path);
        try (AutoCloseable copyPermit = (monitor() ? MONITOR_VFS_COPIES : VFS_COPIES).reserve(owner.id(), 1)) {
        if (!owner.isActive()) return false;
        java.io.File temporary = java.io.File.createTempFile("nice_favorite_voice_", ".silk", application.getCacheDir());
        try {
            try (java.io.InputStream input = (java.io.InputStream) HostReflection.invoke(vfsRead, null, path);
                 java.io.OutputStream output = new java.io.FileOutputStream(temporary)) {
                if (input == null) return false;
                byte[] buffer = new byte[16384];
                long total = 0, deadline = android.os.SystemClock.elapsedRealtime() + 15000;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (!owner.isActive() || Thread.currentThread().isInterrupted()
                            || android.os.SystemClock.elapsedRealtime() > deadline || (total += count) > 10L * 1024 * 1024) return false;
                    output.write(buffer, 0, count);
                }
            }
            return temporary.length() > 0 && voices.send(recipient, temporary.getAbsolutePath());
        } finally {
            if (temporary.exists() && !temporary.delete()) owner.report(new IllegalStateException("Payment favorite voice cleanup failed"));
        }
    }
    }
    private static String section(String xml, String tag) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("<" + tag + "(?:\\s[^>]*)?>(.*?)</" + tag + ">",
                java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.DOTALL).matcher(xml);
        return matcher.find() ? matcher.group(1) : "";
    }
    private static String value(String xml, String... tags) {
        for (String tag : tags) {
            String text = section(xml, tag).trim();
            if (text.startsWith("<![CDATA[") && text.endsWith("]]>")) text = text.substring(9, text.length() - 3);
            text = android.text.Html.fromHtml(text, android.text.Html.FROM_HTML_MODE_LEGACY).toString()
                    .replace('\uFFFC', ' ').replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]", "")
                    .replaceAll("\\s+", " ").trim();
            if (!text.isBlank()) return text;
        }
        return "";
    }
}
