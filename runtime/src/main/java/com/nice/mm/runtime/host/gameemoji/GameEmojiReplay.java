package com.nice.mm.runtime.host.gameemoji;

import com.nice.mm.core.host.HostReflection;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

/** Carries only a weak identity across mention's asynchronous resend, never an invocation or Activity. */
public final class GameEmojiReplay {
    public static final class Token {
        private final WeakReference<Object> emoji;
        private Token(Object emoji) { this.emoji = new WeakReference<>(emoji); }
    }
    private static final ThreadLocal<Token> CURRENT = new ThreadLocal<>();

    private GameEmojiReplay() { }

    public static Token selected(Object emoji) { return new Token(emoji); }
    public static Token capture() { return CURRENT.get(); }
    public static boolean contains(Object emoji) {
        Token token = CURRENT.get();
        return token != null && token.emoji.get() == emoji;
    }

    public static Object invoke(Token token, Method method, Object receiver, Object[] arguments) throws Exception {
        Token previous = CURRENT.get();
        if (token == null) CURRENT.remove(); else CURRENT.set(token);
        try { return HostReflection.invoke(method, receiver, arguments); }
        finally { if (previous == null) CURRENT.remove(); else CURRENT.set(previous); }
    }
}
