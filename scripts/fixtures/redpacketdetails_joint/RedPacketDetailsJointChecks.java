package com.nice.mm.runtime;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.host.*;
import com.nice.mm.runtime.features.redpacketdetails.*;
import java.lang.reflect.*;
import java.util.*;
import org.json.JSONObject;
/** Four real automatic components and real detail owner, explicit native API102/host/platform doubles. */
public final class RedPacketDetailsJointChecks {
    static int checks;
    static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
    static FeatureDefinition definition(String id){return FeatureDefinitions.all().stream().filter(d->d.id().equals(id)).findFirst().orElseThrow();}
    static long budget(RuntimeServices s,String name,String id)throws Exception{
        return ((ResourceBudget)PaymentInstallationBudgetChecks.field(s,RuntimeServices.class,name)).used(id);
    }
    static int invoke(Object receiver, JSONObject json)throws Throwable{
        Method target=receiver.getClass().getMethod("onGYNetEnd",int.class,String.class,JSONObject.class);
        int[] nativeCount={0};
        var hook=PaymentInstallationBudgetChecks.nativeHooks.get(target);
        check(hook!=null,"shared physical present");
        var chain=(io.github.libxposed.api.XposedInterface.Chain)Proxy.newProxyInstance(target.getDeclaringClass().getClassLoader(),new Class<?>[]{io.github.libxposed.api.XposedInterface.Chain.class},(p,m,a)->switch(m.getName()){
            case "getThisObject"->receiver;
            case "getArgs"->List.of(0,"",json);
            case "getExecutable"->target;
            case "proceed","proceedWith"->{nativeCount[0]++;yield null;}
            default->throw new AssertionError(m);
        });
        hook.intercept(chain);return nativeCount[0];
    }
    public static void main(String[]args)throws Throwable{
        for(boolean detailsFirst:new boolean[]{false,true})for(boolean closeDetailsFirst:new boolean[]{false,true})for(int cycle=0;cycle<20;cycle++){
            var errors=new ArrayList<Throwable>();
            try(var services=new RuntimeServices(PaymentInstallationBudgetChecks.api(),errors::add)){
                ((HostCapabilities)PaymentInstallationBudgetChecks.field(services,RuntimeServices.class,"capabilities")).register(HostDomains.DIRECTORY,HostDirectory::new);
                var values=new HashMap<String,Object>(ConfigSchema.standard().defaults());
                var registry=new FeatureRegistry(ConfigSchema.standard(),services,"com.tencent.mm",errors::add);
                boolean[] installed={false};
                PaymentInstallationBudgetChecks.install(services,registry,definition("auto_redpacket"),values,installed);
                registry.register(definition(RedPacketDetailsSettings.ID),c->RedPacketDetailsFeature.install(c,new android.app.Application()));
                var order=new ArrayList<>(List.of("auto_redpacket",RedPacketDetailsSettings.ID));if(detailsFirst)Collections.reverse(order);
                for(String id:order){if(id.equals("auto_redpacket"))values.putAll(AutoRedPacketSettings.patch(values,Map.of("hb_auto_enable",true)));else values.put(RedPacketDetailsSettings.ENABLED.id(),true);registry.apply(values,3180);}
                check(installed[0]&&errors.isEmpty(),"all full automatic and details installers healthy");
                check(PaymentInstallationBudgetChecks.nativeHooks.size()==31,"28 automatic + 4 detail - 1 shared target");
                long payment=budget(services,"paymentTargets","auto_redpacket");
                check(payment>0&&payment<=32,"real automatic target budget retained");
                var receiver=new com.tencent.mm.plugin.luckymoney.model.h6();
                var state=PaymentInstallationBudgetChecks.installedState;
                var info=new PaymentRequestInfo("synthetic","","fixture://packet","fixture://packet","room@chatroom",1,1,"","",false);
                Object receive=new Object();
                check(state.beginSilentReceive("synthetic",info,0)&&state.attachReceiveRequest(receive,info)&&state.beginSilentOpen(receive,"synthetic")!=null&&state.attachOpenRequest("synthetic",receiver),"actual automatic request ownership seeded");
                var data=new JSONObject().put("sendId","synthetic").put("totalAmount",1001).put("totalNum",3).put("recAmount",99).put("recNum",1);
                check(invoke(receiver,data)==1,"host executes once with both production consumers");
                check(data.getString("headTitle").equals("金额:0.99/10.01元\n数量:1/3\n剩余:9.02元"),"detail writes only expected title");
                check(state.silentFinishedSet.contains("synthetic")&&!state.silentOpeningSet.contains("synthetic"),"real silent handler consumes matching original JSON request");
                for(String id:closeDetailsFirst?List.of(RedPacketDetailsSettings.ID,"auto_redpacket"):List.of("auto_redpacket",RedPacketDetailsSettings.ID)){
                    if(id.equals("auto_redpacket"))values.putAll(AutoRedPacketSettings.patch(values,Map.of("hb_auto_enable",false)));else values.put(RedPacketDetailsSettings.ENABLED.id(),false);
                    registry.apply(values,3180);android.os.Handler.drain();registry.apply(values,3180);
                    boolean auto=Boolean.TRUE.equals(values.get("auto_redpacket.hb_auto_enable")),details=Boolean.TRUE.equals(values.get(RedPacketDetailsSettings.ENABLED.id()));
                    check(PaymentInstallationBudgetChecks.nativeHooks.size()==(auto?28:details?4:0),"closing only removes its own physical share");
                    if(auto)check(budget(services,"paymentTargets","auto_redpacket")==payment,"details close never changes automatic target charging");
                }
                registry.close();android.os.Handler.drain();registry.close();PaymentInstallationBudgetChecks.released(services);
                check(budget(services,"cacheBytes",RedPacketDetailsSettings.ID)==0&&budget(services,"handles","red_packet_scene_sharing")==0,"detail and shared state released");
                check(errors.isEmpty(),"no combination diagnostic failure");
            }
        }
        System.out.println("PASS full production automatic installers + details: both install/close orders x20, 31 physical targets, original request consumed once, independent charging/cleanup; "+checks+" assertions");
    }
}
