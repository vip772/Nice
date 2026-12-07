package com.nice.mm.core;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;
/** Real schema/codec/catalog/plan for the added Boolean; no Android or historical APK acceptance. */
public final class RedPacketDetailsSettingChecks {
    private static int checks;
    private static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
    public static void main(String[]args)throws Exception{
        var current=ConfigSchema.standard();
        var definitions=FeatureDefinitions.all();
        var feature=definitions.stream().filter(d->d.id().equals(RedPacketDetailsSettings.ID)).findFirst().orElseThrow();
        check(feature.category()==FeatureCategory.TRANSFER,"transfer category");
        check(feature.title().equals("红包显示详情")&&feature.route().equals("red-packet-details"),"exact title/route");
        check(Boolean.FALSE.equals(current.defaults().get(RedPacketDetailsSettings.ENABLED.id())),"default off");
        check(RedPacketDetailsSettings.ENABLED.backupPolicy()==BackupPolicy.INCLUDE,"backed up");
        var previous=new ConfigSchema(current.keys().stream().filter(k->!k.id().equals(RedPacketDetailsSettings.ENABLED.id())).toList());
        var upgraded=ConfigCodec.decode(current,ConfigCodec.encode(previous,previous.defaults(),false),false);
        check(Boolean.FALSE.equals(upgraded.get(RedPacketDetailsSettings.ENABLED.id())),"old configuration gets false");
        for(boolean backup:new boolean[]{false,true})for(boolean enabled:new boolean[]{false,true}){
            var values=new TreeMap<String,Object>(current.defaults());values.put(RedPacketDetailsSettings.ENABLED.id(),enabled);
            var old=ConfigCodec.decode(previous,ConfigCodec.encode(current,values,backup),backup);
            old=new TreeMap<>(old);old.put(ConfigSchema.LOGGING_ENABLED.id(),true);
            var restored=ConfigCodec.decode(current,ConfigCodec.encode(previous,old,backup),backup);
            check(Boolean.valueOf(enabled).equals(restored.get(RedPacketDetailsSettings.ENABLED.id())),"unknown Boolean survives old edit");
            check(Boolean.TRUE.equals(restored.get(ConfigSchema.LOGGING_ENABLED.id())),"old edit preserved");
        }
        var plan=new FeatureResourcePlan(definitions);
        var oldPlan=new FeatureResourcePlan(definitions.stream().filter(d->!d.id().equals(RedPacketDetailsSettings.ID)).toList());
        check(plan.total(FeatureBudget::cacheBytes)-oldPlan.total(FeatureBudget::cacheBytes)==RedPacketDetailsSettings.STATE_BYTES,"only new owner state bytes");
        check(feature.budget().modifyingTargets()==4&&feature.budget().handles()==6&&feature.budget().ownedHandles()==2&&feature.budget().capabilityLeases()==1,"normal and fallback ownership envelope");
        System.out.println("PASS red packet details settings "+checks+" assertions; definitions="+definitions.size()+" cache="+plan.total(FeatureBudget::cacheBytes)+" max="+FeatureResourcePlan.MAX_CACHE_BYTES+" headroom="+(FeatureResourcePlan.MAX_CACHE_BYTES-plan.total(FeatureBudget::cacheBytes)));
    }
}