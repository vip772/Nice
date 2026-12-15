package com.nice.mm.runtime;

import static com.nice.mm.runtime.SnsTestSupport.*;
import com.nice.mm.core.feature.SnsWire;
import com.nice.mm.runtime.host.snsfake.LocalPostIds;
import java.lang.reflect.Method;
import java.util.*;
import com.tencent.mm.plugin.sns.model.q2;
import com.tencent.mm.plugin.sns.model.l3;

/** Full production installer -> native refresh/owned detail -> content CAS. No synthetic action11. */
public final class SnsRefreshChecks {
    static final String UNAVAILABLE="[已不可见，缓存保留]";
    static Method end(Class<?> type)throws Exception {
        return type.getMethod("onGYNetEnd",int.class,int.class,int.class,String.class,com.tencent.mm.network.y0.class,byte[].class);
    }
    static Object[] endArgs(int errorType,int code) {return new Object[]{0,errorType,code,"",new com.tencent.mm.network.y0(),new byte[0]};}
    static void view(com.tencent.mm.plugin.sns.storage.SnsInfo row)throws Throwable {
        call(row.getClass().getMethod("getTimeLine"),row,new Object[0],args->row.getTimeLine());
    }
    static void refresh(boolean first,int type,int code,long... present)throws Throwable {
        var scene=new l3();scene.e=first;
        for(long id:present)scene.data.f.add(snapshot(id,0));
        call(end(l3.class),scene,endArgs(type,code),args->null);
        android.os.Handler.drain();
    }
    static q2 pending(long id) {
        for(Object scene:com.tencent.mm.modelbase.r1.sent)if(scene instanceof q2 value&&value.e==id)return value;
        throw new AssertionError("No owned detail request for "+id+"; active="+com.tencent.mm.modelbase.r1.sent);
    }
    static void response(q2 scene,int type,int code,long objectId,int flag,int reason)throws Throwable {
        var data=(pc5.gh6)scene.d.b.a;data.e=reason;
        if(objectId!=0){data.d=snapshot(objectId,0);data.d.DeleteFlag=flag;}else data.d=null;
        call(end(q2.class),scene,endArgs(type,code),args->{com.tencent.mm.modelbase.r1.sent.remove(scene);return null;});
        android.os.Handler.drain();
    }
    static com.tencent.mm.plugin.sns.storage.SnsInfo cached(com.tencent.mm.plugin.sns.storage.f2 store,long id,String text)throws Throwable {
        var row=row(id,null);row.field_content=SnsPostChecks.timeline(text);
        store.rows.put(id,row);store.d.contents.put(id,row.field_content.clone());view(row);return row;
    }
    static String text(com.tencent.mm.plugin.sns.storage.SnsInfo row){return SnsWire.parse(row.field_content).text(5);}
    private static void staleImprove(com.tencent.mm.plugin.sns.storage.f2 store, long id, String body) {
        var stale = new jk4.p();
        stale.field_snsId = id;
        stale.field_content = SnsPostChecks.timeline(body);
        stale.i1();
        store.visible.put(id, stale);
    }
    private static void republished(com.tencent.mm.plugin.sns.storage.f2 store, long id,
                                    String expected, int publications, String why) throws Exception {
        await(() -> lk4.g.posted == publications + 1, why);
        android.os.Handler.drain();
        check(SnsWire.parse(store.visible.get(id).i1().toByteArray()).text(5).equals(expected),
                why + ": active Improve row still has stale text");
        check(store.writes.get() == 1 && store.d.attempts.get() == 1,
                why + ": read-only publication performed another CAS/write");
    }
    private static void republishMarkedDuringCooldown() throws Throwable {
        // Keep each status on its own store/owner so publication counts cannot include
        // unrelated earlier IDs or a previous worker's unfinished refresh.
        for (boolean unavailable : new boolean[]{false, true}) {
            var store = new com.tencent.mm.plugin.sns.storage.f2();
            com.tencent.mm.plugin.sns.model.p4.store = store;
            com.tencent.mm.modelbase.r1.sent.clear();
            b41.y1.current = "fixture-account";
            lk4.g.posted = 0; lk4.g.fail = false; jp0.i.override = null;
            try (var h = new Harness()) {
                h.config.put(com.nice.mm.core.feature.SnsAntiRecallSettings.CUSTOM_MARK_ENABLED.id(), true);
                h.config.put(com.nice.mm.core.feature.SnsAntiRecallSettings.CUSTOM_MARK_TEXT.id(), "[动态撤回]");
                h.apply(true, false);
                long id = unavailable ? 991 : 990;
                String body = unavailable ? "cached unavailable post" : "cached deleted post";
                String expected = (unavailable ? UNAVAILABLE + " " : "") + "[动态撤回] " + body;
                var row = cached(store, id, body);
                refresh(true, 0, 0);
                if (unavailable) response(pending(id), 4, -1, 0, 0, 1);
                else response(pending(id), 0, 0, id, 1, 0);
                await(() -> store.writes.get() == 1 && lk4.g.posted == 1,
                        "initial detail status did not persist and publish marker");
                android.os.Handler.drain();
                check(text(row).equals(expected), "initial detail status lost custom wording");

                staleImprove(store, id, body);
                int publications = lk4.g.posted;
                refresh(true, 0, 0);
                republished(store, id, expected, publications,
                        "successful empty first-page refresh failed to republish marked cached content during cooldown");
                check(com.tencent.mm.modelbase.r1.sent.isEmpty(), "cooldown refresh dispatched another detail request");

                // Expired recent admission must publish the existing hint before any new
                // network result, including when the request subsequently fails transport.
                android.os.SystemClock.offset += 61_000;
                staleImprove(store, id, body);
                publications = lk4.g.posted;
                refresh(true, 0, 0);
                q2 freshRequest = pending(id);
                republished(store, id, expected, publications,
                        "expired cooldown blocked already-marked database publication");

                staleImprove(store, id, body);
                publications = lk4.g.posted;
                refresh(true, 0, 0);
                republished(store, id, expected, publications,
                        "pending detail request blocked already-marked database publication");
                check(com.tencent.mm.modelbase.r1.sent.size() == 1 && pending(id) == freshRequest,
                        "refresh duplicated or replaced the pending detail request");
                response(freshRequest, 1, -1, 0, 0, 0);
                check(text(row).equals(expected), "transport failure erased persisted status wording");

                // A new installation has an empty recent table; publication must also be
                // independent of newly admitted detail verification, rather than just cooldown.
                h.apply(false, false);
                h.apply(true, false);
                view(row);
                staleImprove(store, id, body);
                publications = lk4.g.posted;
                refresh(true, 0, 0);
                q2 reinstalledRequest = pending(id);
                republished(store, id, expected, publications,
                        "newly admitted detail request blocked persisted status publication");
                response(reinstalledRequest, 1, -1, 0, 0, 0);
                check(h.errors.isEmpty(), "status republish errors " + h.errors);
            }
            check(RuntimeHookChecks.hooks.isEmpty(), "status republish leaked hooks");
        }
        System.out.println("PASS deleted and unavailable hints republish to the active Improve row during cooldown, expired/new admission and pending requests without another CAS");
    }

    private static void recentViewedPriority() throws Throwable {
        var store = new com.tencent.mm.plugin.sns.storage.f2();
        com.tencent.mm.plugin.sns.model.p4.store = store;
        com.tencent.mm.modelbase.r1.sent.clear();
        b41.y1.current = "fixture-account";
        lk4.g.posted = 0; lk4.g.fail = false; jp0.i.override = null;
        try (var h = new Harness()) {
            h.apply(true, false);
            // Wrap the existing 64-ID viewed ring; a 32-ID detail allowance must favor
            // the newest registrations, even though physical array slot zero is older.
            for (int index = 0; index < 80; index++) cached(store, 1000 + index, "priority " + index);
            refresh(true, 0, 0);
            var verified = new ArrayList<Long>();
            while (!com.tencent.mm.modelbase.r1.sent.isEmpty()) {
                check(com.tencent.mm.modelbase.r1.sent.size() <= 2, "viewed priority exceeded two in-flight details");
                check(verified.size() < 32, "viewed priority exceeded the existing 32-ID detail allowance");
                var scene = (q2) com.tencent.mm.modelbase.r1.sent.get(0);
                long expected = 1079 - verified.size();
                check(scene.e == expected, "detail allowance favored physical ring slots over newest view registrations: " +
                        "expected " + expected + ", actual " + scene.e + ", completed " + verified);
                verified.add(scene.e);
                response(scene, 1, -1, 0, 0, 0);
            }
            check(verified.size() == 32, "newest viewed IDs did not use the bounded 32-ID detail allowance");
            refresh(true, 0, 0);
            check(com.tencent.mm.modelbase.r1.sent.isEmpty(), "repeat refresh bypassed the 60s/32-ID allowance");
            check(h.errors.isEmpty(), "viewed-priority errors " + h.errors);
        }
        check(store.writes.get() == 0 && store.d.attempts.get() == 0 && lk4.g.posted == 0,
                "missing-list admission or transport failure marked/published an unconfirmed post");
        check(RuntimeHookChecks.hooks.isEmpty(), "viewed-priority leaked hooks");
        System.out.println("PASS wrapped 64-ID viewed ring verifies newest 32 registrations first; two in flight, repeat-refresh 60s cap and unconfirmed content preserved");
    }

    private static void accessMatrix() throws Throwable {
        // q2.I is copied from the verified smali truth table, not a guessed error-code list.
        int[][] cases = {
            {0, 0, 0, 0, 1}, {0, 0, 0, 1, 1}, {4, -1, 0, 0, 0},
            {4, -1, 1, 0, 0}, {4, -1, 0, 1, 1}, {4, -1, 1, 1, 0},
            {0, 0, 1, 1, 0}, {1, -1, 0, 0, 0}, {2, -1, 0, 0, 0},
            {3, -1, 0, 0, 0}, {5, -1, 0, 0, 0}
        };
        for (int index = 0; index < cases.length; index++) {
            int[] state = cases[index];
            var store = new com.tencent.mm.plugin.sns.storage.f2();
            com.tencent.mm.plugin.sns.model.p4.store = store;
            b41.y1.current = "fixture-account";
            com.tencent.mm.modelbase.r1.sent.clear();
            try (var h = new Harness()) {
                h.apply(true, false);
                long id = 800 + index;
                var row = cached(store, id, "access matrix");
                refresh(true, 0, 0);
                response(pending(id), state[0], state[1], state[2] == 0 ? 0 : id, 0, state[3]);
                if (state[4] == 1) {
                    await(() -> text(row).equals(UNAVAILABLE + " " + MARK + " access matrix"),
                            "native access branch omitted at " + index);
                } else {
                    check(text(row).equals("access matrix"), "non-access/error branch labelled row at " + index);
                }
                check(h.errors.isEmpty(), "matrix errors " + h.errors);
            }
        }
        check(RuntimeHookChecks.hooks.isEmpty(), "access matrix cleanup");
    }

    private static void localPostIsolation() throws Throwable {
        for (boolean writerFirst : new boolean[]{false, true}) {
            var store = new com.tencent.mm.plugin.sns.storage.f2();
            com.tencent.mm.plugin.sns.model.p4.store = store;
            com.tencent.mm.modelbase.r1.sent.clear();
            b41.y1.current = "fixture-account";
            var local = new HashSet<>(Set.of(771L));
            LocalPostIds writer = writerFirst ? LocalPostIds.register("fixture-account", () -> local) : null;
            try (var h = new Harness()) {
                h.apply(true, false);
                cached(store, 771, "local");
                if (!writerFirst) writer = LocalPostIds.register("fixture-account", () -> local);
                cached(store, 772, "ordinary");
                refresh(true, 0, 0);
                check(com.tencent.mm.modelbase.r1.sent.size() == 1, "only ordinary post may request details");
                response(pending(772), 1, -1, 0, 0, 0);
                cached(store, 773, "restored while queued");
                var scene = new l3(); scene.e = true;
                call(end(l3.class), scene, endArgs(0,0), args -> null);
                local.add(773L);
                android.os.Handler.drain();
                check(com.tencent.mm.modelbase.r1.sent.isEmpty(), "queued local detail escaped");
                h.apply(false, false);
                h.apply(true, false);
                cached(store, 771, "still local after restart");
                refresh(true, 0, 0);
                check(com.tencent.mm.modelbase.r1.sent.isEmpty(), "restored owner must still be excluded");
                writer.close();
                try (var other = LocalPostIds.register("another-account", () -> local)) {
                    writer.close();
                    check(LocalPostIds.contains("another-account",771), "stale close cleared new owner");
                    cached(store, 771, "same id in another account");
                    refresh(true, 0, 0);
                    response(pending(771), 1, -1, 0, 0, 0);
                    check(h.errors.isEmpty(), "local detail isolation errors " + h.errors);
                }
            } finally { if (writer != null) writer.close(); }
            check(!LocalPostIds.contains("fixture-account",771) && !LocalPostIds.contains("another-account",771),
                    "local index released");
        }
        System.out.println("PASS local-only posts excluded before/after install, queued restoration, restart, account and stale close");
    }

    public static void main(String[]args)throws Throwable {
        if (args.length == 1 && args[0].equals("republish-cooldown")) {
            republishMarkedDuringCooldown();
            check(RuntimeHookChecks.hooks.isEmpty(), "cooldown republish final hooks");
            return;
        }
        if (args.length == 1 && args[0].equals("recent-priority")) {
            recentViewedPriority();
            return;
        }
        localPostIsolation();
        accessMatrix();
        var store=new com.tencent.mm.plugin.sns.storage.f2();com.tencent.mm.plugin.sns.model.p4.store=store;
        com.tencent.mm.modelbase.r1.sent.clear();b41.y1.current="fixture-account";
        try(var h=new Harness()) {
            h.config.put(com.nice.mm.core.feature.SnsAntiRecallSettings.CUSTOM_MARK_ENABLED.id(),true);
            h.config.put(com.nice.mm.core.feature.SnsAntiRecallSettings.CUSTOM_MARK_TEXT.id(),"[动态撤回]");
            h.apply(true,false);
            var deleted=cached(store,420,"deleted native post");
            // User's path: read a cached post, author deletes it, timeline returns an empty first page.
            refresh(false,0,0);check(com.tencent.mm.modelbase.r1.sent.isEmpty(),"pagination sent detail requests");
            refresh(true,1,-1);check(com.tencent.mm.modelbase.r1.sent.isEmpty(),"failed refresh sent detail requests");
            refresh(true,0,0);q2 owned=pending(420);
            refresh(true,0,0);check(com.tencent.mm.modelbase.r1.sent.size()==1,"duplicate verification");
            response(owned,0,0,420,1,0);
            await(()->text(deleted).equals("[动态撤回] deleted native post"),"refresh-only native tombstone never labelled post");
            check(store.d.lastValues.size()==1,"refresh marking wrote full row");
            var visible=cached(store,421,"still visible");refresh(true,0,0,420);
            response(pending(421),0,0,421,0,0);
            check(text(visible).equals("still visible"),"list absence falsely labelled accessible post");
            var refused=cached(store,426,"server inaccessible");refresh(true,0,0,420,421);
            response(pending(426),4,-1,0,0,1);
            await(()->text(refused).equals(UNAVAILABLE+" [动态撤回] server inaccessible"),
                    "native q2.I unavailable response lost configured hint");
            var hidden=cached(store,422,"private native post");refresh(true,0,0,420,421,426);
            response(pending(422),0,0,0,0,1);
            await(()->text(hidden).equals(UNAVAILABLE+" [动态撤回] private native post"),"native inaccessible result got no configured cache hint");
            check(!text(hidden).contains(MARK),"private/empty response claimed deletion");
            var failed=cached(store,423,"network untouched");refresh(true,0,0,420,421,422);
            response(pending(423),1,-1,0,0,1);
            check(text(failed).equals("network untouched"),"network failure labelled post");
            var wrong=cached(store,424,"identity untouched");refresh(true,0,0,420,421,422,423);
            response(pending(424),0,0,999,1,0);
            check(text(wrong).equals("identity untouched"),"foreign response ID labelled cached post");
            // Callback installed globally must stay inert for another native caller's scene.
            var unowned=new q2(424,false,false);response(unowned,0,0,424,1,0);
            check(text(wrong).equals("identity untouched"),"unowned native scene changed state");
            // A native partial write with no caption still falls back to bounded detail verification.
            var reconciled=cached(store,425,"reconciled");
            var insert=com.tencent.mm.plugin.sns.model.w5.class.getMethod("h",String.class,int.class,java.util.LinkedList.class,String.class);
            var remove=reconciled.getClass().getMethod("removeSourceFlag",int.class);
            reconciled.field_sourceType=2;reconciled.__hadSetcontent=false;
            call(insert,null,new Object[]{"",2,new LinkedList<>(),""},a->{
                call(remove,reconciled,new Object[]{2},b->{reconciled.removeSourceFlag(2);return null;});
                persist(store,reconciled,null);return null;
            });
            android.os.Handler.drain();response(pending(425),0,0,425,1,0);
            await(()->text(reconciled).equals("[动态撤回] reconciled"),"nonempty refresh reconciliation lost detail result");
            android.os.SystemClock.offset += 61_000;
            refresh(true,0,0,420,421,423,424,425);
            response(pending(422),0,0,422,0,0);
            await(()->text(hidden).equals("private native post"),"restored access kept stale unavailable status");
            check(text(deleted).startsWith("[动态撤回]"),"visibility restore removed confirmed deletion");
            check(h.errors.isEmpty(),"refresh errors "+h.errors);
        }
        android.os.Handler.drain();check(RuntimeHookChecks.hooks.isEmpty(),"refresh owner leaked hooks");
        // Bounded concurrency, timeout, cleanup retry and old-account isolation.
        try(var h=new Harness()) {
            h.apply(true,false);com.tencent.mm.modelbase.r1.sent.clear();
            for(int i=0;i<6;i++)cached(store,500+i,"queue"+i);
            refresh(true,0,0);check(com.tencent.mm.modelbase.r1.sent.size()==2,"more than two native details in flight");
            android.os.Handler.expire();check(com.tencent.mm.modelbase.r1.sent.size()<=2,"timeout failed bounded concurrency");
            com.tencent.mm.modelbase.r1.failCancel=true;
            h.registry.close();android.os.Handler.drain();check(h.registry.needsRecovery()||!h.registry.states().get("sns_anti_recall").equals("DISABLED"),"cancel failure prematurely released owner");
            com.tencent.mm.modelbase.r1.failCancel=false;h.registry.close();android.os.Handler.drain();h.registry.close();
            check(com.tencent.mm.modelbase.r1.sent.isEmpty(),"cancel retry left requests");
        }
        check(RuntimeHookChecks.hooks.isEmpty(),"bounded owner leaked hooks");
        try(var h=new Harness()) {
            h.apply(true,false);com.tencent.mm.modelbase.r1.sent.clear();
            var row=cached(store,600,"old account unchanged");refresh(true,0,0);
            q2 late=pending(600);var saved=RuntimeHookChecks.hooks.get(end(q2.class));
            b41.y1.current="replacement-account";
            response(late,0,0,600,1,0);
            check(text(row).equals("old account unchanged"),"cross-account detail marked old post");
            h.registry.close();android.os.Handler.drain();h.registry.close();
            var data=(pc5.gh6)late.d.b.a;data.d=snapshot(600,0);data.d.DeleteFlag=1;
            call(saved,end(q2.class),late,endArgs(0,0),args2->null);
            check(text(row).equals("old account unchanged"),"closed generation detail marked post");
            b41.y1.current="fixture-account";
        }
        check(RuntimeHookChecks.hooks.isEmpty(),"late owner leaked hooks");
        for(int cycle=0;cycle<20;cycle++)try(var h=new Harness()) {
            com.tencent.mm.modelbase.r1.sent.clear();h.apply(true,false);
            cached(store,700+cycle,"lifecycle");refresh(true,0,0);
            check(com.tencent.mm.modelbase.r1.sent.size()==1,"request cycle did not send");
            h.config.put(com.nice.mm.core.feature.SnsAntiRecallSettings.ENABLED.id(),false);
            h.registry.apply(h.config,3180);android.os.Handler.drain();h.registry.apply(h.config,3180);
            check("DISABLED".equals(h.registry.states().get("sns_anti_recall")),"request close did not finish");
            check(com.tencent.mm.modelbase.r1.sent.isEmpty()&&RuntimeHookChecks.hooks.isEmpty(),"request cycle leaked resources");
        }
        System.out.println("PASS real empty/nonempty first-page refresh-only path without action11; owned detail/custom cache hints, native access matrix, access restore/transport/foreign/no-owner isolation; dedup, two in-flight, timeout and failed cancellation retry");
        republishMarkedDuringCooldown();
        recentViewedPriority();
    }
}
