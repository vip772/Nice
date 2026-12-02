"""Execute the production nickname-row ledger and badge drawing against minimal Android doubles."""
from pathlib import Path
import os
import subprocess
import tempfile


root = Path(__file__).resolve().parents[1]
libs = Path(os.environ.get('NICE_KOTLIN_LIBS', '/tmp/pl-kotlin-libs'))
stdlib = libs / 'kotlin-stdlib-2.4.0.jar'
core_sources = sorted((root / 'core/src/main/java').rglob('*.java'))
production_dir = root / 'runtime/src/main/java/com/nice/mm/runtime/host/membertitle'
production = [production_dir / name for name in ('MemberTitleRows.kt', 'MemberTitleBadgeSpan.kt')]
production.append(production_dir.parent / 'chatname/ChatNameSurface.kt')
fixtures = sorted((root / 'scripts/fixtures/membertitle/rows').glob('*.kt'))

with tempfile.TemporaryDirectory(prefix='nice-member-title-rows-') as work:
    subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-d', work,
                    *map(str, core_sources)], check=True, timeout=120)
    classpath = os.pathsep.join((work, str(stdlib)))
    compiler = os.pathsep.join(map(str, (stdlib, *(libs / name for name in (
        'kotlin-compiler-embeddable-2.4.0.jar', 'kotlin-build-tools-api-2.4.0.jar',
        'kotlin-script-runtime-2.4.0.jar', 'kotlin-daemon-embeddable-2.4.0.jar',
        'kotlin-reflect-1.6.10.jar', 'kotlinx-coroutines-core-jvm-1.8.0.jar', 'annotations-23.0.0.jar',
    )))))
    subprocess.run(['java', '-Xmx384m', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-nowarn', '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-classpath', classpath,
                    '-d', work, *map(str, production + fixtures)], check=True, timeout=120)
    subprocess.run(['java', '-cp', classpath, 'com.nice.mm.runtime.host.membertitle.MemberTitleRowsChecksKt'],
                   check=True, timeout=30)
