package com.nice.mm.core.feature;

import java.util.Map;

/** Payment configuration boundary. Implementations must persist via unified configuration IPC. */
public interface PaymentConfiguration {
    PaymentSettingSnapshot snapshot();
    /** Bounded admission; completion reports actual atomic amount/marker persistence. */
    boolean recordAmount(String nativeUrl, int fen, java.util.function.Consumer<PaymentTransactions.Result> completion);
    /** Idempotent counter event; identity must be a namespaced SHA-256 key, not a native URL. */
    boolean recordCounter(String identity, boolean success, java.util.function.Consumer<PaymentTransactions.Result> completion);
    /** Worker-only persistent lookup; never call synchronously from a Hook or UI callback. */
    boolean hasAmount(String nativeUrl);
    /** Queue one atomic patch off the host main thread; false means the patch was refused. */
    boolean update(Map<String, Object> sourceChanges);
    /** Admission is synchronous; completion reports actual persistence on a worker while active. */
    boolean updateConfirmed(Map<String, Object> sourceChanges, java.util.function.Consumer<Boolean> completion);
    /** Derive from fresh committed values on a worker; one bounded conflict re-derivation. */
    boolean transact(java.util.function.Function<PaymentSettingSnapshot, Map<String, Object>> derive,
                     java.util.function.Consumer<PaymentTransactions.Result> completion);
}