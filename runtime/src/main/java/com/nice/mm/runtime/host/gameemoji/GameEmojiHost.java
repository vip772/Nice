package com.nice.mm.runtime.host.gameemoji;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.versions.v8078.GameEmojiAdapter;
import com.nice.mm.runtime.host.versions.v8080.GameEmojiDispatch;
import java.lang.reflect.Method;

/** Stable game capability; version-specific host contracts stay in the selected adapter. */
public final class GameEmojiHost {
    private final GameEmojiAdapter adapter;
    private final GameEmojiDispatch dispatch;

    private GameEmojiHost(GameEmojiAdapter adapter, GameEmojiDispatch dispatch) {
        this.adapter = adapter; this.dispatch = dispatch;
    }

    private static void requireAdapter(FeatureContext context) {
        context.requireHostCapability(HostCapability.GAME_EMOJI_SEND);
        switch (context.hostProfile()) {
            case V8078_3180, V8080_3220 -> { }
            default -> throw new UnsupportedOperationException("Game emoji adapter unavailable");
        }
    }

    public static GameEmojiHost resolve(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        requireAdapter(context);
        if (context.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220) {
            var dispatch = new GameEmojiDispatch(application.getClassLoader());
            return new GameEmojiHost(GameEmojiAdapter.forSender(dispatch.sender()), dispatch);
        }
        return new GameEmojiHost(GameEmojiAdapter.resolve(context, application.getClassLoader()), null);
    }

    /** The mention consumer uses the same declared sender without acquiring game field state or a DEX lease. */
    public static Method sender(FeatureContext context, ClassLoader loader) throws Exception {
        requireAdapter(context);
        return context.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220
                ? GameEmojiDispatch.sender(loader) : GameEmojiAdapter.sender(loader);
    }

    /** The mention consumer retains its original reflection cache and application loader. */
    public static Method sender(FeatureContext context, com.nice.mm.core.host.HostReflection access) throws Exception {
        requireAdapter(context);
        if (context.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220)
            return GameEmojiDispatch.sender(access.type("i82.h").getClassLoader());
        return GameEmojiAdapter.sender(access);
    }

    public Method sender() { return adapter.sender(); }
    public Object deferredResult() { return dispatch == null ? null : Boolean.TRUE; }
    public void replay(GameEmojiReplay.Token token, Object receiver, Object[] args) throws Exception {
        if (dispatch == null) GameEmojiReplay.invoke(token, sender(), receiver, args);
        else dispatch.replay(token, receiver, args);
    }
    public int detect(Object emoji) throws IllegalAccessException { return adapter.detect(emoji); }
    public void apply(Object emoji, int type, int value) throws IllegalAccessException { adapter.apply(emoji, type, value); }
}
