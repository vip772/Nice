import com.nice.mm.core.feature.*;
class BudgetReceipt {
 public static void main(String[] args) {
  var p = new FeatureResourcePlan(FeatureDefinitions.all());
  System.out.printf("{\"features\":%d,\"modifying\":%d,\"handles\":%d,\"modifying_partitions\":%d,\"handle_partitions\":%d,\"cache_bytes\":%d,\"cache_limit\":%d}%n",p.features(),p.total(FeatureBudget::modifyingTargets),p.total(FeatureBudget::handles),p.modifyingPartitions().values().stream().mapToLong(Integer::longValue).sum(),p.handlePartitions().values().stream().mapToLong(Long::longValue).sum(),p.total(FeatureBudget::cacheBytes),FeatureResourcePlan.MAX_CACHE_BYTES);
 }
}
