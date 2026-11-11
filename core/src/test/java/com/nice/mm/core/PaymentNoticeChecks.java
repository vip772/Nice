package com.nice.mm.core;
import com.nice.mm.core.feature.PaymentNoticeDelivery;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public final class PaymentNoticeChecks {
    private static void check(boolean value) { if(!value) throw new AssertionError(); }
    private static PaymentNoticeDelivery.Notice notice(boolean system, boolean toast) {
        return new PaymentNoticeDelivery.Notice("title","body","toast","talker","url",0,system,toast,true,true,"");
    }
    public static void main(String[] args) throws Exception {
        List<PaymentNoticeDelivery.Completion> callbacks=new ArrayList<>();
        List<String> channels=new ArrayList<>();
        PaymentNoticeDelivery delivery=new PaymentNoticeDelivery((n,s,t,c)->{channels.add(s+":"+t);callbacks.add(c);});
        check(delivery.offer("key",notice(true,true)));
        check(delivery.offer("key",notice(true,true)) && callbacks.size()==1);
        callbacks.get(0).complete(false,true); callbacks.get(0).complete(true,false);
        delivery.replay(); check(channels.get(1).equals("true:false"));
        callbacks.get(0).complete(true,true); // stale duplicate must not complete the new attempt.
        delivery.replay(); check(callbacks.size()==2);
        callbacks.get(1).complete(true,true);
        check(delivery.offer("key",notice(true,true)) && callbacks.size()==2);
        delivery.close(); check(!delivery.offer("late",notice(true,true)));
        callbacks.get(1).complete(false,false); delivery.replay(); check(callbacks.size()==2);
        List<PaymentNoticeDelivery.Completion> suppressedReceipts=new ArrayList<>();
        AtomicInteger suppressedSends=new AtomicInteger();
        PaymentNoticeDelivery suppression=new PaymentNoticeDelivery((n,s,t,c)->{suppressedSends.incrementAndGet();suppressedReceipts.add(c);});
        suppression.offer("failed:url",notice(true,true));
        check(suppressedReceipts.get(0).isActive());
        check(suppression.suppress("failed:url"));check(!suppressedReceipts.get(0).isActive());
        suppressedReceipts.get(0).complete(true,false);suppressedReceipts.get(0).complete(false,false);
        check(suppression.offer("failed:url",notice(true,true)));suppression.replay();check(suppressedSends.get()==1);
        check(suppression.suppress("failed:before"));suppression.offer("failed:before",notice(true,false));check(suppressedSends.get()==1);
        for(int i=0;i<64;i++)check(suppression.offer("pending"+i,notice(true,false)));
        check(!suppression.offer("overflow",notice(true,false)));check(suppression.suppress("pending0"));
        check(suppression.offer("replacement",notice(true,false)));suppression.close();check(!suppression.suppress("closed"));
        List<Runnable> wakeups=new ArrayList<>();List<Long> delays=new ArrayList<>();AtomicInteger retrySends=new AtomicInteger();
        PaymentNoticeDelivery timed=new PaymentNoticeDelivery((n,s,t,c)->{retrySends.incrementAndGet();c.complete(true,false);},
                (delay,action)->{delays.add(delay);wakeups.add(action);return true;});
        timed.offer("timed",notice(true,false));check(wakeups.size()==1);
        for(int i=0;i<3;i++){check(wakeups.size()==1);wakeups.remove(0).run();}
        check(wakeups.isEmpty()&&retrySends.get()==4&&delays.equals(List.of(1000L,2000L,4000L)));
        timed.offer("timed",notice(true,false));check(wakeups.isEmpty()&&retrySends.get()==4);timed.close();
        AtomicInteger rejectedWakeups=new AtomicInteger();
        PaymentNoticeDelivery retryRejected=new PaymentNoticeDelivery((n,s,t,c)->c.complete(true,false),
                (delay,action)->{rejectedWakeups.incrementAndGet();return false;});
        retryRejected.offer("rejected",notice(true,false));check(rejectedWakeups.get()>0&&rejectedWakeups.get()<=3);retryRejected.close();
        List<Runnable> backlogWakeups=new ArrayList<>();AtomicInteger[] backlogCounts=new AtomicInteger[64];
        java.util.Map<String,PaymentNoticeDelivery.Completion> heldReceipts=new java.util.HashMap<>();
        for(int i=0;i<64;i++)backlogCounts[i]=new AtomicInteger();
        PaymentNoticeDelivery backlog=new PaymentNoticeDelivery((n,s,t,c)->{
            int index=Integer.parseInt(n.title);backlogCounts[index].incrementAndGet();heldReceipts.put(n.title,c);
        },(delay,action)->{backlogWakeups.add(action);return true;});
        for(int i=0;i<64;i++)backlog.offer("backlog"+i,new PaymentNoticeDelivery.Notice(""+i,"","","","",0,true,false,false,false,""));
        for(var receipt:new ArrayList<>(heldReceipts.values()))receipt.complete(true,false);
        int ticks=0;
        while(!backlogWakeups.isEmpty()&&ticks++<100){
            backlogWakeups.remove(0).run();
            for(var receipt:new ArrayList<>(heldReceipts.values()))receipt.complete(true,false);
        }
        check(ticks<100);for(var counter:backlogCounts)check(counter.get()==4);
        for(int i=0;i<64;i++)check(backlog.offer("backlog"+i,notice(true,false)));
        check(backlogWakeups.isEmpty());backlog.close();
        AtomicInteger attempts=new AtomicInteger();
        PaymentNoticeDelivery rejects=new PaymentNoticeDelivery((n,s,t,c)->{attempts.incrementAndGet();throw new java.util.concurrent.RejectedExecutionException();});
        check(rejects.offer("retry",notice(true,false))); check(attempts.get()==1);
        rejects.replay(); check(attempts.get()==2); rejects.close();
        PaymentNoticeDelivery capacity=new PaymentNoticeDelivery((n,s,t,c)->{});
        for(int i=0;i<64;i++) check(capacity.offer("pending"+i,notice(true,false)));
        check(!capacity.offer("overflow",notice(true,false)));capacity.close();
        PaymentNoticeDelivery completed=new PaymentNoticeDelivery((n,s,t,c)->{if(s)c.complete(true,true);if(t)c.complete(false,true);});
        for(int i=0;i<512;i++)check(completed.offer("done"+i,notice(true,true)));
        check(!completed.offer("full",notice(true,true)));check(completed.offer("done0",notice(true,true)));completed.close();
        PaymentNoticeDelivery bytes=new PaymentNoticeDelivery((n,s,t,c)->{});
        var large=new PaymentNoticeDelivery.Notice("x".repeat(32768),"","","","",0,true,false,false,false,"");
        int admitted=0;while(bytes.offer("bytes"+admitted,large))admitted++;
        check(admitted>0 && admitted<64);bytes.close();
        AtomicInteger[] hits=new AtomicInteger[8];for(int i=0;i<8;i++)hits[i]=new AtomicInteger();
        PaymentNoticeDelivery fair=new PaymentNoticeDelivery((n,s,t,c)->{hits[Integer.parseInt(n.title)].incrementAndGet();c.complete(true,false);});
        for(int i=0;i<8;i++) fair.offer("fair"+i,new PaymentNoticeDelivery.Notice(""+i,"","","","",0,true,false,false,false,""));
        fair.replay();fair.replay();for(var hit:hits)check(hit.get()>0);fair.close();
        for(int round=0;round<40;round++) {
            AtomicInteger sends=new AtomicInteger();CountDownLatch start=new CountDownLatch(1);
            PaymentNoticeDelivery concurrent=new PaymentNoticeDelivery((n,s,t,c)->sends.incrementAndGet());
            List<Thread> threads=new ArrayList<>();
            for(int i=0;i<8;i++){Thread thread=new Thread(()->{try{start.await();concurrent.offer("same",notice(true,true));}catch(InterruptedException e){throw new AssertionError(e);}});threads.add(thread);thread.start();}
            start.countDown();for(Thread thread:threads)thread.join();check(sends.get()==1);concurrent.close();
        }
        System.out.println("PASS: notification partial delivery, replay, duplicate/stale receipts, close, count/byte budgets, fairness and 40x8 concurrent admission");
    }
}
