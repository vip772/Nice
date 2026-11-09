package com.nice.mm.runtime.host;
import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.core.host.HostIdentity;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
/** Native results stay inside this adapter; one source/one native query thread at a time. */
final class DexKitBackend implements DexLocator.Backend {
    private static final java.util.concurrent.atomic.AtomicBoolean BUSY = new java.util.concurrent.atomic.AtomicBoolean();
    private final DexKitBridge bridge;
    private boolean closed;
    DexKitBackend(HostIdentity.Source source) {
        HostEnvironment.requireWorker();
        File file = new File(source.path());
        if (file.length() != source.size() || file.lastModified() != source.modified())
            throw new IllegalStateException("Host source changed");
        if (!BUSY.compareAndSet(false, true)) throw new java.util.concurrent.RejectedExecutionException("Native DEX scan busy");
        DexKitBridge opened = null;
        try {
            System.loadLibrary("dexkit");
            opened = DexKitBridge.create(source.path());
            opened.setThreadNum(1);
            bridge = opened;
        } catch (Throwable failure) {
            if (opened != null) {
                try { opened.close(); } catch (Throwable cleanup) { failure.addSuppressed(cleanup); throw failure; }
            }
            BUSY.set(false);
            throw failure;
        }
    }
    public List<String> methods(DexQuery query) {
        MethodMatcher matcher = MethodMatcher.create().usingStrings(query.anchors().toArray(String[]::new))
                .paramTypes(query.parameters()).returnType(query.returns());
        if (!query.owner().isEmpty()) matcher.declaredClass(query.owner());
        var matches = bridge.findMethod(FindMethod.create().matcher(matcher));
        // A broad query is rejected, never silently truncated into an apparently unique result.
        if (matches.size() > 16) throw new IllegalStateException("DEX candidate budget exceeded");
        var result = new ArrayList<String>(matches.size());
        for (var method : matches) result.add(method.getDescriptor());
        return result;
    }
    public synchronized void close() {
        if (closed) return;
        bridge.close();
        closed = true;
        BUSY.set(false);
    }
}
