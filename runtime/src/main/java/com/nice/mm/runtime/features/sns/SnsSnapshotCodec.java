package com.nice.mm.runtime.features.sns;

import com.nice.mm.core.feature.SnsWire;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Parse fresh protocol objects: never mutate a host-owned comment, list or input byte array. */
final class SnsSnapshotCodec {
    private static final int MAX_COMMENTS = 512;
    // Migration marker only. New comments never receive this prefix.
    private static final String MISSING_COMMENT = "[当前未返回，缓存保留]";
    private static final byte[] LEGACY_PREFIX = MISSING_COMMENT.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private final Constructor<?> constructor;
    private final Method parse, serialize;
    private final Field comments, count, listCount, noChange, id, username;
    private final FeatureContext context;
    private final Class<?> nodeType;
    private final Field nodeUser, nodeText, nodeId, nodeTime, nodeKind, nodeDeleted;
    record Deletion(long snsId, int commentId) { }
    SnsSnapshotCodec(FeatureContext context, ClassLoader loader) throws Exception {
        this.context = context;
        Class<?> type = Class.forName("com.tencent.mm.protocal.protobuf.SnsObject", false, loader);
        constructor = type.getDeclaredConstructor(); constructor.setAccessible(true);
        parse = HostReflection.findMethod(type, "parseFrom", byte[].class);
        serialize = HostReflection.findMethod(type, "toByteArray");
        if (serialize.getReturnType() != byte[].class) throw new NoSuchMethodException("SNS protocol serializer");
        comments = HostReflection.findField(type, "CommentUserList");
        count = numberField(type, "CommentCount", int.class);
        listCount = numberField(type, "CommentUserListCount", int.class);
        noChange = numberField(type, "NoChange", int.class);
        id = numberField(type, "Id", long.class);
        username = HostReflection.findField(type, "Username");
        if (username.getType() != String.class) throw new NoSuchFieldException("SNS author type");
        nodeType = Class.forName(switch (context.hostProfile()) {
            case V8078_3180 -> "pc5.uf6";
            case V8080_3220 -> "gd5.mg6";
            default -> throw new UnsupportedOperationException("SNS comment profile unsupported");
        }, false, loader);
        nodeUser = HostReflection.findField(nodeType, "d");
        nodeText = HostReflection.findField(nodeType, "h");
        if (nodeUser.getType() != String.class || nodeText.getType() != String.class)
            throw new NoSuchFieldException("SNS comment strings");
        nodeId = numberField(nodeType, "m", int.class);
        nodeTime = numberField(nodeType, "i", int.class);
        nodeKind = numberField(nodeType, "g", int.class);
        nodeDeleted = numberField(nodeType, "s", int.class);
    }
    private static Field numberField(Class<?> type, String name, Class<?> expected) throws Exception {
        Field result = HostReflection.findField(type, name);
        if (result.getType() != expected) throw new NoSuchFieldException("SNS numeric field type");
        return result;
    }
    private Object decode(byte[] bytes) throws Exception {
        if (bytes == null || bytes.length == 0 || bytes.length > SnsWire.MAX_BYTES) return null;
        Object result = constructor.newInstance();
        HostReflection.invoke(parse, result, bytes);
        return result;
    }
    /** Capture the response's two counters and raw list before native w5.a may prefill cached comments. */
    boolean originalResponseCountConsistent(Object value) throws IllegalAccessException {
        if (value == null || !id.getDeclaringClass().isInstance(value)) return false;
        List<?> items = list(value);
        if (items == null) return false;
        int size = items.size();
        return noChange.getInt(value) == 0 && count.getInt(value) == size && listCount.getInt(value) == size;
    }

    /** Preserve missing comments and show the configured hint in count-consistent native replacements. */
    byte[] merge(byte[] before, byte[] incoming, String mark, Deletion deletion,
                 boolean nativeReplacement, boolean originalResponseCountConsistent) throws Exception {
        if (!context.isActive() || before == null || incoming == null) return null;
        if (java.util.Arrays.equals(before, incoming) && !hasLegacyPrefix(incoming)) return null;
        Object oldObject = decode(before), nextObject = decode(incoming);
        if (oldObject == null || nextObject == null || id.getLong(oldObject) == 0 ||
                id.getLong(oldObject) != id.getLong(nextObject) ||
                !java.util.Objects.equals(username.get(oldObject), username.get(nextObject))) return null;
        List<?> oldList = list(oldObject), nextList = list(nextObject);
        if (oldList == null || nextList == null || oldList.isEmpty()) return null;
        List<Node> oldNodes = nodes(oldList, mark), nextNodes = nodes(nextList, mark);
        if (oldNodes == null || nextNodes == null) return null;
        Set<String> keys = new HashSet<>(), semantic = new HashSet<>();
        for (Node node : nextNodes) { keys.add(node.key()); semantic.add(node.semantic()); }
        boolean action = deletion != null && deletion.snsId() == id.getLong(nextObject);
        boolean countConsistent = nativeReplacement && originalResponseCountConsistent
                && noChange.getInt(nextObject) == 0;
        List<Object> merged = new java.util.LinkedList<>();
        boolean changed = false;
        for (Node node : nextNodes) {
            if (node.text().startsWith(MISSING_COMMENT)) {
                nodeText.set(node.value(), strip(node.text(), MISSING_COMMENT));
                changed = true;
            }
            boolean tombstone = nodeDeleted.getInt(node.value()) == 1;
            if (node.confirmed() && (tombstone || action && nodeId.getInt(node.value()) == deletion.commentId())) {
                merged.add(marked(node, mark)); changed = true;
            } else merged.add(node.value());
        }
        List<Object> restored = new ArrayList<>();
        for (Node node : oldNodes) {
            if (nodeId.getInt(node.value()) < 0 || keys.contains(node.key()) || semantic.contains(node.semantic())) continue;
            if (nextList.size() + restored.size() >= MAX_COMMENTS) return null;
            Object value = node.value();
            if (node.text().startsWith(MISSING_COMMENT))
                nodeText.set(value, strip(node.text(), MISSING_COMMENT));
            boolean confirmedAction = action && nodeId.getInt(node.value()) == deletion.commentId();
            if (node.confirmed() && (confirmedAction || countConsistent)) {
                value = marked(node, mark);
            }
            if (value != null) restored.add(value);
        }
        if (restored.isEmpty() && !changed) return null;
        // Partial snapshots and unrelated setters retain comments without creating new hints.
        merged.addAll(restored);
        comments.set(nextObject, merged);
        listCount.setInt(nextObject, merged.size());
        count.setInt(nextObject, Math.max(count.getInt(nextObject), merged.size()));
        byte[] result = (byte[]) HostReflection.invoke(serialize, nextObject);
        return result != null && result.length <= SnsWire.MAX_BYTES ? result : null;
    }
    private List<?> list(Object value) throws IllegalAccessException {
        Object result = comments.get(value);
        return result instanceof List<?> items && items.size() <= MAX_COMMENTS ? items : null;
    }
    private record Node(Object value, String key, String semantic, String text, boolean confirmed) { }
    private List<Node> nodes(List<?> list, String mark) throws Exception {
        List<Node> result = new ArrayList<>(list.size());
        Set<String> unique = new HashSet<>();
        for (Object node : list) {
            if (!nodeType.isInstance(node)) return null;
            String user = (String) nodeUser.get(node), text = (String) nodeText.get(node);
            int type = nodeKind.getInt(node), time = nodeTime.getInt(node), comment = nodeId.getInt(node);
            if (user == null || user.isBlank() || user.length() > 512 || type != 2 || time <= 0) return null;
            if (text == null) text = "";
            String plain = strip(strip(text, MISSING_COMMENT), mark);
            String semantic = user + '\u0000' + time + '\u0000' + plain;
            long unsigned = comment & 0xffffffffL;
            // Negative locally generated IDs and unconfirmed zero IDs must not be marked.
            boolean confirmed = unsigned > 0 && unsigned < 0x80000000L;
            String key = confirmed ? user + '\u0000' + unsigned : semantic;
            if (!unique.add(key)) return null;
            result.add(new Node(node, key, semantic, text, confirmed));
        }
        return result;
    }
    private Object marked(Node node, String mark) throws Exception {
        String next = prefix(strip(node.text(), MISSING_COMMENT), mark);
        // These nodes belong to a fresh decoded object, never to the host input.
        nodeText.set(node.value(), next);
        nodeDeleted.setInt(node.value(), 0);
        return node.value();
    }
    private static boolean hasLegacyPrefix(byte[] bytes) {
        outer: for (int offset = 0; offset <= bytes.length - LEGACY_PREFIX.length; offset++) {
            if (bytes[offset] != LEGACY_PREFIX[0]) continue;
            for (int index = 1; index < LEGACY_PREFIX.length; index++)
                if (bytes[offset + index] != LEGACY_PREFIX[index]) continue outer;
            return true;
        }
        return false;
    }
    static String strip(String text, String mark) {
        return text.startsWith(mark) ? text.substring(mark.length()).stripLeading() : text;
    }
    static String prefix(String text, String mark) {
        return text.startsWith(mark) ? text : text.isBlank() ? mark : mark + " " + text;
    }
}
