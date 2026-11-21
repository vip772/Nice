"""Run the production member title config protocol and codec with a typed JVM Bundle fixture."""
from pathlib import Path
import subprocess
import tempfile


root = Path(__file__).resolve().parents[1]
core_sources = sorted((root / 'core/src/main/java').rglob('*.java'))
protocol = root / 'runtime/src/main/java/com/nice/mm/runtime/config/MemberTitleConfigProtocol.java'
fixtures = root / 'scripts/fixtures/membertitle'

with tempfile.TemporaryDirectory(prefix='nice-member-title-protocol-') as work:
    subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-d', work,
                    *map(str, core_sources), str(protocol), str(fixtures / 'android/os/Bundle.java'),
                    str(fixtures / 'MemberTitleProtocolChecks.java')], check=True, timeout=120)
    subprocess.run(['java', '-cp', work, 'com.nice.mm.runtime.config.MemberTitleProtocolChecks'],
                   check=True, timeout=30)
