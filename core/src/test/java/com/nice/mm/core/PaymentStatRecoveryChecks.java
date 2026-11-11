package com.nice.mm.core;
import com.nice.mm.core.feature.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
public final class PaymentStatRecoveryChecks {
    private static void check(boolean value){if(!value)throw new AssertionError();}
    private static String id(String value){return PaymentStatistics.amountIdentity(value);}
    public static void main(String[] args){
        List<Runnable> wakes=new ArrayList<>();List<Long> delays=new ArrayList<>();
        PaymentStatRecovery recovery=new PaymentStatRecovery((delay,action)->{delays.add(delay);wakes.add(action);return true;});
        AtomicInteger count=new AtomicInteger();
        PaymentStatRecovery.Operation refuses=c->{count.incrementAndGet();return false;};
        check(recovery.offer(id("counter"),false,refuses));
        for(int i=0;i<3;i++){check(wakes.size()==1);wakes.remove(0).run();}
        check(count.get()==4&&wakes.isEmpty()&&delays.equals(List.of(1000L,2000L,4000L)));
        recovery.close();check(!recovery.offer(id("closed"),false,refuses));
        AtomicInteger uncertain=new AtomicInteger();PaymentStatRecovery safe=new PaymentStatRecovery(null);
        PaymentStatRecovery.Operation ambiguous=c->{uncertain.incrementAndGet();c.accept(PaymentTransactions.Result.FAILED);return true;};
        safe.offer(id("ambiguous"),false,ambiguous);safe.offer(id("ambiguous"),false,ambiguous);safe.replay();check(uncertain.get()==1);
        AtomicInteger money=new AtomicInteger();safe.offer(id("money"),true,c->{int attempt=money.incrementAndGet();c.accept(attempt==1?PaymentTransactions.Result.FAILED:PaymentTransactions.Result.COMMITTED);return true;});
        safe.replay();safe.replay();check(money.get()==2);
        List<Consumer<PaymentTransactions.Result>> receipts=new ArrayList<>();
        AtomicInteger pending=new AtomicInteger();PaymentStatRecovery concurrent=new PaymentStatRecovery(null);
        PaymentStatRecovery.Operation held=c->{pending.incrementAndGet();receipts.add(c);return true;};
        concurrent.offer(id("same"),false,held);concurrent.offer(id("same"),false,held);check(pending.get()==1);
        receipts.get(0).accept(PaymentTransactions.Result.CONFLICT);concurrent.replay();check(pending.get()==2);
        receipts.get(0).accept(PaymentTransactions.Result.COMMITTED);concurrent.replay();check(pending.get()==2);
        receipts.get(1).accept(PaymentTransactions.Result.COMMITTED);concurrent.offer(id("same"),false,held);check(pending.get()==2);
        concurrent.close();receipts.get(1).accept(PaymentTransactions.Result.REFUSED);
        PaymentStatRecovery capacity=new PaymentStatRecovery(null);
        for(int i=0;i<64;i++)check(capacity.offer(id("pending"+i),false,c->true));
        check(!capacity.offer(id("overflow"),false,c->true));capacity.close();
        PaymentStatRecovery done=new PaymentStatRecovery(null);
        for(int i=0;i<512;i++)check(done.offer(id("done"+i),false,c->{c.accept(PaymentTransactions.Result.COMMITTED);return true;}));
        check(!done.offer(id("full"),false,c->true));done.close();safe.close();
        var durableRecovery = new PaymentStatRecovery(null, false);
        for (int i=0;i<2048;i++) check(durableRecovery.offer(id("durable"+i),true,c->{c.accept(PaymentTransactions.Result.COMMITTED);return true;}));
        durableRecovery.close();
        // Real recovery plus real transaction executor: the durable operation commits,
        // throws while returning its acknowledgement, then confirms the same identity on retry.
        List<Runnable> transactions=new ArrayList<>();List<Runnable> scheduled=new ArrayList<>();
        Set<String> durable=new HashSet<>();AtomicInteger persisted=new AtomicInteger();
        PaymentSettingSnapshot snapshot=new PaymentSettingSnapshot(Map.of(),Set.of());
        PaymentTransactions tx=new PaymentTransactions(8,transactions::add,new PaymentTransactions.Transport(){
            @Override public PaymentSettingSnapshot read(){return snapshot;}
            @Override public PaymentTransactions.Result commit(Map<String,Object> expected,Map<String,Object> changes){throw new AssertionError();}
        },()->true,ignored->{},snapshot);
        PaymentStatRecovery lostReply=new PaymentStatRecovery((delay,action)->{scheduled.add(action);return true;});
        String event=id("persistent-counter");AtomicInteger executions=new AtomicInteger();
        PaymentStatRecovery.Operation atomic=completion->tx.operation(()->{
            executions.incrementAndGet();
            if(durable.add(event)){persisted.incrementAndGet();throw new IllegalStateException("injected lost reply");}
            return PaymentTransactions.Result.COMMITTED;
        },completion);
        lostReply.offer(event,true,atomic);check(transactions.size()==1);transactions.remove(0).run();
        check(persisted.get()==1&&scheduled.size()==1);scheduled.remove(0).run();transactions.remove(0).run();
        check(persisted.get()==1&&executions.get()==2);lostReply.offer(event,true,atomic);check(transactions.isEmpty());
        lostReply.close();tx.close();
        // All 64 held entries receive four attempts; duplicate offers cannot restart exhaustion.
        List<Runnable> backlogWakes=new ArrayList<>();List<Consumer<PaymentTransactions.Result>> backlogReceipts=new ArrayList<>();
        int[] attempted=new int[64];
        PaymentStatRecovery backlog=new PaymentStatRecovery((delay,action)->{backlogWakes.add(action);return true;});
        for(int i=0;i<64;i++){final int index=i;check(backlog.offer(id("backlog"+i),true,c->{attempted[index]++;backlogReceipts.add(c);return true;}));}
        int ticks=0;
        while(!backlogReceipts.isEmpty()||!backlogWakes.isEmpty()){
            var returned=new ArrayList<>(backlogReceipts);backlogReceipts.clear();
            for(var receipt:returned)receipt.accept(PaymentTransactions.Result.REFUSED);
            if(!backlogWakes.isEmpty()){check(++ticks<100);backlogWakes.remove(0).run();}
        }
        for(int value:attempted)check(value==4);
        for(int i=0;i<64;i++)check(backlog.offer(id("backlog"+i),true,c->{throw new AssertionError();}));
        check(backlogWakes.isEmpty());backlog.close();
        System.out.println("PASS: statistics refusal/conflict recovery, bounded timed retries, ambiguous counter no-repeat, idempotent amount retry, stale/duplicate receipts, close and capacities");
    }
}