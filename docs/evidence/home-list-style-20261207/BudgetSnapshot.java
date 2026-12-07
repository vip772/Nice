import com.nice.mm.core.feature.*;
class BudgetSnapshot {
 public static void main(String[] args) {
  var p=new FeatureResourcePlan(FeatureDefinitions.all());
  System.out.println("features="+p.features());
  System.out.println("home="+p.budget(HomeCapsuleSettings.ID));
  System.out.println("sns="+p.budget(SnsAntiRecallSettings.ID));
  System.out.println("cacheTotal="+p.total(FeatureBudget::cacheBytes));
  System.out.println("cacheMaximum="+FeatureResourcePlan.MAX_CACHE_BYTES);
  System.out.println("cacheEntries="+p.total(FeatureBudget::cacheEntries));
  System.out.println("modifying="+p.total(FeatureBudget::modifyingTargets));
  System.out.println("handles="+p.total(FeatureBudget::handles));
  System.out.println("ownedHandles="+p.total(FeatureBudget::ownedHandles));
  System.out.println("observations="+p.total(FeatureBudget::observations));
  System.out.println("after="+p.total(FeatureBudget::afterTargets));
  System.out.println("scoped="+p.total(FeatureBudget::scopedTargets));
  System.out.println("taskSlots="+p.total(FeatureBudget::taskSlots));
  System.out.println("capabilityLeases="+p.total(FeatureBudget::capabilityLeases));
 }
}
