package com.nice.mm.runtime;

import android.os.Handler;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.gameemoji.GameEmojiFeature;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.GameEmojiChecks.check;

/** Adds game mode to the retained nine-consumer production graph, without replacing installers. */
public final class GameEmojiCombinationChecks {
    static void orders() throws Exception {
        for(boolean gameFirst:new boolean[]{false,true})for(boolean gameClosesFirst:new boolean[]{false,true}) {
            try(var prior=new ForwardCombinationChecks.Session()) {
                var registry=new FeatureRegistry(ConfigSchema.standard(),prior.services,"com.tencent.mm",prior.errors::add);
                var definition=FeatureDefinitions.all().stream().filter(d->d.id().equals(GameEmojiSettings.ID)).findFirst().orElseThrow();
                registry.register(definition,c->GameEmojiFeature.install(c,prior.app));
                prior.old(false);prior.forward(false);check(nativeHooks.isEmpty(),"All-off baseline");
                if(gameFirst){prior.values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(),true);registry.apply(prior.values,3180);}
                else{prior.old(true);prior.forward(true);}
                var existing=new java.util.HashMap<>(nativeHooks);
                if(gameFirst){prior.old(true);prior.forward(true);}
                else{prior.values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(),true);registry.apply(prior.values,3180);}
                check(prior.errors.isEmpty(),"Combined graph failures "+prior.errors);
                check(registry.states().get(GameEmojiSettings.ID).equals("ENABLED"),"Game installed with all related consumers");
                check(nativeHooks.size()==117,"Game shares existing sender/resume: ten-consumer graph remains 117 physical targets");
                ForwardCombinationChecks.retain(existing);
                var handles=(com.nice.mm.core.lifecycle.ResourceBudget)field(prior.services,RuntimeServices.class,"handles");
                var owned=(com.nice.mm.core.lifecycle.ResourceBudget)field(prior.services,RuntimeServices.class,"ownedHandles");
                check(handles.used(GameEmojiSettings.ID)==5&&owned.used(GameEmojiSettings.ID)==3,"Choice measures 5/8 general handles, 3/4 owned handles");
                int before=attempts;prior.values.put(ConfigSchema.LOGGING_ENABLED.id(),true);
                registry.apply(prior.values,3180);prior.old(true);prior.apply();check(attempts==before,"Unrelated configuration preserves all native handles");
                if(gameClosesFirst){prior.values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(),false);registry.apply(prior.values,3180);}
                else{prior.forward(false);prior.old(false);}
                check(nativeHooks.size()==(gameClosesFirst?117:2),"Independent first close retains other consumers");
                if(gameClosesFirst){prior.forward(false);prior.old(false);}
                else{prior.values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(),false);registry.apply(prior.values,3180);}
                for(int cycle=0;cycle<20;cycle++) {
                    prior.values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(),true);registry.apply(prior.values,3180);
                    prior.old(true);prior.forward(true);check(prior.errors.isEmpty()&&nativeHooks.size()==117,"Full graph reopen");
                    prior.values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(),false);registry.apply(prior.values,3180);
                    prior.forward(false);prior.old(false);Handler.drain();check(nativeHooks.isEmpty(),"Full graph closes to zero");
                }
                registry.close();
            }
        }
        System.out.println("PASS ten-consumer production installer graph: 117 targets, both enable/close orders, 80 full reopens, unchanged native handles, measured game handles 5/8 and owned 3/4");
    }
    public static void main(String[] args) throws Exception {orders();}
}