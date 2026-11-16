"""Execute real SettingsModel operation/clear/reload bodies with deterministic dependency doubles.
No Compose pixel claim: production method bodies are extracted unchanged, queues/provider are fixtures.
"""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = (root / 'app/src/main/java/com/nice/mm/SettingsModel.kt').read_text()
operate = source[source.index('    private fun operate('):source.index('    fun connectionFailed()')]
reload = source[source.index('    private fun drainReload()'):source.index('    fun savePaymentSettings(')]
clear = source[source.index('    fun clearLogs()'):source.index('    fun exportLogs(')]
fixture = (root / 'scripts/fixtures/settings/LogClearModelChecks.kt').read_text()
fixture = 'import com.nice.mm.core.feature.ScriptPluginSettings\n' + fixture.replace('/* PRODUCTION_METHODS */', operate + reload + clear)
with tempfile.TemporaryDirectory(prefix='nice-log-clear-') as temporary:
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
    subprocess.run(['java', '-cp', str(work) + ':' + str(stdlib), 'LogClearModelChecksKt'], check=True)
print('PASS extracted production model timing; queued provider/platform bodies are explicit doubles, UI/device flash remains acceptance')
