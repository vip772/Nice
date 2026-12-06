"""Run unchanged SettingsModel operation/reload/log methods with queued dependency doubles.
The LogPage check is static wiring only, not Compose rendering or a device test.
"""
import argparse
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--production-revision', help='use SettingsModel and UI sources at this Git revision')
options = parser.parse_args()


def production(relative):
    if options.production_revision:
        return subprocess.check_output(['git', 'show', f'{options.production_revision}:{relative}'], cwd=root, text=True)
    return (root / relative).read_text()


def section(source, start, end):
    first = source.index(start)
    return source[first:source.index(end, first)]


app = 'app/src/main/java/com/nice/mm/'
source = production(app + 'SettingsModel.kt')
operate = section(source, '    private fun readDiagnostics()' if '    private fun readDiagnostics()' in source else '    private fun operate(', '    fun connectionFailed()')
reload = section(source, '    private fun drainReload()', '    fun savePaymentSettings(')
logs = section(source, '    fun updateLoggingEnabled(', '    fun restore(')
fixture = (root / 'scripts/fixtures/settings/LogClearModelChecks.kt').read_text()
fixture = fixture.replace('/* PRODUCTION_METHODS */', operate + reload + logs)

with tempfile.TemporaryDirectory(prefix='nice-log-model-') as temporary:
    work = Path(temporary)
    core = list((root / 'core/src/main/java').rglob('*.java'))
    subprocess.run(['javac', '--release', '17', '-d', str(work), *map(str, core)], check=True)
    path = work / 'LogClearModelChecks.kt'
    path.write_text(fixture)
    libs = Path('/tmp/pl-kotlin-libs')
    stdlib = libs / 'kotlin-stdlib-2.4.0.jar'
    subprocess.run(['java', '-Xmx256m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', str(work) + ':' + str(stdlib),
                    '-d', str(work), str(path)], check=True)
    result = subprocess.run(['java', '-cp', str(work) + ':' + str(stdlib), 'LogClearModelChecksKt'])

logs_page = production(app + 'ui/LogPage.kt')
ui_checks = {
    'log page displays operation feedback': 'Text(model.message' in logs_page,
    'log page marks unavailable diagnostics': 'if (model.diagnosticsUnavailable)' in logs_page,
}
for test, passed in ui_checks.items():
    print(f'{"PASS" if passed else "FAIL"} static UI: {test}')
if result.returncode or not all(ui_checks.values()):
    raise SystemExit(1)
print('PASS unchanged operation/reload/log methods and static LogPage wiring; worker/provider/streams are explicit doubles, no device or rendering claim')
