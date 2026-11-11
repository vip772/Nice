package com.nice.mm.core.lifecycle;
/** Platform cleanup may finish on its required thread after close returns.
 * The enclosing owner retains the handle and reservation until this reports true.
 * Explicit close or the next enable retries failures; no polling is introduced.
 */
@SuppressWarnings("try")
public interface DeferredCleanup extends AutoCloseable {
    boolean cleanupComplete();
}
