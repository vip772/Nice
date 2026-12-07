import com.nice.mm.core.feature.*;
import java.util.*;
import java.util.function.ToLongFunction;
public final class BudgetReport {
    public static void main(String[] args) {
        var all = FeatureDefinitions.all();
        var current = new FeatureResourcePlan(all);
        var prior = new FeatureResourcePlan(all.stream().filter(d -> !d.id().equals(RedPacketDetailsSettings.ID)).toList());
        var measures = new LinkedHashMap<String, ToLongFunction<FeatureBudget>>();
        measures.put("modifyingTargets", FeatureBudget::modifyingTargets);
        measures.put("handles", FeatureBudget::handles);
        measures.put("ownedHandles", FeatureBudget::ownedHandles);
        measures.put("observations", FeatureBudget::observations);
        measures.put("taskSlots", FeatureBudget::taskSlots);
        measures.put("cacheEntries", FeatureBudget::cacheEntries);
        measures.put("cacheBytes", FeatureBudget::cacheBytes);
        measures.put("capabilityLeases", FeatureBudget::capabilityLeases);
        measures.put("afterTargets", FeatureBudget::afterTargets);
        measures.put("scopedTargets", FeatureBudget::scopedTargets);
        System.out.println("resource,before,delta,after");
        System.out.println("features," + prior.features() + ",1," + current.features());
        measures.forEach((name, field) -> System.out.println(name + "," + prior.total(field) + ","
                + (current.total(field) - prior.total(field)) + "," + current.total(field)));
        System.out.println("cacheLimit," + (FeatureResourcePlan.MAX_CACHE_BYTES - RedPacketDetailsSettings.STATE_BYTES)
                + "," + RedPacketDetailsSettings.STATE_BYTES + "," + FeatureResourcePlan.MAX_CACHE_BYTES);
        System.out.println("cacheHeadroom," + (FeatureResourcePlan.MAX_CACHE_BYTES - current.total(FeatureBudget::cacheBytes)));
        System.out.println("physicalPartitionsAfter," + current.modifyingPartitions().values().stream().mapToInt(Integer::intValue).sum());
    }
}
