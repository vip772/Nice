package com.nice.mm.runtime.host.payment;
import android.content.Context;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.PaymentConfiguration;
import com.nice.mm.core.feature.PaymentSettingSnapshot;
import com.nice.mm.core.feature.PaymentTransactions;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
/** Generation-owned serialized configuration operations, up to 32 queued/running transactions. */
public final class ManagedPaymentConfiguration implements PaymentConfiguration, AutoCloseable {
    private final PaymentTransactions transactions;
    private final PaymentConfigClient client;
    private ManagedPaymentConfiguration(FeatureContext feature, Context context) {
        client = new PaymentConfigClient(feature, context);
        PaymentSettingSnapshot initial = client.read();
        if (initial == null) throw new IllegalStateException("Payment configuration unavailable");
        transactions = new PaymentTransactions(32, feature::submit, new PaymentTransactions.Transport() {
            @Override public PaymentSettingSnapshot read() { return client.read(); }
            @Override public PaymentTransactions.Result commit(Map<String, Object> expected, Map<String, Object> changes) {
                return switch (client.commit(expected, changes)) {
                    case COMMITTED -> PaymentTransactions.Result.COMMITTED;
                    case CONFLICT -> PaymentTransactions.Result.CONFLICT;
                    case REFUSED, CLOSED -> PaymentTransactions.Result.REFUSED;
                    case UNKNOWN -> PaymentTransactions.Result.FAILED;
                };
            }
        }, feature::isActive, feature::report, initial);
    }
    /** Installation worker only; ownership rejection closes the initialized adapter. */
    public static ManagedPaymentConfiguration open(FeatureContext feature, Context context) throws Exception {
        ManagedPaymentConfiguration result = new ManagedPaymentConfiguration(feature, context);
        feature.own(result);
        return result;
    }
    @Override public boolean recordCounter(String identity, boolean success, Consumer<PaymentTransactions.Result> completion) {
        com.nice.mm.core.feature.PaymentStatistics.validateIdentity(identity);
        return transactions.operation(() -> client.recordCounter(identity, success) ?
                PaymentTransactions.Result.COMMITTED : PaymentTransactions.Result.REFUSED, completion);
    }
    @Override public boolean recordAmount(String nativeUrl, int fen, Consumer<PaymentTransactions.Result> completion) {
        String identity = com.nice.mm.core.feature.PaymentStatistics.amountIdentity(nativeUrl);
        if (fen <= 0) throw new IllegalArgumentException("Invalid amount");
        return transactions.operation(() -> client.recordAmount(identity, fen) ?
                PaymentTransactions.Result.COMMITTED : PaymentTransactions.Result.REFUSED, completion);
    }
    @Override public boolean hasAmount(String nativeUrl) {
        return client.hasAmount(com.nice.mm.core.feature.PaymentStatistics.amountIdentity(nativeUrl));
    }
    @Override public PaymentSettingSnapshot snapshot() { return transactions.snapshot(); }
    @Override public boolean update(Map<String, Object> changes) {
        return updateConfirmed(changes, ignored -> { });
    }
    @Override public boolean updateConfirmed(Map<String, Object> changes, Consumer<Boolean> completion) {
        Map<String, Object> immutable = Map.copyOf(changes);
        PaymentSettingSnapshot original = snapshot();
        return transact(fresh -> {
            for (String key : immutable.keySet()) {
                if (!java.util.Objects.equals(original.explicitValue(key), fresh.explicitValue(key)))
                    throw new com.nice.mm.core.feature.PaymentConfigMutation.ConflictException();
            }
            return immutable;
        }, result -> completion.accept(result == PaymentTransactions.Result.COMMITTED));
    }
    @Override public boolean transact(Function<PaymentSettingSnapshot, Map<String, Object>> derive,
                                      Consumer<PaymentTransactions.Result> completion) {
        return transactions.submit(derive, completion);
    }
    @Override public void close() { transactions.close(); }
}
