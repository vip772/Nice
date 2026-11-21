"""Compile and exercise real Monet color policy without Android or APK build."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
sources = list((root / 'core/src/main/java').rglob('*.java'))
sources += [root / 'runtime/src/main/java/com/nice/mm/runtime/host/monet/MonetColorPolicy.java',
            root / 'scripts/fixtures/monet_policy/MonetPolicyChecks.java']
with tempfile.TemporaryDirectory(prefix='nice-monet-policy-') as output:
    subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-d', output,
                    *map(str, sources)], check=True)
    subprocess.run(['java', '-ea', '-cp', output,
                    'com.nice.mm.runtime.host.monet.MonetPolicyChecks'], check=True)
