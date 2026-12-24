"""Current production secure-message/registry/shared-chain JVM checks; explicit host doubles. No Gradle/APK/ART."""
from pathlib import Path
import argparse
import subprocess
from secure_message_fixtures import FIXTURES
from check_message_menu_grid import kotlin_environment
ROOT = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--work', type=Path, default=Path('/tmp/nice-secure-final/targeted'))
p.add_argument('--sdk-classes', type=Path, help='Also test production RuntimeServices using identity-checked full SDK output')
a = p.parse_args()
a.work.mkdir(parents=True, exist_ok=True)
classes = a.work / 'classes'
classes.mkdir(exist_ok=True)
libs, stdlib = kotlin_environment(Path('/tmp/pl-kotlin-libs'))
subprocess.run(['java', '-Xmx192m', '-cp', ':'.join(map(str,libs)),
 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
 '-classpath', ':'.join(map(str,stdlib)), '-d', str(classes),
 str(ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/message/WeChatMessageTypes.kt')], check=True, timeout=90)
sources = list((ROOT/'core/src/main/java').rglob('*.java'))
for name,text in FIXTURES.items():
 f = a.work/'fixtures'/name
 f.parent.mkdir(parents=True,exist_ok=True)
 f.write_text(text)
 sources.append(f)
rt = ROOT/'runtime/src/main/java/com/nice/mm/runtime'
sources += [rt/n for n in ['SharedChatBindings.java','SharedMessageSourceTargets.java','SharedForwardTargets.java',
 'host/securemessage/SecureMessageRuntime.java','features/securemessage/SecureMessageFeature.java',
 'host/versions/HostCapabilityManifest.java']]
sources += [ROOT/'scripts/fixtures/securemessage/SecureMessageChecks.java', ROOT/'scripts/fixtures/securemessage/SecureMessage3220Checks.java']
cp=':'.join(map(str,[classes,*stdlib]))
subprocess.run(['javac','-J-Xmx256m','--release','17','-cp',cp,'-d',str(classes),*map(str,sources)],check=True,timeout=180)
subprocess.run(['java','-Xmx192m','-cp',cp,'com.nice.mm.runtime.SecureMessageChecks'],check=True,timeout=90)
print('PASS targeted current production sources; native installation, Android, WeChat and transport are doubles, not device acceptance')

if a.sdk_classes:
 from sdk_validation import load_sdk
 sdk, deps = load_sdk(a.sdk_classes)
 service = a.work / 'services'
 service.mkdir(exist_ok=True)
 cp = ':'.join(map(str,[service,classes,sdk,*deps]))
 subprocess.run(['javac','--release','17','-cp',cp,'-d',str(service),str(ROOT/'scripts/fixtures/securemessage/SecureMessageServiceChecks.java')],check=True,timeout=90)
 subprocess.run(['java','-Xmx192m','-cp',cp,'com.nice.mm.runtime.SecureMessageServiceChecks'],check=True,timeout=90)
