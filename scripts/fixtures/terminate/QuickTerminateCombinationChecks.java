package com.nice.mm.runtime;

import android.os.Handler;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.terminate.QuickTerminateFeature;
import com.nice.mm.runtime.features.gameemoji.GameEmojiFeature;
import java.util.HashMap;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.GameEmojiChecks.check;

/** All ten retained related consumers plus the independent launcher-menu owner. */
public final class QuickTerminateCombinationChecks {
    static void termination(FeatureRegistry registry,java.util.Map<String,Object> values,boolean enabled){
        values.put(QuickTerminateSettings.ENABLED.id(),enabled);
        registry.apply(values,3180);Handler.drain();registry.apply(values,3180);
    }
    // Specified-mention removed the two former provenance targets; the retained
    // forward/game graph is 115, plus the three independent launcher-menu targets.
    static void orders()throws Exception{
        for(boolean terminateFirst:new boolean[]{false,true})for(boolean terminateClosesFirst:new boolean[]{false,true})try(var prior=new ForwardCombinationChecks.Session()){
            var registry=new FeatureRegistry(ConfigSchema.standard(),prior.services,"com.tencent.mm",prior.errors::add);
            var games=new FeatureRegistry(ConfigSchema.standard(),prior.services,"com.tencent.mm",prior.errors::add);
            var definition=FeatureDefinitions.all().stream().filter(d->d.id().equals(QuickTerminateSettings.ID)).findFirst().orElseThrow();
            var game=FeatureDefinitions.all().stream().filter(d->d.id().equals(GameEmojiSettings.ID)).findFirst().orElseThrow();
            registry.register(definition,c->QuickTerminateFeature.install(c,prior.app));
            games.register(game,c->GameEmojiFeature.install(c,prior.app));
            prior.old(false);prior.forward(false);
            if(terminateFirst)termination(registry,prior.values,true);
            else {prior.old(true);prior.forward(true);prior.values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(),true);games.apply(prior.values,3180);}
            var initial=new HashMap<>(nativeHooks);
            if(terminateFirst){prior.old(true);prior.forward(true);prior.values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(),true);games.apply(prior.values,3180);}
            else termination(registry,prior.values,true);
            ForwardCombinationChecks.retain(initial);check(prior.errors.isEmpty()&&nativeHooks.size()==118,"Eleven consumers: existing 115 plus independent two modify and one after");
            var menu=new com.tencent.mm.ui.wg(QuickTerminateChecks.original());QuickTerminateChecks.show(menu);QuickTerminateChecks.click(menu,0);
            check(menu.clicks==1&&menu.s.size()==3,"Menu still works while all related features enabled");
            check(QuickTerminateChecks.icon(QuickTerminateChecks.render(menu.r,2,null)).filter==-1,"White icon while related graph enabled");
            int installed=attempts;prior.values.put(ConfigSchema.LOGGING_ENABLED.id(),true);registry.apply(prior.values,3180);games.apply(prior.values,3180);
            check(attempts==installed,"Unrelated config preserves new and old hooks");
            if(terminateClosesFirst)termination(registry,prior.values,false);
            else{prior.values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(),false);games.apply(prior.values,3180);prior.forward(false);prior.old(false);}
            check(nativeHooks.size()==(terminateClosesFirst?115:3),"First close preserves the other graph");
            if(terminateClosesFirst){prior.values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(),false);games.apply(prior.values,3180);prior.forward(false);prior.old(false);}
            else termination(registry,prior.values,false);
            check(nativeHooks.isEmpty(),"Combined closes to zero");
            for(int cycle=0;cycle<20;cycle++){
                termination(registry,prior.values,true);prior.old(true);prior.forward(true);prior.values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(),true);games.apply(prior.values,3180);
                check(nativeHooks.size()==118&&prior.errors.isEmpty(),"Full eleven-owner reopen");
                prior.values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(),false);games.apply(prior.values,3180);prior.forward(false);prior.old(false);termination(registry,prior.values,false);
                check(nativeHooks.isEmpty(),"Reopened graph releases");
            }
            registry.close();games.close();Handler.drain();registry.close();games.close();
        }
        System.out.println("PASS eleven-consumer graph 118 targets, both enable/close orders, 80 full reopens and independent menu/handles");
    }
    static void failures()throws Exception{
        try(var prior=new ForwardCombinationChecks.Session()){
            var registry=new FeatureRegistry(ConfigSchema.standard(),prior.services,"com.tencent.mm",prior.errors::add);
            var definition=FeatureDefinitions.all().stream().filter(d->d.id().equals(QuickTerminateSettings.ID)).findFirst().orElseThrow();
            registry.register(definition,c->QuickTerminateFeature.install(c,prior.app));
            prior.old(true);prior.forward(true);var existing=new HashMap<>(nativeHooks);
            failTarget=QuickTerminateChecks.CLICK;prior.values.put(QuickTerminateSettings.ENABLED.id(),true);
            try{registry.apply(prior.values,3180);}finally{failTarget=null;}
            Handler.drain();check(registry.states().get(QuickTerminateSettings.ID).equals("FAILED"),"New feature failure explicit");
            ForwardCombinationChecks.retain(existing);check(nativeHooks.size()==115,"New failure preserves existing graph");prior.errors.clear();termination(registry,prior.values,true);
            prior.forward(false);prior.old(false);existing=new HashMap<>(nativeHooks);failAt=attempts+1;
            try{
                var configure=BalanceCoexistenceChecks.class.getDeclaredMethod("configure",java.util.Map.class,String.class,boolean.class);configure.setAccessible(true);
                for(String id:ForwardCombinationChecks.EXISTING)configure.invoke(null,prior.values,id,true);
                var old=(FeatureRegistry)field(prior.old,prior.old.getClass(),"registry");old.apply(prior.values,3180);
                check(old.states().values().stream().anyMatch("FAILED"::equals),"Existing failure explicit");
            }finally{failAt=-1;}
            ForwardCombinationChecks.retain(existing);check(registry.states().get(QuickTerminateSettings.ID).equals("ENABLED"),"Reverse failure leaves new feature enabled");
            prior.errors.clear();prior.old(true);termination(registry,prior.values,false);registry.close();
        }finally{failTarget=null;failAt=-1;}
        System.out.println("PASS new/existing reverse failure rollback preserves other native handles and retry");
    }
    public static void main(String[]args)throws Exception{orders();failures();}
}
