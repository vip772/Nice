"""Full automatic-redpacket component installers + actual detail installer on reviewed JVM ABI doubles.
Reuses the existing payment installation fixture graph; no native transactions, ART or device acceptance.
"""
import ast
import argparse
from pathlib import Path
import subprocess
import tempfile
from red_packet_details_fixtures import FIXTURES
from sdk_validation import load_sdk
ROOT = Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk-classes', type=Path, required=True)
args=parser.parse_args()
classes,deps=load_sdk(args.sdk_classes)
# Execute fixture construction only, never the compilation/execution block of the old runner.
source=ROOT/'scripts/check_payment_installation_budget.py'
tree=ast.parse(source.read_text())
prefix=[]
for node in tree.body:
    if isinstance(node, ast.With): break
    prefix.append(node)
ns={'__file__':str(source)}
exec(compile(ast.Module(body=prefix,type_ignores=[]),str(source),'exec'),ns)
fixtures=ns['fixtures']
for name,text in FIXTURES.items():
    if name.startswith(('vv5/','android/content/res/','android/view/','android/widget/')) or name.endswith(('/o5.java','/x5.java','/t3.java','/p3.java','/j5.java')):
        fixtures[name]=text
fixtures['android/content/Context.java']=fixtures['android/content/Context.java'].replace('public Context getApplicationContext()', 'public android.content.res.Resources getResources(){return new android.content.res.Resources();}public Context getApplicationContext()')
fixtures['android/os/Handler.java']='''package android.os;public class Handler {
 public static int pendingTimers;private static final java.util.List<Runnable> queue=new java.util.ArrayList<>();
 private final java.util.Set<Runnable> timers=new java.util.HashSet<>();public Handler(){}public Handler(Looper l){}
 public boolean post(Runnable r){queue.add(r);return true;}
 public boolean postDelayed(Runnable r,long delay){if(timers.add(r))pendingTimers++;return true;}
 public void removeCallbacks(Runnable r){queue.remove(r);if(timers.remove(r))pendingTimers--;}
 public void removeCallbacksAndMessages(Object t){pendingTimers-=timers.size();timers.clear();}
 public static void drain(){while(!queue.isEmpty())Looper.onMain(queue.remove(0));}
}'''
h6='com/tencent/mm/plugin/luckymoney/model/h6.java'
fixtures[h6]=fixtures[h6].replace('public h6(', 'public h6(){}public h6(',1)
with tempfile.TemporaryDirectory(prefix='nice-redpacket-details-joint-') as temporary:
    out=Path(temporary)
    sources=[]
    for name,text in fixtures.items():
        path=out/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);sources.append(path)
    helper=ROOT/'runtime/src/test/java/com/nice/mm/runtime/PaymentInstallationBudgetChecks.java'
    # Expose the actual state for this test only, without replacing its production implementation.
    text=helper.read_text().replace('static int failAt = -1;', 'static com.nice.mm.runtime.features.redpacket.core.RedPacketState installedState;static int failAt = -1;').replace('var state = new RedPacketState(context);','var state = new RedPacketState(context);installedState = state;')
    path=out/'com/nice/mm/runtime/PaymentInstallationBudgetChecks.java';path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);sources.append(path)
    sources.append(ROOT/'scripts/fixtures/dpi/DensityHooks.java')
    sources.append(ROOT/'runtime/src/test/java/com/nice/mm/runtime/TransferInstallationBudgetChecks.java')
    sources.extend((ROOT/'scripts/fixtures/redpacketdetails_joint').glob('*.java'))
    cp=':'.join(map(str,[out,classes,Path('/tmp/join-json-20240303.jar'),*deps]))
    subprocess.run(['javac','--release','17','-cp',cp,'-d',temporary,*map(str,sources)],check=True)
    subprocess.run(['java','-Dnice.install.source='+str(source),'-Dnice.install.files='+temporary,'-cp',cp,'com.nice.mm.runtime.RedPacketDetailsJointChecks'],check=True,timeout=90)
print('PASS full automatic-redpacket and details direct consumers, SDK receipt current; explicit platform/native bodies')
