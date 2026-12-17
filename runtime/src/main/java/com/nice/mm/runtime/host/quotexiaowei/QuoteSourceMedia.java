package com.nice.mm.runtime.host.quotexiaowei;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.View;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.xiaowei.QuoteXiaoweiOperation.Source;
import com.nice.mm.runtime.config.QuoteXiaoweiProtocol;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.platform.MessageStorage;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Installation resolves metadata; quote callbacks only read scalars, all file work stays on workers. */
final class QuoteSourceMedia {
    record Input(String localImage, String fileId, String aesKey, String md5, String fileType,
                 String quotedText, Original download) {
        Input(String localImage, String fileId, String aesKey, String md5, String fileType, String quotedText) {
            this(localImage, fileId, aesKey, md5, fileType, quotedText, null);
        }
        Input(String localImage, String fileId, String aesKey, String md5, String fileType) {
            this(localImage, fileId, aesKey, md5, fileType, null);
        }
        boolean text() { return quotedText != null; }
        @Override public String toString() { return "QuoteInput"; }
    }
    static final class ImageFailure extends IOException {
        private static final long serialVersionUID = 1L;
        final String hint;
        ImageFailure(String hint) { this(hint, null); }
        private ImageFailure(String hint, Throwable cause) { super(null, cause); this.hint = hint; }
    }

    private static final String CONVERSION_FAILED = "微信图片格式转换失败，请在微信中查看原图后重新引用";
    private final FeatureContext context;
    private final HostDirectory directory;
    private final WeakReference<Object> database;
    private final String account;
    private final MessageStorage storage;
    private final Method stored, kernelStorage, mediaReady, self, ready, footerTalker, imageStore, bestImage, open;
    private final Field databaseField, quoteView, footerContext, quoteMessage;
    private final Field localId, serverId, talker, type, direction, flags;
    private final Field content;
    private final Constructor<?> imageXml;
    private final Method fromXml, bigFile, middleFile, aesKey, md5;
    final Method quote;

    QuoteSourceMedia(FeatureContext context, Application app, DeferredCleanup cleanup) throws Exception {
        HostEnvironment.requireWorker();
        this.context = context;
        ClassLoader loader = app.getClassLoader();
        if (context.hostProfile() != HostProfile.V8080_3220)
            throw new UnsupportedOperationException("Quote image profile unsupported");
        directory = context.capability(HostDomains.DIRECTORY, cleanup).get();
        account = directory.account();
        if (account == null || account.isBlank()) throw new IllegalStateException("Quote account unavailable");
        database = new WeakReference<>(directory.databaseIdentity());
        Class<?> kernel = type(loader, "zp0.j1");
        kernelStorage = exact(kernel, "x", true, null);
        mediaReady = exact(kernelStorage.getReturnType(), "m", false, boolean.class);
        databaseField = HostReflection.findField(kernelStorage.getReturnType(), "f");
        self = exact(type(loader, "w41.z1"), "u", true, String.class);
        ready = exact(kernel, "a", true, boolean.class);
        Class<?> message = type(loader, "com.tencent.mm.storage.f9");
        localId = field(message, "field_msgId", long.class);
        serverId = field(message, "field_msgSvrId", long.class);
        talker = field(message, "field_talker", String.class);
        type = field(message, "field_type", int.class);
        direction = field(message, "field_isSend", int.class);
        flags = field(message, "F", int.class);
        content = field(message, "field_content", String.class);
        Class<?> footer = type(loader, "com.tencent.mm.pluginsdk.ui.chat.ChatFooter");
        Class<?> composer = type(loader, "com.tencent.mm.pluginsdk.ui.chat.f5");
        quote = exact(footer, "Q0", false, boolean.class,
                String.class, Integer.class, java.util.HashMap.class);
        quoteView = HostReflection.findField(footer, "N");
        footerContext = field(footer, "A3", composer);
        footerTalker = exact(composer, "c", false, String.class);
        quoteMessage = field(type(loader, "com.tencent.mm.storage.ca"), "a", message);
        if (!View.class.isAssignableFrom(quoteView.getType()) || Modifier.isStatic(quoteView.getModifiers()))
            throw new NoSuchFieldException("Quote view descriptor");
        storage = new MessageStorage(loader, context.hostProfile());
        Class<?> store = type(loader, "com.tencent.mm.storage.g9");
        // 3220 O3 is msgSeq. U3 is the independently verified server-ID lookup.
        stored = exact(store, "U3", false, message, String.class, long.class);
        Class<?> images = type(loader, "g61.k0");
        imageStore = exact(type(loader, "g61.a1"), "Hj", true, images);
        bestImage = exact(images, "M2", false, String.class, message);
        open = exact(type(loader, "com.tencent.mm.vfs.z6"), "E", true, InputStream.class, String.class);
        Class<?> xml = type(loader, "y95.a");
        imageXml = xml.getDeclaredConstructor();
        imageXml.setAccessible(true);
        fromXml = HostReflection.findMethod(xml, "fromXml", String.class);
        if (Modifier.isStatic(fromXml.getModifiers())) throw new NoSuchMethodException("Quote image XML descriptor");
        bigFile = exact(xml, "j", false, String.class);
        middleFile = exact(xml, "k", false, String.class);
        aesKey = exact(xml, "getAeskey", false, String.class);
        md5 = exact(xml, "getMd5", false, String.class);
        requireCurrent();
    }

    String account() { return account; }

    /** Constant-work native getters only; this never queries SQL or touches image files. */
    boolean currentIdentity() {
        if (!context.isActive()) return false;
        try {
            Object db = database.get();
            if (db == null || !Boolean.TRUE.equals(HostReflection.invoke(ready, null))
                    || !account.equals(HostReflection.invoke(self, null))) return false;
            Object kernel = HostReflection.invoke(kernelStorage, null);
            return kernel != null && databaseField.get(kernel) == db;
        } catch (Exception | LinkageError failure) { return false; }
    }

    void requireCurrent() throws Exception {
        HostEnvironment.requireWorker();
        if (Thread.currentThread().isInterrupted() || !currentIdentity()
                || database.get() != directory.databaseIdentity()) {
            if (context.isActive()) context.requestReinstallation();
            throw new IllegalStateException("Quote account changed");
        }
    }

    private void requireMediaReady() throws Exception {
        Object kernel = HostReflection.invoke(kernelStorage, null);
        if (kernel == null || !Boolean.TRUE.equals(HostReflection.invoke(mediaReady, kernel)))
            throw new IOException("Quote image storage unavailable");
    }

    boolean hasQuote(Object footer) throws IllegalAccessException {
        return quoteView.get(footer) instanceof View view && view.isShown();
    }
    Source capture(Object footer) throws Exception {
        if (!currentIdentity() || !(quoteView.get(footer) instanceof View view) || !view.isShown()) return null;
        Object tag = view.getTag();
        if (!quoteMessage.getDeclaringClass().isInstance(tag)) return null;
        Object source = quoteMessage.get(tag);
        if (source == null) return null;
        int kind = type.getInt(source);
        if ((kind != 1 && kind != 3) || direction.getInt(source) != 0
                || (flags.getInt(source) & 4) != 0) return null;
        String chat = (String) talker.get(source);
        String target = (String) HostReflection.invoke(footerTalker, footerContext.get(footer));
        if (!ordinaryChat(chat) || !chat.equals(target)) return null;
        long id = localId.getLong(source), server = serverId.getLong(source);
        if (id <= 0 || server <= 0) return null;
        return new Source(chat, id, server, kind == 1);
    }

    private static boolean ordinaryChat(String chat) {
        if (chat == null || chat.isBlank() || chat.length() > 512 || chat.startsWith("gh_")) return false;
        if (chat.endsWith("@chatroom") || chat.endsWith("@im.chatroom")) return true;
        return !chat.contains("@") && !java.util.Set.of("filehelper", "weixin", "fmessage", "tmessage", "qqmail",
                "floatbottle", "medianote", "newsapp", "masssend", "feedsapp", "blogapp").contains(chat);
    }

    Input prepare(Source source, File destination, BooleanSupplier current) throws Exception {
        return prepare(source, destination, current, null);
    }
    Input prepare(Source source, File destination, BooleanSupplier current, Original completed) throws Exception {
        requireCurrent();
        if (!current.getAsBoolean()) throw new IOException("Quote image retired");
        Object row = HostReflection.invoke(stored, storage.get(), source.talker(), source.serverId());
        if (row == null || localId.getLong(row) != source.localId() || serverId.getLong(row) != source.serverId()
                || !source.talker().equals(talker.get(row)) || type.getInt(row) != (source.text() ? 1 : 3) || direction.getInt(row) != 0
                || (flags.getInt(row) & 4) != 0) throw new IOException("Quote image unavailable");
        if (source.text()) {
            String text = (String) content.get(row);
            if (text != null && (source.talker().endsWith("@chatroom") || source.talker().endsWith("@im.chatroom"))) {
                int end = text.indexOf(":\n");
                if (end > 0 && end <= 128 && text.substring(0, end).matches("[a-zA-Z0-9_@.-]+"))
                    text = text.substring(end + 2);
            }
            if (text == null || text.isBlank() || text.length() > QuoteXiaoweiProtocol.MAX_QUOTE_CHARS)
                throw new IOException("Quote text unavailable or oversized");
            requireCurrent();
            if (!current.getAsBoolean()) throw new IOException("Quote retired");
            return new Input(null, null, null, null, null, text);
        }
        Input descriptor = descriptor(row, destination);
        requireMediaReady();
        Object images = HostReflection.invoke(imageStore, null);
        if (images == null) throw new IOException("Quote image storage unavailable");
        ClassLoader loader = imageStore.getDeclaringClass().getClassLoader();
        Class<?> infoType = type(loader, "g61.a0");
        Method received = exact(imageStore.getReturnType(), "K3", false, infoType, String.class, long.class);
        Object info = HostReflection.invoke(received, images, source.talker(), source.serverId());
        Field id = field(infoType, "a", long.class);
        long imageId = info == null ? 0 : id.getLong(info);
        if (imageId > 0) {
            long local = field(infoType, "o", long.class).getLong(info);
            if (field(infoType, "b", long.class).getLong(info) != source.serverId()
                    || (local > 0 && local != source.localId()))
                throw new ImageFailure("引用图片记录不匹配，请重新引用");
        }
        long hdId = imageId > 0 ? field(infoType, "q", long.class).getLong(info) : 0;
        if (completed != null && !completed.matches(source, imageId, hdId, descriptor.md5()))
            throw new ImageFailure("引用图片已变化，请重新引用");
        // M2 can return a compressed copy when the linked HD record has not finished.
        // It also requires the normal record to be complete, even after a direct HD download.
        String path = hdId > 0 ? hdPath(loader, images, row, infoType, id, hdId)
                : (String) HostReflection.invoke(bestImage, images, row);
        requireCurrent();
        requireMediaReady();
        checkCurrent(current);
        if (path == null) {
            if (completed != null) throw new ImageFailure("微信下载结束后未找到完整原图，请重新引用");
            if (destination.exists() && (!destination.isFile() || destination.length() != 0))
                throw new IOException("Quote image destination is not empty");
            // Without a native image record retain the existing message-descriptor path.
            if (imageId <= 0) return descriptor;
            Original request = new Original(loader, source, imageId, hdId, descriptor.md5());
            return new Input(descriptor.localImage(), descriptor.fileId(), descriptor.aesKey(), descriptor.md5(),
                    descriptor.fileType(), null, request);
        }
        if (path.isBlank() || path.length() > 4096) throw new IOException("Quote image cache path unavailable");
        requireCurrent();
        copyImage(open, path, destination, current);
        requireCurrent();
        if (!current.getAsBoolean()) throw new IOException("Quote image retired");
        return descriptor;
    }

    private String hdPath(ClassLoader loader, Object images, Object row, Class<?> infoType, Field id, long hdId)
            throws Exception {
        Object hd = HostReflection.invoke(exact(imageStore.getReturnType(), "u3", false, infoType, Long.class), images, hdId);
        if (hd == null || id.getLong(hd) != hdId) throw new ImageFailure("微信原图记录不可用，请重新引用");
        if (!Boolean.TRUE.equals(HostReflection.invoke(exact(infoType, "l", false, boolean.class), hd))) return null;
        String name = (String) field(infoType, "e", String.class).get(hd);
        if (name == null || name.isBlank()) return null;
        Class<?> kind = type(loader, "jv5.e0");
        Object resolver = HostReflection.invoke(exact(type(loader, "fi5.n0"), "c", true, type(loader, "fi5.m"),
                Class.class), null, type(loader, "ep3.u0"));
        // The 3220 gallery resolves the received HD file through d3.y -> Mj with e0.g.
        Method path = exact(type(loader, "mc0.b"), "Mj", false, String.class, type(loader, "com.tencent.mm.storage.f9"),
                kind, String.class, String.class, String.class);
        String value = (String) HostReflection.invoke(path, resolver, row, HostReflection.findField(kind, "g").get(null),
                name, "", "");
        if (value == null || value.isBlank() || value.length() > 4096)
            throw new ImageFailure("微信原图路径不可用，请重新引用");
        Method exists = exact(open.getDeclaringClass(), "j", true, boolean.class, String.class);
        return Boolean.TRUE.equals(HostReflection.invoke(exists, null, value)) ? value : null;
    }

    /** One listener on the native gallery queue. Resolve descriptors on the preparation worker. */
    static final class Original {
        private final Source source;
        private final long imageId, hdId;
        private final String digest;
        private final int mode;
        private final Class<?> service;
        private final Method lookup, queue, add, remove, done, canceled;
        private final Object talker, listener;
        private volatile Object manager;
        private Consumer<Boolean> completion;

        Original(ClassLoader loader, Source source, long imageId, long hdId, String digest) throws Exception {
            this.source = source;
            this.imageId = imageId;
            this.hdId = hdId;
            this.digest = digest;
            mode = hdId > 0 ? 1 : 0;
            service = type(loader, "ma0.y");
            lookup = exact(type(loader, "fi5.n0"), "c", true, type(loader, "fi5.m"), Class.class);
            queue = exact(type(loader, "la0.e"), "Hj", false, type(loader, "ma0.x"));
            Class<?> channel = type(loader, "g61.j"), callback = type(loader, "ma0.w");
            Class<?> identity = type(loader, "com.tencent.mm.plugin.msg.MsgIdTalker");
            talker = identity.getDeclaredConstructor(long.class, String.class).newInstance(source.localId(), source.talker());
            add = exact(channel, "b", false, int.class, long.class, identity, int.class, Object.class,
                    int.class, callback, int.class, boolean.class);
            remove = exact(channel, "g", false, boolean.class, long.class, identity, int.class, callback);
            done = exact(callback, "d", false, void.class, long.class, long.class, String.class, int.class,
                    int.class, Object.class, int.class, int.class, String.class, type(loader, "com.tencent.mm.modelbase.n1"));
            canceled = exact(callback, "l", false, void.class, long.class, long.class, String.class, int.class,
                    int.class, Object.class);
            listener = Proxy.newProxyInstance(loader, new Class<?>[]{callback}, this::event);
        }
        boolean matches(Source row, long image, long hd, String md5) {
            return source.equals(row) && imageId == image && hdId == hd && digest.equals(md5);
        }
        // Registration and per-listener removal run on the host main queue, like its gallery.
        void start(Consumer<Boolean> callback) throws Exception {
            Object owner = HostReflection.invoke(lookup, null, service);
            Object target = HostReflection.invoke(queue, owner);
            if (target == null) throw new ImageFailure("微信图片下载服务暂不可用");
            synchronized (this) {
                completion = callback;
                manager = target;
            }
            int code = (int) HostReflection.invoke(add, target, imageId, talker, mode, this, 0, listener, 0, false);
            // The native queue uses -2 while a just-finished scene is notifying existing listeners.
            // Re-read its file once, with exactly the same checks as for the completion callback.
            if (code != 0) finish(code == -2);
        }
        private Object event(Object proxy, Method method, Object[] args) {
            if (method.getDeclaringClass() == Object.class) return switch (method.getName()) {
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> "NiceQuoteOriginal";
            };
            if ((!done.equals(method) && !canceled.equals(method)) || args[5] != this
                    || (long) args[0] != imageId || (long) args[1] != source.localId()
                    || !source.talker().equals(args[2]) || (int) args[3] != mode) return null;
            finish(done.equals(method) && (int) args[6] == 0 && (int) args[7] == 0);
            return null;
        }
        private void finish(boolean success) {
            Consumer<Boolean> target;
            synchronized (this) {
                target = completion;
                completion = null;
                manager = null;
            }
            if (target != null) target.accept(success);
        }
        boolean attached() { return manager != null; }
        void detach() throws Exception {
            Object target = manager;
            if (target == null) return;
            synchronized (this) { completion = null; }
            // g(...) removes this exact listener. The gallery still owns other listeners and cache files.
            HostReflection.invoke(remove, target, imageId, talker, mode, listener);
            manager = null;
        }
    }

    private Input descriptor(Object row, File destination) throws Exception {
        String raw = (String) content.get(row);
        if (raw == null || raw.length() > 32768) throw new IOException("Quote image XML capacity");
        int start = raw.indexOf("<msg");
        if (start < 0) throw new IOException("Quote image descriptor unavailable");
        Object parsed = imageXml.newInstance();
        HostReflection.invoke(fromXml, parsed, start == 0 ? raw : raw.substring(start));
        String file = (String) HostReflection.invoke(bigFile, parsed);
        String fileType = "1";
        if (file == null || file.isBlank()) {
            file = (String) HostReflection.invoke(middleFile, parsed);
            fileType = "2";
        }
        String key = (String) HostReflection.invoke(aesKey, parsed);
        String digest = (String) HostReflection.invoke(md5, parsed);
        if (file == null || file.isBlank() || file.length() > 4096 || key == null || key.isBlank() || key.length() > 128
                || digest == null || !digest.matches("[0-9a-fA-F]{32}"))
            throw new IOException("Quote image descriptor unavailable");
        // 3220 NetSceneGetMsgImg uses CDN type 1 with cdnbigimgurl and type 2 with cdnmidimgurl.
        return new Input(destination.getAbsolutePath(), file, key, digest, fileType);
    }

    private static InputStream openImage(Method open, String path) throws Exception {
        try {
            InputStream stream = (InputStream) HostReflection.invoke(open, null, path);
            if (stream == null) throw new IOException("Quote image source unavailable");
            return stream;
        } catch (FileNotFoundException missing) {
            // Some downloads are plain files outside the host's VFS.
            File direct = new File(path);
            if (!direct.isFile() || !direct.canRead()) throw missing;
            return new FileInputStream(direct);
        }
    }

    /** Only the operation-owned target is writable. Always read the host's logical image first. */
    static void copyImage(Method open, String path, File target, BooleanSupplier current) throws Exception {
        HostEnvironment.requireWorker();
        checkCurrent(current);
        try {
            boolean wxam;
            try (BufferedInputStream input = new BufferedInputStream(openImage(open, path), 8)) {
                // 3220 y1.g checks the wxgf signature regardless of the path extension.
                input.mark(4);
                wxam = input.read() == 'w' && input.read() == 'x' && input.read() == 'g' && input.read() == 'f';
                if (!wxam) {
                    input.reset();
                    copy(input, target, current);
                }
            }
            if (wxam) convertWxam(open.getDeclaringClass(), path, target, current);
            checkCurrent(current);
            validate(target);
        } catch (Exception | LinkageError failure) {
            // Rj has no output limit and can leave bytes even when it reports an error.
            // The owner keeps its reservation and retries deletion at close if necessary.
            try { Files.deleteIfExists(target.toPath()); }
            catch (IOException | SecurityException cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }

    /** 3220's received-image conversion writes directly into the one operation-owned file. */
    private static void convertWxam(Class<?> vfs, String path, File target, BooleanSupplier current) throws Exception {
        checkCurrent(current);
        ClassLoader loader = vfs.getClassLoader();
        long bytes = (long) HostReflection.invoke(exact(vfs, "k", true, long.class, String.class), null, path);
        checkSize(bytes);
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        Method header = exact(type(loader, "com.tencent.mm.graphics.e"), "d", true, Bitmap.class,
                String.class, BitmapFactory.Options.class);
        HostReflection.invoke(header, null, path, bounds);
        checkDimensions(bounds);
        checkCurrent(current);
        try {
            Method service = exact(type(loader, "fi5.n0"), "c", true, type(loader, "fi5.m"), Class.class);
            Object converter = HostReflection.invoke(service, null, type(loader, "u72.v"));
            Class<?> implementation = type(loader, "r72.z");
            Method convert = exact(implementation, "Rj", false, int.class, String.class, String.class, int.class);
            checkCurrent(current);
            if (implementation.isInstance(converter)
                    && (int) HostReflection.invoke(convert, converter, path, target.getAbsolutePath(), 1) == 0
                    && target.length() > 0) return;
        } catch (Exception | LinkageError failure) {
            checkCurrent(current);
            throw new ImageFailure(CONVERSION_FAILED, failure);
        }
        throw new ImageFailure(CONVERSION_FAILED);
    }

    private static void checkCurrent(BooleanSupplier current) throws IOException {
        if (!current.getAsBoolean() || Thread.currentThread().isInterrupted()) throw new IOException("Quote image retired");
    }

    static void copy(InputStream input, File target, BooleanSupplier current) throws IOException {
        HostEnvironment.requireWorker();
        byte[] buffer = new byte[32 * 1024];
        long total = 0;
        try (FileOutputStream output = new FileOutputStream(target)) {
            for (int count; (count = input.read(buffer)) >= 0; ) {
                checkCurrent(current);
                total += count;
                if (total > QuoteXiaoweiProtocol.MAX_IMAGE_BYTES) throw tooLarge();
                output.write(buffer, 0, count);
            }
        }
        if (total <= 0 || !current.getAsBoolean()) throw new IOException("Quote image empty or retired");
    }

    static void validate(File file) throws IOException {
        HostEnvironment.requireWorker();
        if (!file.isFile() || !file.canRead()) throw new IOException("Quote image unavailable");
        checkSize(file.length());
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        checkDimensions(options);
    }

    private static void checkSize(long bytes) throws IOException {
        if (bytes <= 0) throw new IOException("Quote image empty");
        if (bytes > QuoteXiaoweiProtocol.MAX_IMAGE_BYTES) throw tooLarge();
    }

    private static ImageFailure tooLarge() {
        return new ImageFailure("图片超过 16 MiB，请换一张较小的图片");
    }

    private static void checkDimensions(BitmapFactory.Options options) throws IOException {
        if (options.outWidth <= 0 || options.outHeight <= 0)
            throw new ImageFailure("无法识别图片格式，请在微信中查看原图后重新引用");
        if (options.outWidth > QuoteXiaoweiProtocol.MAX_SOURCE_EDGE
                || options.outHeight > QuoteXiaoweiProtocol.MAX_SOURCE_EDGE
                || (long) options.outWidth * options.outHeight > QuoteXiaoweiProtocol.MAX_SOURCE_PIXELS)
            throw new ImageFailure("图片尺寸超过限制，请换一张分辨率较低的图片");
    }

    private static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }
    private static Field field(Class<?> owner, String name, Class<?> type) throws Exception {
        Field value = HostReflection.findField(owner, name);
        if (value.getType() != type || Modifier.isStatic(value.getModifiers())) throw new NoSuchFieldException("Quote field descriptor");
        return value;
    }
    private static Method exact(Class<?> owner, String name, boolean isStatic, Class<?> result, Class<?>... args) throws Exception {
        Method value = HostReflection.findMethod(owner, name, args);
        if (Modifier.isStatic(value.getModifiers()) != isStatic || result != null && value.getReturnType() != result
                || Modifier.isAbstract(value.getModifiers()) && !owner.isInterface())
            throw new NoSuchMethodException("Quote method descriptor");
        return value;
    }
}
