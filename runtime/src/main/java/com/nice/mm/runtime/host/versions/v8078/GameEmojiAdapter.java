package com.nice.mm.runtime.host.versions.v8078;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.GameEmojiResults;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.host.MethodDescriptor;
import com.nice.mm.runtime.host.HostDomains;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;

/** Verified sender and game-emoji field semantics for the 8.0.78 host profile. */
public final class GameEmojiAdapter {
    public static final String DESCRIPTOR = "Lcom/tencent/mm/feature/emoji/b0;->sj(Ljava/lang/String;Lcom/tencent/mm/storage/emotion/EmojiInfo;Lcom/tencent/mm/storage/e9;Lcom/tencent/mm/plugin/msg/MsgIdTalker;Lp95/d;I)V";
    private static final String OWNER = "com.tencent.mm.feature.emoji.b0";
    private static final List<String> PARAMETERS = List.of("java.lang.String", "com.tencent.mm.storage.emotion.EmojiInfo",
            "com.tencent.mm.storage.e9", "com.tencent.mm.plugin.msg.MsgIdTalker", "p95.d", "int");
    private static final DexQuery QUERY = new DexQuery("game_emoji.send", 1,
            List.of("NetSceneUploadEmoji: msgId"), OWNER, "void", PARAMETERS, Modifier.PUBLIC);
    private static final String[] NAMES = {"field_md5", "field_size", "field_content", "field_name",
            "field_svrid", "field_catalog", "field_reserved3", "field_reserved4", "field_groupId",
            "field_source", "field_designerID", "field_thumbUrl"};
    private final Method sender;
    private final Field[] fields;

    private GameEmojiAdapter(Method sender, Field[] fields) { this.sender = sender; this.fields = fields; }

    /** Exact shared-target identity; this predicate grants no feature or resource ownership. */
    public static boolean matchesSender(Method method) {
        return !Modifier.isStatic(method.getModifiers()) && method.getReturnType() == void.class
                && OWNER.equals(method.getDeclaringClass().getName()) && "sj".equals(method.getName())
                && Arrays.stream(method.getParameterTypes()).map(Class::getName).toList().equals(PARAMETERS);
    }

    public static Method sender(ClassLoader loader) throws Exception {
        return validateSender(MethodDescriptor.resolve(DESCRIPTOR, loader));
    }

    public static Method sender(HostReflection access) throws Exception {
        Class<?>[] parameters = new Class<?>[PARAMETERS.size()];
        for (int i = 0; i < parameters.length; i++)
            parameters[i] = PARAMETERS.get(i).equals("int") ? int.class : access.type(PARAMETERS.get(i));
        return validateSender(access.method(access.type(OWNER), "sj", parameters));
    }

    private static Method validateSender(Method method) throws NoSuchMethodException {
        if (!matchesSender(method) || !Modifier.isPublic(method.getModifiers())
                || Modifier.isAbstract(method.getModifiers()))
            throw new NoSuchMethodException("Game emoji sender declaration");
        return method;
    }

    public static GameEmojiAdapter resolve(FeatureContext context, ClassLoader loader) throws Exception {
        Method sender;
        try { sender = sender(loader); }
        catch (ReflectiveOperationException | IllegalArgumentException unavailable) {
            sender = context.capability(HostDomains.DEX).get().locate(QUERY, null);
        }
        // The fallback has always allowed an equally shaped candidate; do not widen shared ownership to it.
        if (sender == null || Modifier.isStatic(sender.getModifiers()) || !MethodDescriptor.matches(sender, QUERY))
            throw new NoSuchMethodException("Game emoji sender contract");
        return forSender(sender);
    }

    /** The reviewed dispatch adapter supplies its exact sender; emoji field semantics are shared. */
    public static GameEmojiAdapter forSender(Method sender) throws Exception {
        Field[] fields = new Field[NAMES.length];
        for (int i = 0; i < fields.length; i++) {
            fields[i] = HostReflection.findField(sender.getParameterTypes()[1], NAMES[i]);
            Class<?> expected = i == 1 || i >= 5 && i <= 7 || i == 9 ? int.class : String.class;
            if (fields[i].getType() != expected || Modifier.isStatic(fields[i].getModifiers()))
                throw new NoSuchFieldException("Game emoji field contract");
        }
        return new GameEmojiAdapter(sender, fields);
    }

    public Method sender() { return sender; }

    public int detect(Object emoji) throws IllegalAccessException {
        String name = string(emoji, 3), content = string(emoji, 2), md5 = string(emoji, 0);
        if (name.regionMatches(true, 0, "dice", 0, 4) || content.contains("type=\"2\"") || known(2, md5)) return 2;
        if (name.regionMatches(true, 0, "jsb", 0, 3) || content.contains("type=\"1\"") || known(1, md5)) return 1;
        return 0;
    }

    private String string(Object emoji, int index) throws IllegalAccessException {
        Object value = fields[index].get(emoji);
        return value instanceof String text ? text : "";
    }

    private boolean known(int type, String md5) {
        for (var result : GameEmojiResults.forType(type)) if (result.md5().equals(md5)) return true;
        return false;
    }

    public void apply(Object emoji, int type, int value) throws IllegalAccessException {
        var result = GameEmojiResults.result(type, value);
        int content = type == GameEmojiResults.DICE ? value + 3 : value;
        Object[] values = {result.md5(), result.size(),
                "<gameext type=\"" + type + "\" content=\"" + content + "\" ></gameext>",
                result.fileName(), "", 50, 0, 0, "50", 0, null, null};
        IllegalAccessException failure = null;
        for (int i = 0; i < fields.length; i++) {
            try { fields[i].set(emoji, values[i]); }
            catch (IllegalAccessException error) { if (failure == null) failure = error; }
        }
        if (failure != null) throw failure;
    }
}
