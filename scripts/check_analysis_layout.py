"""Exercise production analysis layouts with explicit Android doubles; no Gradle/APK/device claims.

--sdk-work reuses a completed actual SDK output. --production-revision overlays the
archived analysis implementation for a real old-production failure comparison.
"""
from pathlib import Path
import argparse
import ast
import io
import os
import subprocess
import tempfile
import zipfile
from analysis_layout_fixtures import extend
from custom_balance_fixtures import fixtures as balance_fixtures
from balance_coexistence_fixtures import extend as balance_extend
from profile_extension_fixtures import extend as profile_extend
from message_details_fixtures import extend as message_extend
from swipe_quote_fixtures import extend as swipe_extend
from forward_fixtures import extend as forward_extend

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_payment_installation_budget.py'
body = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    body.append(node)
ns = {'__file__': str(source)}
exec(compile(ast.Module(body=body, type_ignores=[]), str(source), 'exec'), ns)
base = ns['fixtures']
base.update(balance_fixtures())
fixtures = extend(forward_extend(swipe_extend(message_extend(profile_extend(balance_extend(base, root))))))
java, kotlin, libs, deps = (ns[key] for key in ('java', 'kotlin', 'libs', 'deps'))

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk-work', type=Path, help='completed full SDK work directory containing sdk/')
parser.add_argument('--production-revision', help='archive and compile actual analysis Kotlin from this commit')
parser.add_argument('--recipient-only', action='store_true')
options = parser.parse_args()


def compile_analysis(work, sdk, cp):
    override = work / 'production'
    override.mkdir()
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(override),
                    str(root / 'runtime/src/main/java/com/nice/mm/runtime/host/HostDirectory.java')], check=True)
    cp = str(override) + ':' + cp
    folder = Path('runtime/src/main/java/com/nice/mm/runtime/host/conversationanalysis')
    if options.production_revision:
        revision = subprocess.check_output(['git', 'rev-parse', '--verify', '--end-of-options', options.production_revision + '^{commit}'], cwd=root, text=True).strip()
        archive = subprocess.check_output(['git', 'archive', '--format=zip', revision, '--', str(folder)], cwd=root)
        snapshot = work / 'snapshot'
        with zipfile.ZipFile(io.BytesIO(archive)) as zipped:
            for entry in zipped.infolist():
                path = Path(entry.filename)
                if path.suffix != '.kt' or entry.is_dir():
                    continue
                if path.is_absolute() or '..' in path.parts:
                    raise ValueError(path)
                target = snapshot / path
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(zipped.read(entry))
        selected = list((snapshot / folder).glob('*.kt'))
        print('Analysis production sources: actual Git ' + revision, flush=True)
    else:
        selected = list((root / folder).glob('*.kt'))
        print('Analysis production sources: current working tree', flush=True)
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', str(override), *map(str, selected)], check=True)
    return override


def run(work):
    if options.sdk_work:
        sdk = options.sdk_work.resolve() / 'sdk'
        if not (sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file():
            raise FileNotFoundError('Completed actual production SDK output required: ' + str(sdk))
    else:
        sdk = work / 'sdk'
        sdk.mkdir()
        cp = ':'.join(map(str, [sdk, *deps]))
        subprocess.run(['java', '-Xmx640m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                        '-jvm-target', '17', '-classpath', cp, '-d', str(sdk), *map(str, kotlin), *map(str, java)], check=True)
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java)], check=True)
    sdk_cp = ':'.join(map(str, [sdk, *deps]))
    override = compile_analysis(work, sdk, sdk_cp)
    output = work / 'platform'
    output.mkdir()
    paths = []
    for name, text in fixtures.items():
        target = work / 'fixtures' / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text)
        paths.append(target)
    paths += [root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in ('PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java')]
    for folder in ('balance', 'message', 'forward', 'analysislayout'):
        paths += list((root / 'scripts/fixtures' / folder).glob('*.java'))
    paths += list((root / 'scripts/fixtures/forward/im').glob('*.java'))
    cp = ':'.join(map(str, [output, override, sdk, *deps]))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(output), *map(str, paths)], check=True)
    xmls = list(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    prefix = [*xmls, Path('/tmp/join-json-20240303.jar')]
    args = ['--recipient-only'] if options.recipient_only else []
    subprocess.run(['java', '-Dnice.install.source=' + str(root / 'scripts/check_custom_balance.py'),
                    '-Dnice.install.files=' + str(work / 'host-files'), '-cp', ':'.join(map(str, prefix)) + ':' + cp,
                    'com.nice.mm.runtime.AnalysisLayoutChecks', *args], check=True, timeout=60)


with tempfile.TemporaryDirectory(prefix='nice-analysis-layout-') as temporary:
    run(Path(temporary))
