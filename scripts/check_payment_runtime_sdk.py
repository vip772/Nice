"""Compile existing runtime and payment platform adapters with official API102; no Gradle/APK.
Host-dependent payment business remains a separate, not-yet-adapted source set.
"""
from pathlib import Path
import subprocess,tempfile
root=Path(__file__).resolve().parents[1]
cache=Path('/root/.gradle/caches')
def one(pattern):
    found=list(cache.glob(pattern))
    if not found: raise RuntimeError('Missing cached SDK dependency: '+pattern)
    return found[0]
classpath=':'.join(map(str,[Path('/usr/lib/android-sdk/platforms/android-36/android.jar'),Path('/tmp/nice-stage2/api102.jar'),one('modules-2/files-2.1/com.linkedin.dexmaker/dexmaker/2.28.3/*/*.jar'),one('9.7.0/transforms/*/transformed/dexkit-2.0.1/jars/classes.jar'),Path('/tmp/pl-kotlin-libs/kotlin-stdlib-2.4.0.jar')]))
sources=list((root/'core/src/main/java').rglob('*.java'))
sources += [p for p in (root/'runtime/src/main/java').rglob('*.java') if '/features/redpacket/' not in str(p)]
tests = list((root/'runtime/src/test/java').rglob('*.java'))
with tempfile.TemporaryDirectory(prefix='nice-payment-runtime-sdk-') as tmp:
    production = Path(tmp) / 'production'
    checks = Path(tmp) / 'checks'
    production.mkdir()
    checks.mkdir()
    # Compile production only against official platform types. JVM substitutes must
    # never shadow Android classes during this type check.
    subprocess.run(['javac','--release','17','-cp',classpath,'-d',str(production),*map(str,sources)],check=True)
    subprocess.run(['javac','--release','17','-cp',str(production)+':'+classpath,'-d',str(checks),*map(str,tests)],check=True)
    subprocess.run(['java','-cp',str(checks)+':'+str(production)+':'+classpath,'com.nice.mm.runtime.RuntimeHookChecks'],check=True)
print('PASS: RuntimeServices and payment platform/config adapters SDK/API102 compile plus production runtime hook regression; unfinished host-dependent payment business excluded')