package com.nice.mm.runtime.plugin;

import bsh.BshMethod;
import bsh.Primitive;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostDirectory;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** PL text entry for one trusted generation; native queue acceptance is not delivery. */
final class PlScriptText {
    private static final int MAX_ID = 512, MAX_TEXT = 32768, MAX_MENTIONS = 64;
    private static final String MARKER = "[AtWx=", ALL = "notify@all";
    private final PluginOwner owner;
    private final PluginData data;
    private NativeSender sender; // Worker-confined. Metadata only; never keeps a queue or a request.

    PlScriptText(PluginOwner owner, PluginData data) { this.owner = owner; this.data = data; }

    void send(String talker, String content) {
        boolean ui = owner.plMainCaller();
        if (!valid(talker, content)) return;
        if (ui) enqueue(talker, content, null);
        else attempt(talker, content);
    }

    void sendAsync(String talker, String content, Consumer<?> callback) throws Exception {
        owner.plMainCaller();
        BshMethod method = callback == null ? null : owner.capturePlWorkerCallback(callback, "accept", Long.class);
        // An invalid request may still deliver a failure receipt, but must not pin oversized input.
        if (valid(talker, content)) enqueue(talker, content, method);
        else if (method != null) enqueue(null, null, method);
    }

    private void enqueue(String talker, String content, BshMethod callback) {
        try {
            owner.execute(() -> {
                boolean accepted = talker != null && attempt(talker, content);
                if (callback != null) owner.plWorkerCallback("PL text callback failed", callback,
                        accepted ? Long.valueOf(0L) : Primitive.NULL);
            });
        } catch (RejectedExecutionException full) {
            if (owner.active()) owner.feature.report(new RejectedExecutionException("PL text worker capacity"));
        }
    }

    private static boolean valid(String talker, String content) {
        return talker != null && talker.length() <= MAX_ID && !PlScriptSettings.isBlank(talker)
                && content != null && content.length() <= MAX_TEXT && !PlScriptSettings.isBlank(content);
    }

    private boolean attempt(String talker, String content) {
        try {
            owner.requireEnteredWorker();
            verifyAccount();
            Text text = prepare(talker, content);
            if (sender == null) sender = new NativeSender(owner.application.getClassLoader(),
                    owner.feature.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220);
            Object queue = HostReflection.invoke(sender.queue, null);
            if (queue == null || Thread.currentThread().isInterrupted()) return false;
            // The original row is written by the native constructor, not by Nice.
            verifyAccount();
            Object request = sender.request(talker, text);
            verifyAccount();
            return Boolean.TRUE.equals(HostReflection.invoke(sender.submit, queue, request, 0));
        } catch (Exception | LinkageError failure) {
            // Never retry a native constructor or queue invocation after an ambiguous failure.
            return false;
        }
    }

    private void verifyAccount() throws Exception {
        if (PlScriptSettings.isBlank(data.account())) throw new IllegalStateException("PL send account unavailable");
        owner.check();
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
    }

    private record Text(String content, Set<String> mentions) {}

    private Text prepare(String talker, String content) throws Exception {
        if (!HostDirectory.isScriptChatroom(talker) || !content.contains(MARKER)) return new Text(content, Set.of());
        var ids = new LinkedHashSet<String>();
        for (int start = 0; (start = content.indexOf(MARKER, start)) >= 0;) {
            int idStart = start + MARKER.length(), end = content.indexOf(']', idStart);
            if (end < 0) break;
            start = end + 1;
            String id = PlScriptCompatibility.trimSpaces(content.substring(idStart, end));
            if (id.isEmpty()) continue;
            if (id.length() > MAX_ID || id.indexOf(',') >= 0 || id.indexOf('<') >= 0
                    || (!ids.contains(id) && ids.size() == MAX_MENTIONS))
                throw new IllegalArgumentException("PL mention identity capacity");
            ids.add(id);
        }
        if (ids.isEmpty()) return new Text(content, Set.of());
        var lookup = new LinkedHashSet<>(ids);
        lookup.remove(ALL);
        Map<String, String> names = lookup.isEmpty() ? Map.of() : data.plMentionNames(talker, lookup);
        StringBuilder output = new StringBuilder(content.length());
        int remaining = 0;
        for (int start = 0; (start = content.indexOf(MARKER, start)) >= 0;) {
            int idStart = start + MARKER.length(), end = content.indexOf(']', idStart);
            if (end < 0) break;
            int marker = start;
            start = end + 1;
            if (end == idStart) continue; // The source regex requires one character inside the marker.
            String id = PlScriptCompatibility.trimSpaces(content.substring(idStart, end));
            String name = ALL.equals(id) ? "所有人" : names.getOrDefault(id, "");
            if (name.isEmpty()) name = id;
            if (output.length() + marker - remaining + (id.isEmpty() ? 0 : name.length() + 2) > MAX_TEXT)
                throw new IllegalArgumentException("PL mention text capacity");
            output.append(content, remaining, marker);
            if (!id.isEmpty()) output.append('@').append(name).append(' ');
            remaining = end + 1;
        }
        if (output.length() + content.length() - remaining > MAX_TEXT)
            throw new IllegalArgumentException("PL mention text capacity");
        return new Text(output.append(content, remaining, content.length()).toString(), ids);
    }

    private static final class NativeSender {
        final Method queue, submit;
        final Constructor<?> plain, mention;

        NativeSender(ClassLoader loader, boolean modern) throws Exception {
            Class<?> scene = Class.forName(modern ? "com.tencent.mm.modelbase.n1" : "com.tencent.mm.modelbase.m1", false, loader);
            Class<?> queueType = Class.forName(modern ? "com.tencent.mm.modelbase.s1" : "com.tencent.mm.modelbase.r1", false, loader);
            Class<?> text = Class.forName(modern ? "q61.s0" : "v51.r0", false, loader);
            queue = Class.forName(modern ? "zp0.j1" : "gp0.j1", false, loader).getDeclaredMethod("e");
            submit = queueType.getDeclaredMethod("h", scene, int.class);
            if (!scene.isAssignableFrom(text) || queue.getReturnType() != queueType
                    || !Modifier.isStatic(queue.getModifiers()) || Modifier.isStatic(submit.getModifiers())
                    || submit.getReturnType() != boolean.class) throw new NoSuchMethodException("PL native text signature");
            plain = text.getDeclaredConstructor(String.class, String.class, int.class, int.class, long.class, String.class);
            mention = text.getDeclaredConstructor(String.class, String.class, int.class, int.class, Object.class, String.class);
            plain.setAccessible(true);
            mention.setAccessible(true);
            queue.setAccessible(true);
            submit.setAccessible(true);
        }

        Object request(String talker, Text text) throws Exception {
            if (text.mentions().isEmpty()) return plain.newInstance(talker, text.content(), 1, 0, 0L, "");
            var source = new HashMap<String, String>(1);
            source.put("atuserlist", "<![CDATA[" + String.join(",", text.mentions()) + "]]>");
            return mention.newInstance(talker, text.content(), 1, 1, source, "");
        }
    }
}
