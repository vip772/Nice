package com.nice.mm.runtime;

import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.TextView;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.features.redpacketdetails.RedPacketDetailsFeature;
import com.nice.mm.runtime.host.redpacketdetails.*;
import fixture.DensityHooks;
import java.lang.reflect.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import org.json.JSONObject;

/** Production owner/registry/managers; Android and native method bodies are explicit doubles. */
public final class RedPacketDetailsChecks {
    static final String ID=RedPacketDetailsSettings.ID;
    static int checks;
    static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
    static FeatureDefinition definition(){return FeatureDefinitions.all().stream().filter(d->d.id().equals(ID)).findFirst().orElseThrow();}
    static final class Session implements AutoCloseable {
        final List<Throwable> errors=new ArrayList<>();
        final RuntimeServices services=new RuntimeServices(DensityHooks.api(),errors::add);
        final FeatureRegistry registry=new FeatureRegistry(ConfigSchema.standard(),services,"com.tencent.mm",errors::add);
        final Map<String,Object> values=new TreeMap<>(ConfigSchema.standard().defaults());
        FeatureContext context;
        Session(){registry.register(definition(),c->{context=c;RedPacketDetailsFeature.install(c,new android.app.Application());});}
        void apply(){boolean old=Looper.main;Looper.main=false;try{registry.apply(values,3180);}finally{Looper.main=old;}}
        void enable(boolean enabled){values.put(RedPacketDetailsSettings.ENABLED.id(),enabled);apply();Handler.drain();apply();}
        public void close(){registry.close();Handler.drain();registry.close();services.close();Handler.drain();}
    }
    static Object field(Object object,String name)throws Exception{var f=object.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(object);}
    static long used(RuntimeServices s,String name,String id)throws Exception{return ((ResourceBudget)field(s,name)).used(id);}
    static void released(Session s)throws Exception{
        for(String name:List.of("handles","ownedHandles","cacheBytes","cacheEntries","capabilityLeases"))check(used(s.services,name,ID)==0,"released "+name);
        check(DensityHooks.hooks.isEmpty()&&Handler.pending()==0,"physical hooks and posts released");
    }
    static JSONObject json()throws Exception{return new JSONObject().put("totalAmount",1001).put("totalNum",3).put("recNum",1).put("recAmount",99).put("sendId","synthetic");}
    static String expected(long timestamp){var date=LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp),ZoneId.systemDefault());var today=LocalDate.now();return date.format(DateTimeFormatter.ofPattern(date.toLocalDate().equals(today)?"HH:mm:ss":date.getYear()==today.getYear()?"M月d日 HH:mm:ss":"yyyy年M月d日 HH:mm:ss"));}
    static long timestamp(){return LocalDate.now().atTime(12,34,56).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();}
    static vv5.s0 holder(){var root=new ViewGroup();var view=new TextView();view.id=2131379870;view.setText("native-minute");root.addView(view);return new vv5.s0(root);}
    static TextView time(vv5.s0 holder){return holder.itemView.findViewById(2131379870);}
    static void bind(vv5.s0 holder,long timestamp){new com.tencent.mm.plugin.luckymoney.ui.t3().h(holder,new com.tencent.mm.plugin.luckymoney.ui.p3(Long.toString(timestamp/1000)),0,0,false,List.of());}
    static void sourceLogic()throws Exception{
        var logic=RedPacketDetailsLogic.INSTANCE;
        for(String zone:List.of("Asia/Shanghai","America/New_York","UTC")){
            TimeZone.setDefault(TimeZone.getTimeZone(zone));
            long now=timestamp();for(long value:new long[]{now,now-86400000L,LocalDate.now().minusYears(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()})
                check(logic.format(value).equals(expected(value)),"source local date formatting "+zone);
        }
        for(long seconds:new long[]{1262304000L,4102444800L,1800000000L}){
            check(logic.number(seconds)==seconds*1000L,"seconds range");check(logic.number(seconds*1000L)==seconds*1000L,"millis range");
            check(logic.string(" "+seconds+" ")==seconds*1000L,"trim seconds");check(logic.string(Long.toString(seconds*1000L))==seconds*1000L,"string millis");
        }
        for(String value:List.of("1262303999","4102444801","1262303999999","4102444800001","18000000000","-1800000000","abc"))check(logic.string(value)==null,"invalid timestamp rejected");
        check(logic.normalize(" 12:34\t\n  foo ").equals("12:34 foo"),"source whitespace");
        var data=json();logic.process(data);check(data.getString("headTitle").equals("金额:0.99/10.01元\n数量:1/3\n剩余:9.02元"),"literal amount/count/remainder");
        data.put("recAmount",1001);logic.process(data);check(!data.getString("headTitle").contains("剩余"),"no zero remaining");
        data.put("recAmount",1002);logic.process(data);check(!data.getString("headTitle").contains("剩余"),"no negative remaining");
        var empty=new JSONObject().put("headTitle","native");logic.process(empty);check(empty.getString("headTitle").equals("native"),"invalid totals untouched");
        check(data.getString("sendId").equals("synthetic"),"unrelated JSON fields untouched");
        System.out.println("PASS source arithmetic/ranges/local-date/whitespace and unchanged non-title JSON fields");
    }
    static void installer()throws Exception{
        try(var s=new Session()){
            s.apply();check(DensityHooks.hooks.isEmpty(),"default off");
            for(int i=0;i<20;i++){
                s.enable(true);if(!s.errors.isEmpty())s.errors.forEach(Throwable::printStackTrace);
                check("ENABLED".equals(s.registry.states().get(ID)),"real installer enabled");
                check(DensityHooks.hooks.size()==4&&used(s.services,"handles",ID)==5,"four physical targets plus owner");
                long ts=timestamp();var holder=holder();bind(holder,ts);
                check(time(holder).getText().toString().equals(expected(ts)),"record immediate seconds");
                check(Handler.pending()==1,"one second write");time(holder).setText("native overwrite");Handler.drain();
                check(time(holder).getText().toString().equals(expected(ts)),"source post reapply");
                var open=new com.tencent.mm.plugin.luckymoney.model.h6();open.onGYNetEnd(0,"",json());check(open.title.contains("剩余:9.02元"),"open scene receives title before parse");
                var detail=new com.tencent.mm.plugin.luckymoney.model.x5();detail.onGYNetEnd(0,"",json());check(detail.title.equals(open.title),"detail scene title");
                bind(holder,ts-1000);check(Handler.pending()==1,"recycled row replaces old pending");Handler.drain();
                s.enable(false);check(time(holder).getText().toString().equals("native-minute"),"close restores original formatter result");released(s);
            }
            check(s.errors.isEmpty(),"healthy callbacks "+s.errors);
        }
        System.out.println("PASS real four-target installer, 20 generations, immediate/post writes, row reuse and close restoration");
    }
    static void lifecycle()throws Exception{
        try(var s=new Session()){
            s.enable(true);var h=holder();bind(h,timestamp());s.enable(false);check(time(h).getText().toString().equals("native-minute"),"pending close restoration");released(s);
            s.enable(true);bind(h,timestamp());Handler.drain();time(h).setText("later native owner");s.enable(false);check(time(h).getText().toString().equals("later native owner"),"do not overwrite another owner");
            s.enable(true);bind(h,timestamp());Handler.drain();time(h).failSet=true;
            s.values.put(RedPacketDetailsSettings.ENABLED.id(),false);s.apply();Handler.drain();s.apply();
            check(used(s.services,"cacheBytes",ID)==RedPacketDetailsSettings.STATE_BYTES,"failed cleanup still charged");
            s.values.put(RedPacketDetailsSettings.ENABLED.id(),true);s.apply();check(!"ENABLED".equals(s.registry.states().get(ID)),"unclean old generation blocks reopen");
            time(h).failSet=false;Handler.drain();s.apply();Handler.drain();s.apply();check("ENABLED".equals(s.registry.states().get(ID)),"explicit cleanup retry recovers");
            s.enable(false);released(s);s.errors.clear();
        }
        for(int fail=1;fail<=4;fail++)try(var s=new Session()){
            DensityHooks.failAt=DensityHooks.install+fail;s.values.put(RedPacketDetailsSettings.ENABLED.id(),true);s.apply();Handler.drain();check(!"ENABLED".equals(s.registry.states().get(ID)),"partial install failed");
            DensityHooks.failAt=0;s.enable(false);released(s);
        }finally{DensityHooks.failAt=0;}
        try(var s=new Session()){
            s.enable(true);var target=com.tencent.mm.plugin.luckymoney.model.o5.class.getMethod("f",android.content.Context.class,long.class);
            DensityHooks.failTarget=target;try{com.tencent.mm.plugin.luckymoney.model.o5.f(new android.content.Context(),timestamp());throw new AssertionError("exception swallowed");}catch(RuntimeException e){check(e==DensityHooks.HOST_FAILURE,"original formatter exception");}finally{DensityHooks.failTarget=null;}
            DensityHooks.failUnhook=true;s.values.put(RedPacketDetailsSettings.ENABLED.id(),false);s.apply();Handler.drain();s.apply();
            check(used(s.services,"handles",ID)>0,"unhook failure retains quota");DensityHooks.failUnhook=false;s.enable(false);released(s);
        }finally{DensityHooks.failUnhook=false;}
        System.out.println("PASS install failure rollback, pending cancellation, conditional restoration, cleanup/unhook debt and retry");
    }
    static void shared()throws Exception{
        var target=com.tencent.mm.plugin.luckymoney.model.h6.class.getMethod("onGYNetEnd",int.class,String.class,JSONObject.class);
        for(boolean reverse:new boolean[]{false,true})for(boolean closeDetailsFirst:new boolean[]{false,true})for(int cycle=0;cycle<20;cycle++)try(var services=new RuntimeServices(DensityHooks.api(),e->{})){
            var calls=new ArrayList<String>();var subscriptions=new LinkedHashMap<String,AutoCloseable>();
            var order=new ArrayList<>(List.of(ID,"auto_redpacket"));if(reverse)Collections.reverse(order);
            for(String id:order)subscriptions.put(id,services.modify(target,id,c->{calls.add(id);if(id.equals(ID))RedPacketDetailsLogic.INSTANCE.process((JSONObject)c.argument(2));else check(((JSONObject)c.argument(2)).getString("sendId").equals("synthetic"),"claim identity preserved");return c.proceed();}));
            var scene=new com.tencent.mm.plugin.luckymoney.model.h6();int nativeBefore=DensityHooks.nativeCalls;scene.onGYNetEnd(0,"",json());
            check(calls.equals(List.of(ID,"auto_redpacket"))&&DensityHooks.nativeCalls==nativeBefore+1,"fixed order and host exactly once");
            try{services.modify(target,"auto_transfer",FeatureInvocation::proceed);throw new AssertionError("foreign owner allowed");}catch(RejectedExecutionException expected){}
            for(String close:closeDetailsFirst?List.of(ID,"auto_redpacket"):List.of("auto_redpacket",ID)){
                subscriptions.remove(close).close();calls.clear();scene.onGYNetEnd(0,"",json());check(calls.size()==subscriptions.size(),"only surviving owner notified");
                check(DensityHooks.hooks.size()==(subscriptions.isEmpty()?0:1),"shared physical lifetime");
            }
            check(used(services,"handles",ID)==0&&used(services,"handles","auto_redpacket")==0&&used(services,"handles","red_packet_scene_sharing")==0,"all shared quotas released");
        }
        try(var services=new RuntimeServices(DensityHooks.api(),e->{})){
            var a=services.modify(target,ID,c->{throw new IllegalStateException("module failure");});var b=services.modify(target,"auto_redpacket",FeatureInvocation::proceed);
            int before=DensityHooks.nativeCalls;new com.tencent.mm.plugin.luckymoney.model.h6().onGYNetEnd(0,"",json());check(DensityHooks.nativeCalls==before+1,"module failure falls through once");
            DensityHooks.failTarget=target;try{new com.tencent.mm.plugin.luckymoney.model.h6().onGYNetEnd(0,"",json());throw new AssertionError();}catch(RuntimeException failure){check(failure==DensityHooks.HOST_FAILURE,"shared native exception identity");}finally{DensityHooks.failTarget=null;}
            a.close();DensityHooks.failUnhook=true;try{b.close();throw new AssertionError();}catch(Exception expected){}check(used(services,"handles","auto_redpacket")>0,"failed last shared unhook retained");DensityHooks.failUnhook=false;b.close();
        }finally{DensityHooks.failUnhook=false;}
        System.out.println("PASS exact h6 shared chain, both enable/close orders x20, foreign rejection, original exceptions and unhook retry");
    }

    static void admission() throws Exception {
        try (var s = new Session()) {
            var bytes = (ResourceBudget) field(s.services, "cacheBytes");
            var held = bytes.reserve(ID, 1);
            s.values.put(RedPacketDetailsSettings.ENABLED.id(), true);
            s.apply();
            Handler.drain();
            check(!"ENABLED".equals(s.registry.states().get(ID)), "state weight rejection cannot enable feature");
            check(DensityHooks.hooks.isEmpty(), "no hook installed before state admission");
            check(bytes.used(ID) == 1 && used(s.services, "cacheEntries", ID) == 0,
                    "rejected cache insert returns its entry reservation");
            held.close();
            s.enable(false);
            released(s);
            s.errors.clear();
            s.enable(true);
            check(bytes.used(ID) == RedPacketDetailsSettings.STATE_BYTES, "exact 1MiB admitted");
            try {
                bytes.reserve(ID, 1);
                throw new AssertionError("state weight overflow admitted");
            } catch (RejectedExecutionException expected) { }
            s.enable(false);
            released(s);
        }
        var target = com.tencent.mm.plugin.luckymoney.model.h6.class.getMethod(
                "onGYNetEnd", int.class, String.class, JSONObject.class);
        try (var services = new RuntimeServices(DensityHooks.api(), e -> { })) {
            var payment = (ResourceBudget) field(services, "paymentTargets");
            var held = payment.reserve("auto_redpacket", 32);
            var details = services.modify(target, ID, FeatureInvocation::proceed);
            try {
                services.modify(target, "auto_redpacket", FeatureInvocation::proceed);
                throw new AssertionError("payment target overflow admitted");
            } catch (RejectedExecutionException expected) { }
            check(used(services, "handles", "auto_redpacket") == 0,
                    "payment rejection leaves no automatic subscription handle");
            check(DensityHooks.hooks.size() == 1 && payment.used("auto_redpacket") == 32,
                    "details keeps its independent physical hook when payment budget full");
            held.close();
            var automatic = services.modify(target, "auto_redpacket", FeatureInvocation::proceed);
            check(payment.used("auto_redpacket") == 1, "automatic shared subscription still pays payment quota");
            details.close();
            DensityHooks.failUnhook = true;
            try { automatic.close(); throw new AssertionError("unhook failure hidden"); }
            catch (Exception expected) { }
            check(payment.used("auto_redpacket") == 1, "failed shared unhook retains payment quota");
            DensityHooks.failUnhook = false;
            automatic.close();
            check(payment.used("auto_redpacket") == 0 && DensityHooks.hooks.isEmpty(),
                    "successful shared unhook retry releases payment and physical quota");
        } finally { DensityHooks.failUnhook = false; }
        System.out.println("PASS real state-cache admission/+1 rejection and independent payment quota/unhook debt");
    }

    public static final class Node { public Object next; Node(Object next){this.next=next;} }
    public static final class RootChild { public View first; public View later=new View(); }
    public static final class RootShadow extends vv5.s0 { public View itemView; RootShadow(View root){super(root);} }
    static void metadataAndCapacity()throws Exception{
        var m=new RedPacketDetailsMetadata();
        long ts=timestamp();
        Node cycle=new Node(null);cycle.next=cycle;
        check(m.timestamp(cycle)==null,"identity traversal cycle stops");
        Object deep=Long.toString(ts/1000);for(int i=0;i<5;i++)deep=new Node(deep);
        check(m.timestamp(deep).equals(ts),"depth-four direct timestamp field preserved");
        deep=new Node(deep);check(m.timestamp(deep)==null,"beyond depth-four recursive object stops");
        check(m.root(new RootChild())==null,"source first fallback null does not scan later fields");
        var shadow=new RootShadow(new View());check(m.root(shadow)==null,"source shadowed null itemView never selects inherited one");
        var h=holder();check(m.root(h)==h.itemView&&m.view(h,2131379870)==time(h),"holder methods and named root");
        try(var s=new Session()){
            s.enable(true);List<vv5.s0> retained=new ArrayList<>();
            for(int i=0;i<128;i++){var row=holder();retained.add(row);bind(row,ts);}
            check(Handler.pending()==128,"128 rows and posts exactly at capacity");
            var extra=holder();bind(extra,ts);check(Handler.pending()==128&&!s.errors.isEmpty(),"129th live row rejected without queue growth");
            s.enable(false);released(s);for(var row:retained)check(time(row).getText().toString().equals("native-minute"),"full ledger restored");
            s.errors.clear();s.enable(true);var row=holder();time(row).rejectPost=true;bind(row,ts);
            check(Handler.pending()==0&&!s.errors.isEmpty(),"rejected platform post has no orphan");s.enable(false);released(s);
        }
        try(var s=new Session()){
            s.enable(true);var row=holder();bind(row,ts);
            time(row).setText("native overwrite");
            time(row).onWrite=()->{s.values.put(RedPacketDetailsSettings.ENABLED.id(),false);s.apply();};
            Handler.drain();s.enable(false);released(s);
            check(time(row).getText().toString().equals("native-minute"),"close inside running write restores after action exits");
        }
        System.out.println("PASS source root/depth/cycle semantics, live row/post limit, over-limit and platform rejection release");
    }

    static void viewFallbacks()throws Exception{
        for(int mode=0;mode<4;mode++)try(var s=new Session()){
            s.enable(true);long ts=timestamp();var root=new ViewGroup();var target=new TextView();target.setText("12:34");
            var h=new vv5.s0(root);h.getters=false;h.setters=false;
            if(mode==0){target.id=2131379870;root.addView(target);} // resource id after failed holder getter
            if(mode==1)root.addView(target); // exact native text fallback
            if(mode==2){
                target.setText("index target");ViewGroup parent=root;
                int[] indexes={0,1,1,1,1};for(int i=0;i<indexes.length;i++){
                    int index=indexes[i];while(parent.getChildCount()<index)parent.addView(new View());
                    if(i==indexes.length-1)parent.addView(target);else{var child=new ViewGroup();parent.addView(child);parent=child;}
                }
            }
            bind(h,ts);
            if(mode==3){check(Handler.pending()==1,"one root post when all immediate paths absent");root.addView(target);}
            else check(target.getText().toString().equals(expected(ts)),"source fallback immediate "+mode);
            Handler.drain();check(target.getText().toString().equals(expected(ts)),"source one-shot fallback "+mode);
            s.enable(false);released(s);check(!target.getText().toString().equals(expected(ts)),"fallback restore retains native text");
        }
        System.out.println("PASS failed holder getter/setter -> resource, text, child indexes and one root-post fallback");
    }
    static void fallback()throws Exception{
        var original=com.nice.mm.runtime.host.HostEnvironment.loader;
        ClassLoader filtered=new ClassLoader(original){@Override protected Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException{
            if(Set.of("com.tencent.mm.plugin.luckymoney.model.o5","com.tencent.mm.plugin.luckymoney.ui.t3",
                    "com.tencent.mm.plugin.luckymoney.model.h6","com.tencent.mm.plugin.luckymoney.model.x5").contains(name))throw new ClassNotFoundException(name);
            return super.loadClass(name,resolve);
        }};
        com.nice.mm.runtime.host.HostEnvironment.loader=filtered;
        try{
            for(int mode=0;mode<4;mode++)try(var s=new Session()){
                final int scenario=mode;var capabilities=(com.nice.mm.core.host.HostCapabilities)field(s.services,"capabilities");
                var identity=new com.nice.mm.core.host.HostIdentity("com.tencent.mm","com.tencent.mm",3180,0,filtered,List.of(new com.nice.mm.core.host.HostIdentity.Source("fixture.dex",1,1)));
                final int[] scans={0},closed={0};
                capabilities.register(com.nice.mm.runtime.host.HostDomains.DEX,()->new com.nice.mm.core.host.DexLocator(identity,source->new com.nice.mm.core.host.DexLocator.Backend(){
                    public List<String> methods(com.nice.mm.core.host.DexQuery q)throws Exception{
                        scans[0]++;
                        if(scenario==3)throw new RejectedExecutionException("fixture capacity");
                        if(q.id().endsWith("time")){
                            if(scenario==1)throw new java.io.IOException("fixture scan failure");
                            return scenario==2?List.of():List.of("Lcom/tencent/mm/plugin/luckymoney/model/AltDetails;->format(Landroid/content/Context;J)Ljava/lang/String;");
                        }
                        if(q.id().endsWith("detail"))return scenario==2?List.of():List.of("Lcom/tencent/mm/plugin/luckymoney/model/AltDetails;->cgi()Ljava/lang/String;");
                        return List.of();
                    }
                    public void close(){closed[0]++;}
                },()->{},128));
                s.values.put(RedPacketDetailsSettings.ENABLED.id(),true);s.apply();
                if(scenario<2){check("ENABLED".equals(s.registry.states().get(ID)),"optional fallback retains available targets");check(DensityHooks.hooks.size()==(scenario==0?2:1),"selected DEX target count");}
                else check(!"ENABLED".equals(s.registry.states().get(ID))&&DensityHooks.hooks.isEmpty(),"empty/error lookup cannot claim installation");
                check(scans[0]==closed[0],"each actual DEX backend exits");
                s.enable(false);released(s);
            }
        }finally{com.nice.mm.runtime.host.HostEnvironment.loader=original;}
        System.out.println("PASS real leased DEX fallback, source partial lookup, no targets and capacity failure rollback; backend descriptors are explicit fixtures");
    }
    public static void main(String[]args)throws Exception{sourceLogic();installer();lifecycle();shared();admission();metadataAndCapacity();viewFallbacks();fallback();System.out.println("PASS red packet details "+checks+" assertions; JVM doubles, not ART/device/transactions/performance acceptance");}
}
