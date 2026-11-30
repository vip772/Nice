"""Read the current core resource declarations without Gradle or allocating runtime payloads."""
from pathlib import Path
import json
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
JAVA = r'''import com.nice.mm.core.feature.*;import java.util.*;import java.util.function.*;
public final class StatisticsBudgetInventory {
 public static void main(String[] args) {
  var all=FeatureDefinitions.all();var before=all.stream().filter(d->!d.id().equals(FloatingGroupStatisticsSettings.ID)).toList();
  var old=new FeatureResourcePlan(before);var plan=new FeatureResourcePlan(all);
  System.out.println("features\t"+old.features()+"\t"+plan.features());
  List<String> names=List.of("modifyingTargets","handles","ownedHandles","observations","taskSlots","cacheEntries","cacheBytes","capabilityLeases","afterTargets","scopedTargets");
  List<ToLongFunction<FeatureBudget>> fields=List.of(FeatureBudget::modifyingTargets,FeatureBudget::handles,FeatureBudget::ownedHandles,FeatureBudget::observations,FeatureBudget::taskSlots,FeatureBudget::cacheEntries,FeatureBudget::cacheBytes,FeatureBudget::capabilityLeases,FeatureBudget::afterTargets,FeatureBudget::scopedTargets);
  for(int i=0;i<names.size();i++)System.out.println(names.get(i)+"\t"+old.total(fields.get(i))+"\t"+plan.total(fields.get(i)));
  System.out.println("cacheByteCeiling\t"+(FeatureResourcePlan.MAX_CACHE_BYTES-FloatingGroupStatisticsSettings.STATE_BYTES)+"\t"+FeatureResourcePlan.MAX_CACHE_BYTES);
  for(var d:all)System.out.println("owner:"+d.id()+"\t"+d.budget().cacheBytes()+"\t"+d.budget().cacheEntries());
  System.out.println("sharedFloatingPhysical\t"+old.modifyingPartitions().get("floating_surface_sharing")+"\t"+plan.modifyingPartitions().get("floating_surface_sharing"));
 }
}'''

if __name__ == '__main__':
    with tempfile.TemporaryDirectory(prefix='nice-statistics-budget-') as temporary:
        work=Path(temporary)
        source=work/'StatisticsBudgetInventory.java'
        source.write_text(JAVA)
        subprocess.run(['javac','--release','17','-Xlint:all','-Werror','-d',str(work),*map(str,(ROOT/'core/src/main/java').rglob('*.java')),str(source)],check=True)
        result=subprocess.run(['java','-cp',str(work),'StatisticsBudgetInventory'],text=True,capture_output=True,check=True)
    rows=[line.split('\t') for line in result.stdout.splitlines()]
    report={'units':'counts; cacheBytes/cacheByteCeiling/owner cache weights are bytes, not measured process RAM',
            'before':'current definitions excluding the new statistics owner; prior ceiling reconstructed by its documented 17MiB delta',
            'totals':{r[0]:{'before':int(r[1]),'after':int(r[2])} for r in rows if not r[0].startswith('owner:')},
            'ownerCache':{r[0][6:]:{'bytes':int(r[1]),'entries':int(r[2])} for r in rows if r[0].startswith('owner:')}}
    print(json.dumps(report,ensure_ascii=False,indent=2))
