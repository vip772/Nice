package com.nice.mm.runtime.host.groupmute;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.feature.NewGroupMuteSettings;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.runtime.host.HostEnvironment;
import java.util.concurrent.RejectedExecutionException;

/** Watches native membership transitions, not first-seen contacts or membership of other people. */
public final class NewGroupMuteRuntime implements DeferredCleanup {
    private static final int MAX_CALLS = 8;
    private final FeatureContext context;
    private final NativeGroupMute nativeAccess;
    private final long enabledSeconds;
    private boolean closed;
    private int entered;

    private NewGroupMuteRuntime(FeatureContext context, ClassLoader loader) throws Exception {
        this.context = context;
        nativeAccess = new NativeGroupMute(loader, context.hostProfile());
        enabledSeconds = nativeAccess.nowSeconds();
    }

    public static void install(FeatureContext context, ClassLoader loader) throws Exception {
        context.requireHostCapability(com.nice.mm.core.host.HostCapability.NEW_GROUP_MUTE);
        NewGroupMuteRuntime runtime = new NewGroupMuteRuntime(context, loader);
        context.own(runtime);
        context.<String, NewGroupMuteRuntime>cache(runtime).put("state", runtime, NewGroupMuteSettings.STATE_BYTES);
        context.modify(runtime.nativeAccess.contactSync, runtime::contactSync);
        context.modify(runtime.nativeAccess.createdMembers, runtime::createdMembers);
    }

    private Object contactSync(FeatureInvocation call) throws Throwable {
        // Initial account sync is not a join event. GetContactService itself is not
        // excluded: a confirmed new membership may arrive through that native path.
        if (Boolean.TRUE.equals(call.argument(4)))
            return call.proceed();
        return membership(call, false);
    }

    private Object createdMembers(FeatureInvocation call) throws Throwable {
        return membership(call, true);
    }

    private Object membership(FeatureInvocation call, boolean created) throws Throwable {
        NativeGroupMute.Join candidate = null;
        boolean admitted = false;
        try {
            Object command = call.argument(0);
            if (created ? command instanceof String room && NativeGroupMute.group(room)
                        : command != null && nativeAccess.isRoomCommand(command)) {
                HostEnvironment.requireWorker();
                enter();
                admitted = true;
                candidate = created
                        ? nativeAccess.captureCreated((String) command, call.argument(1), call.argument(2))
                        : nativeAccess.capture(command, enabledSeconds);
            }
        } catch (Throwable failure) {
            context.report(failure);
        }
        try {
            // Do not catch/retry the host call or change its arguments, return value or exception.
            Object result = call.proceed();
            if (candidate != null && (!created || Boolean.TRUE.equals(result)) && live()) {
                try { nativeAccess.apply(candidate, this::live); }
                catch (Throwable failure) { context.report(failure); }
            }
            return result;
        } finally {
            if (candidate != null) nativeAccess.release(candidate);
            if (admitted) leave();
        }
    }

    private synchronized void enter() {
        if (!live() || entered >= MAX_CALLS)
            throw new RejectedExecutionException("New group mute callback capacity");
        entered++;
    }

    private synchronized void leave() { entered--; }
    private synchronized boolean live() { return !closed && context.isActive(); }
    @Override public synchronized void close() { closed = true; }
    @Override public synchronized boolean cleanupComplete() { return !live() && entered == 0; }
}
