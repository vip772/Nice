package com.nice.mm.runtime.features.gameemoji;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.feature.GameEmojiSettings;
import com.nice.mm.runtime.host.gameemoji.GameEmojiHost;
import com.nice.mm.runtime.host.gameemoji.GameEmojiReplay;
import com.nice.mm.runtime.host.gameemoji.GameEmojiUi;

/** Game result rules with Nice configuration, API102 ownership and an independent themed picker. */
public final class GameEmojiFeature implements AutoCloseable {
    private final FeatureContext context;
    private final GameEmojiHost host;
    private final GameEmojiUi ui;
    private boolean closed;
    private Pending pending;

    private static final class Pending {
        Object receiver;
        Object[] arguments;
        final int type;
        Pending(Object receiver, Object[] arguments, int type) {
            this.receiver = receiver; this.arguments = arguments; this.type = type;
        }
        void clear() { receiver = null; arguments = null; }
    }

    private GameEmojiFeature(FeatureContext context, GameEmojiHost host, GameEmojiUi ui) {
        this.context = context; this.host = host; this.ui = ui;
    }

    public static void install(FeatureContext context, Application application) throws Exception {
        GameEmojiHost host = GameEmojiHost.resolve(context, application);
        GameEmojiUi ui = context.setting(GameEmojiSettings.PICK_BEFORE_SEND) ? GameEmojiUi.open(context, application) : null;
        GameEmojiFeature feature = new GameEmojiFeature(context, host, ui);
        context.own(feature);
        context.modify(host.sender(), feature::intercept);
    }

    private Object intercept(FeatureInvocation call) throws Throwable {
        Object emoji = call.argument(1);
        if (emoji == null || GameEmojiReplay.contains(emoji)) return call.proceed();
        int type = host.detect(emoji);
        if (type == 0) return call.proceed();
        if (ui != null) {
            boolean inactive;
            synchronized (this) {
                inactive = closed || !context.isActive();
                if (!inactive && pending != null) return host.deferredResult();
            }
            if (inactive || !ui.available()) return call.proceed();
            Pending created = null;
            synchronized (this) {
                if (!closed && context.isActive()) {
                    // The original suppresses parallel game sends while one choice is outstanding.
                    if (pending != null) return host.deferredResult();
                    Object[] args = new Object[call.argumentCount()];
                    for (int i = 0; i < args.length; i++) args[i] = call.argument(i);
                    created = new Pending(call.receiver(), args, type);
                    pending = created;
                }
            }
            if (created == null) return call.proceed();
            Pending request = created;
            if (!ui.show(type, value -> replay(request, value), () -> cancel(request), () -> replay(request, 0)))
                replay(request, 0);
            return host.deferredResult();
        }
        if (context.setting(GameEmojiSettings.FIXED_RESULT)) {
            try {
                host.apply(emoji, type, context.setting(type == 2 ? GameEmojiSettings.DICE_RESULT : GameEmojiSettings.RPS_RESULT));
            } catch (Exception failure) { context.report(failure); }
        }
        return call.proceed();
    }

    private void replay(Pending request, int value) {
        Object receiver;
        Object[] args;
        synchronized (this) {
            if (closed || !context.isActive() || pending != request) { request.clear(); return; }
            pending = null;
            receiver = request.receiver;
            args = request.arguments;
            request.clear();
        }
        if (args == null || !context.isActive()) return;
        try {
            if (value != 0) host.apply(args[1], request.type, value);
            if (context.isActive()) host.replay(GameEmojiReplay.selected(args[1]), receiver, args);
        } catch (Exception failure) { context.report(failure); }
    }

    private synchronized void cancel(Pending request) {
        request.clear();
        if (pending == request) pending = null;
    }

    @Override public synchronized void close() {
        closed = true;
        if (pending != null) pending.clear();
        pending = null;
    }
}
