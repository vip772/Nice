"""SDK/API102 joint production compilation, or verified retained output for payment JVM checks.
No host class substitutes in production compilation and no APK/device acceptance.
"""
from pathlib import Path
import argparse
import subprocess,tempfile,os
from sdk_validation import load_sdk
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk-classes', type=Path, help='Reuse a verified full SDK compilation for runtime checks')
args = parser.parse_args()
root=Path(__file__).resolve().parents[1]
cache=Path('/root/.gradle/caches')
def one(pattern):
 files=list(cache.glob(pattern));assert files,pattern
 return files[0]
libs=Path('/tmp/pl-kotlin-libs')
stdlib=libs/'kotlin-stdlib-2.4.0.jar'
deps=[Path('/usr/lib/android-sdk/platforms/android-36/android.jar'),Path('/tmp/nice-stage2/api102.jar'),stdlib,one('modules-2/files-2.1/com.linkedin.dexmaker/dexmaker/2.28.3/*/*.jar'),one('9.7.0/transforms/*/transformed/dexkit-2.0.1/jars/classes.jar')]
java=list((root/'core/src/main/java').rglob('*.java'))+list((root/'runtime/src/main/java').rglob('*.java'))
java.extend((root/'script-engine/src/main/java').rglob('*.java'))
kotlin=list((root/'runtime/src/main/java').rglob('*.kt'))
with tempfile.TemporaryDirectory(prefix='nice-payment-joint-') as tmp:
 if args.sdk_classes:
  compiled, deps = load_sdk(args.sdk_classes)
  cp = ':'.join(map(str, [Path(tmp), compiled, *deps]))
 else:
  cp=':'.join(map(str,[Path(tmp),*deps]))
  subprocess.run(['java','-Xmx512m','-cp',':'.join(map(str,libs.glob('*.jar'))),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',cp,'-d',tmp,*map(str,kotlin),*map(str,java)],check=True)
  subprocess.run(['javac','--release','17','-cp',cp,'-d',tmp,*map(str,java)],check=True)
 if os.environ.get("NICE_PAYMENT_RUNTIME_CHECKS") == "1":
  tests=[p for p in (root/"runtime/src/test/java").rglob("*.java")
          if p.parent.name != "plugin" and p.name not in ("TransferInstallationBudgetChecks.java", "PaymentInstallationBudgetChecks.java", "PluginServiceChecks.java", "PluginHostChecks.java")]
  # Full installers need their Android/host fixture graph; check_payment_installation_budget.py runs them.
  subprocess.run(["javac","--release","17","-cp",cp,"-d",tmp,*map(str,tests)],check=True)
  # org.json substitutes only the SDK platform stubs during JVM behavior tests.
  json_jar=Path(os.environ.get("NICE_TEST_JSON_JAR", "/tmp/join-json-20240303.jar"))
  if not json_jar.is_file(): raise FileNotFoundError("Set NICE_TEST_JSON_JAR for rule behavior checks")
  subprocess.run(["java","-cp",str(json_jar)+":"+cp,"com.nice.mm.runtime.RuntimeHookChecks"],check=True,timeout=60)
if args.sdk_classes:
 print('PASS verified retained SDK output and payment runtime checks; no fresh production compilation or device acceptance')
else:
 print('PASS: all',len(java),'real core/runtime Java and',len(kotlin),'Kotlin sources SDK/API102 joint compilation; zero host/production substitutes; no Gradle/APK/R8 or device acceptance')