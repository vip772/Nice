"""Run production contact snapshot/controller JVM checks; no Gradle or Android stubs."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
libs = Path('/tmp/pl-kotlin-libs')
with tempfile.TemporaryDirectory(prefix='nice-contact-checks-') as tmp:
    output = Path(tmp)
    protocol = root / 'runtime/src/main/java/com/nice/mm/runtime/config/ContactDirectoryProtocol.java'
    subprocess.run(['javac', '--release', '17', '-d', tmp, str(protocol)], check=True)
    source = root / 'app/src/main/java/com/nice/mm/contacts'
    sources = [source / name for name in ('PaymentContact.kt', 'ContactSnapshotStore.kt', 'ContactDirectory.kt')]
    sources.append(root / 'app/src/test/java/com/nice/mm/contacts/ContactDirectoryChecks.kt')
    stdlib = libs / 'kotlin-stdlib-2.4.0.jar'
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, sorted(libs.glob('*.jar')))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', f'{output}:{stdlib}', '-d', tmp,
                    *map(str, sources)], check=True)
    subprocess.run(['java', '-Xmx256m', '-cp', f'{output}:{stdlib}',
                    'com.nice.mm.contacts.ContactDirectoryChecksKt'], check=True, timeout=30)
