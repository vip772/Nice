import com.nice.mm.core.feature.*;
import java.util.function.ToLongFunction;
public final class BudgetReview {
    static final FeatureResourcePlan CURRENT = new FeatureResourcePlan(FeatureDefinitions.all());
    static final FeatureResourcePlan PRIOR = new FeatureResourcePlan(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(FakeVoiceDurationSettings.ID)).toList());
    static void row(String name, ToLongFunction<FeatureBudget> field, long maximum) {
        long prior = PRIOR.total(field), current = CURRENT.total(field);
        System.out.println(name + "," + prior + "," + (current-prior) + "," + current + "," + maximum);
    }
    public static void main(String[] args) {
        System.out.println("resource,origin_dev,increment,current,maximum");
        row("modifyingTargets", FeatureBudget::modifyingTargets, 4096);
        row("handles", FeatureBudget::handles, 8192);
        row("ownedHandles", FeatureBudget::ownedHandles, 8192);
        row("observations", FeatureBudget::observations, 4096);
        row("taskSlots", FeatureBudget::taskSlots, 2048);
        row("cacheEntries", FeatureBudget::cacheEntries, 65536);
        row("cacheBytes", FeatureBudget::cacheBytes, FeatureResourcePlan.MAX_CACHE_BYTES);
        row("capabilityLeases", FeatureBudget::capabilityLeases, 1024);
        row("afterTargets", FeatureBudget::afterTargets, 1024);
        row("scopedTargets", FeatureBudget::scopedTargets, 1024);
        System.out.println("features," + PRIOR.features() + ",1," + CURRENT.features() + "," + FeatureResourcePlan.MAX_FEATURES);
        if (!CURRENT.modifyingPartitions().get("chat_name_sharing").equals(PRIOR.modifyingPartitions().get("chat_name_sharing"))) throw new AssertionError("Shared name capacity changed");
        if (FeatureResourcePlan.MAX_CACHE_BYTES - CURRENT.total(FeatureBudget::cacheBytes) != 32768) throw new AssertionError("Admission margin changed");
    }
}