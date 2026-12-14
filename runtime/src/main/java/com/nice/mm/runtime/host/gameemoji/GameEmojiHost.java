package com.nice.mm.runtime.host.gameemoji;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.versions.v8078.GameEmojiAdapter;
import java.lang.reflect.Method;

/** Stable game capability; version-specific host contracts stay in the selected adapter. */
public final class GameEmojiHost {
    private final GameEmojiAdapter adapter;

    private GameEmojiHost(GameEmojiAdapter adapter) { this.adapter = adapter; }

    private static void requireAdapter(FeatureContext context) {
        context.requireHostCapability(HostCapability.GAME_EMOJI_SEND);
        switch (context.hostProfile()) {
            case V8078_3180 -> { }
            default -> throw new UnsupportedOperationException("Game emoji adapter unavailable");
        }
    }

    public static GameEmojiHost resolve(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        requireAdapter(context);
        return new GameEmojiHost(GameEmojiAdapter.resolve(context, application.getClassLoader()));
    }

    /** The mention consumer uses the same declared sender without acquiring game field state or a DEX lease. */
    public static Method sender(FeatureContext context, ClassLoader loader) throws Exception {
        requireAdapter(context);
        return GameEmojiAdapter.sender(loader);
    }

    /** The mention consumer retains its original reflection cache and application loader. */
    public static Method sender(FeatureContext context, com.nice.mm.core.host.HostReflection access) throws Exception {
        requireAdapter(context);
        return GameEmojiAdapter.sender(access);
    }

    public Method sender() { return adapter.sender(); }
    public int detect(Object emoji) throws IllegalAccessException { return adapter.detect(emoji); }
    public void apply(Object emoji, int type, int value) throws IllegalAccessException { adapter.apply(emoji, type, value); }
}
