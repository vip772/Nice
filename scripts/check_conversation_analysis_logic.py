"""No external requests: production SSE/period and API probe with fake connections."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
libs = Path('/tmp/pl-kotlin-libs')
stdlib = next(libs.glob('kotlin-stdlib-[0-9]*.jar'))
json = Path('/tmp/join-json-20240303.jar')
base = root / 'runtime/src/main/java/com/nice/mm/runtime/host/conversationanalysis'
sources = [base / name for name in ('ConversationAnalysisPeriod.kt', 'ConversationAnalysisStream.kt', 'ConversationAnalysisText.kt')]
sources += [root / 'app/src/main/java/com/nice/mm/ui/AnalysisApiProbe.kt',
            root / 'scripts/fixtures/conversationanalysis/AnalysisLogicChecks.kt',
            root / 'scripts/fixtures/conversationanalysis/AnalysisApiProbeChecks.kt']
with tempfile.TemporaryDirectory(prefix='nice-analysis-logic-') as directory:
    output = Path(directory) / 'checks.jar'
    cp = f'{stdlib}:{json}'
    subprocess.run(['java', '-Xmx256m', '-cp', ':'.join(str(p) for p in libs.glob('*.jar')),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', str(output), *map(str, sources)], check=True)
    for name in ('com.nice.mm.runtime.host.conversationanalysis.AnalysisLogicChecksKt', 'com.nice.mm.ui.AnalysisApiProbeChecksKt'):
        subprocess.run(['java', '-cp', f'{output}:{cp}', name], check=True, timeout=35)
