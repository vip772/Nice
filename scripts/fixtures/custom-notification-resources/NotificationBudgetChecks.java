package com.nice.mm.runtime;

import com.nice.mm.core.feature.*;
import java.util.*;

/** Admission arithmetic, not Java/ART shallow-size or measured RAM assertions. */
public final class NotificationBudgetChecks {
    static final long M=1024L*1024,K=1024L;
    static void check(boolean value,String label){if(!value)throw new AssertionError(label);}
    public static void main(String[] args){
        FeatureDefinition definition=FeatureDefinitions.all().stream().filter(d->d.id().equals(CustomNotificationSettings.ID)).findFirst().orElseThrow();
        FeatureBudget budget=definition.budget();
        check(budget.modifyingTargets()==5,"five exclusive processor/cleanup/foreground/two sound targets");
        check(budget.handles()==21&&budget.ownedHandles()==9&&budget.afterTargets()==2,"ten modification subscriptions + two after + nine owners/leases");
        check(definition.resourceLimit()==24,"21 handles + two deferred cache wrappers + lazy task owner");
        check(budget.taskSlots()==8,"six current jobs plus two shared-worker exit tails");
        check(CustomNotificationSettings.MAX_RULES<=1024&&CustomNotificationSettings.MAX_MEMBER_CHARS<=64*1024,
            "revisit parsed-rule/member scratch proof when count or field capacity grows");
        check(CustomNotificationSettings.MAX_JSON_BYTES==256*1024&&CustomNotificationSettings.MAX_DEFAULT_JSON_BYTES==32*1024,
            "aggregate JSON byte bounds, not independent per-rule maxima");
        // Rules 6MiB: raw UTF16 <=704KiB; decoded values <=536KiB; 1027 Rules @512B;
        // two indexes <=129KiB; current scalar map/UTF8/parser <=650KiB; member replace,
        // split array/strings, <=1001 accepted-set nodes and join scratch <=3MiB.
        // Invalid duplicate/over-count members may split the full 64KiB string before refusal.
        long rules=6*M;
        long pending=2L*256*1024,work=2L*256*1024;
        // Delivery textChars+reservedChars <=512K UTF16 chars (1MiB). One serial publisher's
        // prefix/title/history/line-array assembly and bounded cancellation snapshots fit another MiB.
        long delivery=2*M;
        // Nine replies (one executing + eight queued) <=576KiB; one source snapshot <=130KiB,
        // sixfold XML escaping, assembled XML, native sender preparation and temporary strings <2.4MiB.
        long replies=3*M;
        // One serial image worker: full encoded input plus one unpublished 256x256 ARGB allocation.
        long decode=M+CustomNotificationSettings.SINGLE_IMAGE_BYTES;
        // Four 256-entry ownership/decision tables with 512-char identities, 160 callback keys,
        // 64 notices*6 PendingIntent references, four sounds and <=64-entry cleanup snapshots.
        long metadata=2*M;
        long state=rules+pending+work+delivery+replies+decode+metadata;
        check(state==15*M+M/4,"conservative retained/scratch model arithmetic");
        check(state<=CustomNotificationSettings.STATE_BYTES,"state admission covers conservative 15.25MiB module model");
        check(CustomNotificationSettings.CACHE_ENTRIES==1+CustomNotificationSettings.MAX_IMAGES,"state plus each independent bitmap debt slot");
        check(budget.cacheBytes()==CustomNotificationSettings.STATE_BYTES+CustomNotificationSettings.MAX_IMAGES*CustomNotificationSettings.SINGLE_IMAGE_BYTES,
            "budget includes state/scratch and every externally retained published bitmap");
        FeatureResourcePlan plan=new FeatureResourcePlan(FeatureDefinitions.all());
        var prior=FeatureDefinitions.all().stream().filter(d->!d.id().equals(CustomNotificationSettings.ID)).toList();
        long before=new FeatureResourcePlan(prior).total(FeatureBudget::cacheBytes),after=plan.total(FeatureBudget::cacheBytes);
        check(after-before==budget.cacheBytes(),"new owner alone contributes declared cache increase");
        check(FeatureResourcePlan.MAX_CACHE_BYTES==528*M+GroupMemberHistorySettings.STATE_BYTES
            +FloatingGroupStatisticsSettings.FRIEND_DIRECT_STATE_BYTES+6*M+GroupRenameMonitorSettings.STATE_BYTES+GroupLeaveMonitorSettings.STATE_BYTES&&after<=FeatureResourcePlan.MAX_CACHE_BYTES,
            "audited aggregate admission includes history, independent friend-direct and real-tail state");
        check(plan.modifyingPartitions().get("avatar_shape_sharing")==7
            && plan.modifyingPartitions().get("payment_message_sharing")==2
            && plan.modifyingPartitions().get("chat_name_sharing")==2
            && plan.modifyingPartitions().get("before_transfer_sharing")==1,
            "reviewed physical partitions 7/2/2/1");
        System.out.println("PASS exact notification chain budget: exclusive=5, shared subscriptions=5, after=2, handles=21, owners/leases=9, sessions=24, jobs=8");
        System.out.println("PASS conservative module state/scratch model: rules="+rules+",pending="+pending+",work="+work+",delivery="+delivery+",replies="+replies+",decode="+decode+",metadata="+metadata+",total="+state+",reservation="+CustomNotificationSettings.STATE_BYTES);
        System.out.println("PASS actual aggregate declarations before="+before+",after="+after+",delta="+(after-before)+",admissionCeiling="+FeatureResourcePlan.MAX_CACHE_BYTES+"; not process RAM, decoder/Binder/OS payload or GC evidence");
    }
}
