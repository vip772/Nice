package com.nice.mm.runtime;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/** Only the verified 3180 game-result / mention sender pair may share this physical target. */
final class SharedGameEmojiTargets {
    private SharedGameEmojiTargets() { }

    static boolean accepts(Executable executable, String owner) {
        if (!owner.equals("game_emoji_result") && !owner.equals("mention_extension")) return false;
        if (!(executable instanceof Method method) || Modifier.isStatic(method.getModifiers())
                || method.getReturnType() != void.class
                || !method.getDeclaringClass().getName().equals("com.tencent.mm.feature.emoji.b0")
                || !method.getName().equals("sj")) return false;
        return Arrays.equals(Arrays.stream(method.getParameterTypes()).map(Class::getName).toArray(String[]::new),
                new String[]{"java.lang.String", "com.tencent.mm.storage.emotion.EmojiInfo",
                        "com.tencent.mm.storage.e9", "com.tencent.mm.plugin.msg.MsgIdTalker", "p95.d", "int"});
    }
}
