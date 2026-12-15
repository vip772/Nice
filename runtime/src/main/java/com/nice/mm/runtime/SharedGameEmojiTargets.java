package com.nice.mm.runtime;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import com.nice.mm.runtime.host.versions.v8078.GameEmojiAdapter;

/** Only the verified 3180 game-result / mention sender pair may share this physical target. */
final class SharedGameEmojiTargets {
    private SharedGameEmojiTargets() { }

    static boolean accepts(Executable executable, String owner) {
        if (!owner.equals("game_emoji_result") && !owner.equals("mention_extension")) return false;
        return executable instanceof Method method && (GameEmojiAdapter.matchesSender(method)
                || com.nice.mm.runtime.host.versions.v8080.GameEmojiDispatch.matchesSender(method));
    }
}
