package com.nice.mm.core.feature;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.Objects;

/** Bounded generation-local recovery. Ambiguous counter commits are never blindly repeated. */
public final class PaymentStatRecovery implements AutoCloseable {
    public interface Operation { boolean submit(Consumer<PaymentTransactions.Result> completion); }
    public interface Wakeup { boolean schedule(long delay, Runnable action); }
    private static final class Entry {
        Operation operation;
        final String identity;
        final boolean idempotent;
        boolean busy, uncertain;
        int attempts;
        Entry(String identity, Operation operation, boolean idempotent) {
            this.identity=identity; this.operation=operation; this.idempotent=idempotent;
        }
    }
    private final Map<String,Entry> entries=new LinkedHashMap<>();
    private final Wakeup wakeup;
    private final boolean retainCompleted;
    private int pending, round;
    private boolean closed, queued;
    public PaymentStatRecovery(Wakeup wakeup) { this(wakeup, true); }
    public PaymentStatRecovery(Wakeup wakeup, boolean retainCompleted) {
        this.wakeup=wakeup; this.retainCompleted=retainCompleted;
    }
    /** Only fixed SHA-256 identities are retained as keys. False is explicit capacity rejection. */
    public boolean offer(String identity, boolean idempotent, Operation operation) {
        if (!enqueue(identity, idempotent, operation)) return false;
        dispatch(); return true;
    }
    /** Admission only: never runs callbacks. Call dispatch after releasing the business state lock. */
    public boolean enqueue(String identity, boolean idempotent, Operation operation) {
        PaymentStatistics.validateIdentity(identity);
        Objects.requireNonNull(operation);
        synchronized(this) {
            if(closed) return false;
            if(!entries.containsKey(identity)) {
                if(entries.size()>=512 || pending>=64) return false;
                entries.put(identity,new Entry(identity,operation,idempotent)); pending++; round=0;
            }
        }
        return true;
    }
    /** Run admitted work outside business state locks and arm bounded retries. */
    public void dispatch() { replay(); arm(); }
    public void replay() {
        List<Entry> ready=new ArrayList<>(4);
        synchronized(this) {
            if(closed) return;
            List<String> keys=new ArrayList<>(4);
            for(var item:entries.entrySet()) {
                Entry entry=item.getValue();
                if(entry.operation!=null && !entry.busy && !entry.uncertain && entry.attempts<4) {
                    entry.busy=true;entry.attempts++;ready.add(entry);keys.add(item.getKey());
                    if(ready.size()==4) break;
                }
            }
            for(String key:keys) { Entry entry=entries.remove(key);entries.put(key,entry); }
        }
        for(Entry entry:ready) {
            Operation operation;
            synchronized(this) { if(closed) return; operation=entry.operation; }
            Consumer<PaymentTransactions.Result> receipt=new Consumer<>() {
                boolean returned;
                @Override public void accept(PaymentTransactions.Result result) {
                    synchronized(PaymentStatRecovery.this) {
                        if(returned || closed) return;
                        returned=true;entry.busy=false;
                        if(result==PaymentTransactions.Result.COMMITTED || result==PaymentTransactions.Result.UNCHANGED) {
                            entry.operation=null;pending--;
                            if (!retainCompleted) entries.remove(entry.identity, entry);
                        } else if(result==PaymentTransactions.Result.FAILED && !entry.idempotent) {
                            // Keep the identity but release captured business objects. Requires persistent reconciliation.
                            entry.uncertain=true;entry.operation=null;pending--;
                        }
                    }
                    arm();
                }
            };
            try { if(!operation.submit(receipt)) receipt.accept(PaymentTransactions.Result.REFUSED); }
            catch(RuntimeException failure) { receipt.accept(PaymentTransactions.Result.FAILED); }
        }
    }
    private void arm() {
        long delay;
        synchronized(this) {
            if(closed || wakeup==null || queued || round>=64) return;
            boolean waiting=false;
            for(Entry entry:entries.values()) if(entry.operation!=null && !entry.busy && !entry.uncertain && entry.attempts<4) { waiting=true;break; }
            if(!waiting) return;
            queued=true;delay=1000L << Math.min(2,round++);
        }
        boolean accepted;
        try { accepted=wakeup.schedule(delay,()->{
            synchronized(PaymentStatRecovery.this) { queued=false;if(closed)return; }
            replay();arm();
        }); } catch(RuntimeException rejected) { accepted=false; }
        if(!accepted) synchronized(this) { queued=false; }
    }
    @Override public synchronized void close() { closed=true;entries.clear();pending=0; }
}
