package com.nice.mm.runtime.host.payment;
import java.util.List;
import java.util.function.Consumer;
public interface PaymentGroups {
    record Change(String id, String operation, String label) { }
    List<String> groups() throws Exception;
    AutoCloseable subscribe(Consumer<Change> listener) throws Exception;
}
