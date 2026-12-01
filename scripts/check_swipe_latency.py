"""Overlay current swipe production on a retained SDK build and test native quote dispatch.
The SDK directory supplies unchanged dependencies, not proof of a full current build.
Android/native bodies remain explicit JVM fixtures; no timing or device acceptance.
"""
import argparse
import ast
from pathlib import Path
import subprocess

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk', type=Path, required=True, help='Existing real SDK/API102 compiled classes')
parser.add_argument('--work', type=Path, required=True, help='New, empty output directory')
parser.add_argument('--baseline-ref', help='Compile the unmodified runtime at this Git ref for the failure control')
parser.add_argument('--full', action='store_true', help='Run all existing swipe and related-owner suites')
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
assert (args.sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file(), args.sdk
assert not args.work.exists(), 'Use a new work directory; stale classes are not reused'
args.work.mkdir(parents=True)

# Reuse the reviewed fixture/dependency preparation without invoking its full-runtime compiler.
source = root / 'scripts/check_swipe_quote.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.If):
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
fixtures, deps, libs = (namespace[key] for key in ('fixtures', 'deps', 'libs'))
footer = namespace['contracts']['Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;']
assert ('V1', '(Ljava/lang/String;JLp95/i;)V') in footer
assert not any(name in ('setLastQuoteMsgInfo', 'setLastQuoteMsgId') for name, _ in footer)
print('PASS retained 3180 footer uses V1 and has no legacy info/ID setters', flush=True)

classes = args.work / 'classes'
classes.mkdir()
cp = ':'.join(map(str, [classes, args.sdk, *deps]))
kotlin = list((root / 'runtime/src/main/java/com/nice/mm/runtime/host/swipe').glob('*.kt'))
if args.baseline_ref:
    runtime = Path('runtime/src/main/java/com/nice/mm/runtime/host/swipe/SwipeQuoteRuntime.kt')
    baseline = args.work / runtime.name
    baseline.write_bytes(subprocess.check_output(['git', 'show', args.baseline_ref + ':' + str(runtime)], cwd=root))
    kotlin = [baseline if path.name == runtime.name else path for path in kotlin]
    print('CONTROL runtime source from ' + args.baseline_ref, flush=True)

def run(command, timeout=None):
    print('> ' + ' '.join(map(str, command)), flush=True)
    result = subprocess.run(list(map(str, command)), timeout=timeout)
    print('[exit code: ' + str(result.returncode) + ']', flush=True)
    result.check_returncode()

run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
     'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
     '-jvm-target', '17', '-Xfriend-paths=' + str(args.sdk), '-classpath', cp,
     '-d', classes, *kotlin])
paths = []
for name, text in fixtures.items():
    path = args.work / 'fixtures' / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)
    paths.append(path)
paths.extend(root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
    'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
paths.extend(root / 'scripts/fixtures/balance' / name for name in (
    'CustomBalanceRuntimeChecks.java', 'ModificationBudgetChecks.java'))
paths.extend((root / 'scripts/fixtures/message').glob('*.java'))
paths.extend((root / 'scripts/fixtures/swipe').glob('*.java'))
run(['javac', '--release', '17', '-cp', cp, '-d', classes, *paths])
alias = classes / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
runtime_cp = ':'.join(map(str, [xml, Path('/tmp/join-json-20240303.jar')])) + ':' + cp
suites = ('ModificationBudgetChecks', 'ChatBindingChecks', 'MessageDetailsChecks', 'SwipeQuoteChecks') if args.full else ('SwipeQuoteChecks',)
for suite in suites:
    run(['java', '-Dnice.install.source=' + str(namespace['source']),
         '-Dnice.install.files=' + str(args.work), '-Dnice.profile.files=' + str(args.work / 'profile-files'),
         '-cp', runtime_cp, 'com.nice.mm.runtime.' + suite,
         *([] if args.full else ['quote-latency'])], timeout=120)
print('PASS current swipe overlay and quote regressions; unchanged dependencies from ' + str(args.sdk), flush=True)
