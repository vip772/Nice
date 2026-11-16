package com.nice.mm.runtime;

import static com.nice.mm.runtime.SnsTestSupport.*;
import com.nice.mm.core.feature.SnsWire;
import java.util.Arrays;
import java.util.concurrent.*;

/** Real async deletion worker; native storage and its transport are explicit doubles. */
final class SnsPostChecks {
    static byte[] timeline(String text) {
        byte[] bytes=text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        check(bytes.length<128,"fixture text");byte[] wire=new byte[bytes.length+2];wire[0]=42;wire[1]=(byte)bytes.length;
        System.arraycopy(bytes,0,wire,2,bytes.length);return wire;
    }
    static void run() throws Throwable {
        var store=new com.tencent.mm.plugin.sns.storage.f2();com.tencent.mm.plugin.sns.model.p4.store=store;
        try(var h=new Harness()) {
            h.apply(true,false);
            var row=row(42,null);row.field_content=timeline("visible post");store.rows.put(42L,row);store.d.contents.put(42L,row.field_content.clone());
            var delayed=com.tencent.mm.plugin.sns.ui.improve.component.data.ImproveDataUIC.u;
            String caller=Thread.currentThread().getName();
            for(int action:new int[]{9,10}) {
                call(signal("R"),new com.tencent.mm.plugin.sns.model.f3(),signalArgs(action,0,42),args->true);
                check(store.writes.get()==0,"non-delete action must not mark posts");
            }
            call(signal("R"),new com.tencent.mm.plugin.sns.model.f3(),signalArgs(11,0,42),args->false);
            check(store.writes.get()==0,"failed native action must not mark posts");
            delayed.add(42L);delayed.add(43L);
            call(signal("R"),new com.tencent.mm.plugin.sns.model.f3(),signalArgs(11,0,42),args->true);
            await(()->store.notifications.get()>0,"async action11 did not update retained content");
            check(SnsWire.parse(row.field_content).text(5).equals(MARK+" visible post"),"action11 deletion label");
            check(SnsWire.parse(store.d.contents.get(42L)).text(5).equals(MARK+" visible post"),"persisted content deletion label");
            check(store.d.lastValues.size()==1&&store.d.lastValues.containsKey("content"),"worker touched other columns");
            check(!caller.equals(store.worker),"post marking must run off native hook thread");
            check(!delayed.contains(42L)&&delayed.contains(43L),"only confirmed post removed from delayed deletion list");
            // A concurrent refresh wins over the stale snapshot. No stale comment/source/type writeback.
            var fresh=timeline("new native content");var race=row(43,null);race.field_content=timeline("old content");
            store.rows.put(43L,race);store.d.contents.put(43L,race.field_content.clone());
            store.d.beforeCompare=()->{race.field_content=fresh;store.d.contents.put(43L,fresh);};
            int completed=store.d.completed.get(),writes=store.writes.get(),notifications=store.notifications.get();
            call(signal("R"),new com.tencent.mm.plugin.sns.model.f3(),signalArgs(11,0,43),args->true);
            await(()->store.d.completed.get()>completed,"CAS race did not complete");
            check(Arrays.equals(race.field_content,fresh)&&Arrays.equals(store.d.contents.get(43L),fresh),"stale worker overwrote refreshed content");
            check(store.writes.get()==writes&&store.notifications.get()==notifications,"failed CAS reported success");
            store.d.beforeCompare=null;
            // Switching the SNS storage identity while the read is in flight must prevent any write.
            var gate=new CountDownLatch(1);var release=new CountDownLatch(1);
            store.beforeRead=()->{gate.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}};
            call(signal("R"),new com.tencent.mm.plugin.sns.model.f3(),signalArgs(11,0,43),args->true);
            check(gate.await(2,TimeUnit.SECONDS),"worker did not enter account race");
            com.tencent.mm.plugin.sns.model.p4.store=new com.tencent.mm.plugin.sns.storage.f2();release.countDown();
            h.apply(false,false);await(()->RuntimeHookChecks.hooks.isEmpty(),"closing account race hooks");
            check(store.writes.get()==writes,"old account worker wrote after storage replacement/close");
            check(h.errors.isEmpty(),"post errors "+h.errors);
        }
        check(RuntimeHookChecks.hooks.isEmpty(),"post worker/hook cleanup");
        System.out.println("PASS f3.R action11 success off-thread content-only CAS, concurrent refresh wins, unrelated delay IDs preserved, failed/non-delete pass-through and storage replacement/close isolation");
    }
}
