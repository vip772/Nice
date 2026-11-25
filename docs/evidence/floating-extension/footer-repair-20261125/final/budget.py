"""Record the current declared envelopes from production FeatureResourcePlan, not estimated process RAM."""
from pathlib import Path
import hashlib
import json
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[5]
OUT = Path(__file__).resolve().parent
source = '''import com.nice.mm.core.feature.*;
public final class FooterBudgetReport {
 public static void main(String[] args) {
  var plan = new FeatureResourcePlan(FeatureDefinitions.all());
  System.out.println("features="+plan.features());
  System.out.println("modifyingTargets="+plan.total(FeatureBudget::modifyingTargets));
  System.out.println("handles="+plan.total(FeatureBudget::handles));
  System.out.println("ownedHandles="+plan.total(FeatureBudget::ownedHandles));
  System.out.println("observations="+plan.total(FeatureBudget::observations));
  System.out.println("afterTargets="+plan.total(FeatureBudget::afterTargets));
  System.out.println("scopedTargets="+plan.total(FeatureBudget::scopedTargets));
  System.out.println("taskSlots="+plan.total(FeatureBudget::taskSlots));
  System.out.println("cacheEntries="+plan.total(FeatureBudget::cacheEntries));
  System.out.println("cacheBytes="+plan.total(FeatureBudget::cacheBytes));
  System.out.println("capabilityLeases="+plan.total(FeatureBudget::capabilityLeases));
  System.out.println("maxCacheBytes="+FeatureResourcePlan.MAX_CACHE_BYTES);
  System.out.println("footer="+plan.budget("floating_chat_footer"));
 }
}'''
inputs = {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest()
          for path in sorted((ROOT / 'core/src/main/java').rglob('*.java'))}
with tempfile.TemporaryDirectory(prefix='nice-footer-budget-') as directory:
    work = Path(directory)
    java = work / 'FooterBudgetReport.java'
    java.write_text(source)
    subprocess.run(['javac', '--release', '17', '-d', str(work),
                    *map(str, (ROOT / 'core/src/main/java').rglob('*.java')), str(java)], check=True)
    text = subprocess.check_output(['java', '-cp', str(work), 'FooterBudgetReport'], text=True)
    values = {line.split('=', 1)[0]: line.split('=', 1)[1] for line in text.splitlines()}
    report = {'declared': {key: int(value) if value.isdecimal() else value for key, value in values.items()},
              'delta': {'handles': 1, 'ownedHandles': 1, 'cleanupSlots': 1,
                        'modifyingTargets': 0, 'taskSlots': 0, 'cacheBytes': 0},
              'meaning': 'One owned recovery registration and cancellable bootstrap, fixed 1024-node/32-footer scratch; no new physical Hook, task pool, timer or global limit. Declarations are not measured RAM.',
              'inputs': inputs}
    (OUT / 'budget.json').write_text(json.dumps(report, indent=2) + '\n')
    print(text, end='')
