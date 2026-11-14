"""Accepted/current parser equivalence and real BeanShell diagnostic-cost behavior. No APK/device."""
from pathlib import Path
import subprocess
import tempfile
import tarfile
import io

root = Path(__file__).resolve().parents[1]
baseline = 'ddbe1ddbb4bde2d86d6307fe0569bb9022605164'
libs = Path('/tmp/pl-kotlin-libs')
fixtures = root / 'scripts/fixtures/source-review'
packet = Path('runtime/src/main/java/com/nice/mm/runtime/host/payment/RedPacketParser.java')
transfer = Path('runtime/src/main/java/com/nice/mm/runtime/features/transfer/TransferMessageParser.kt')

def accepted(path):
    return subprocess.check_output(['git', 'show', f'{baseline}:{path}'], cwd=root, text=True)

def run(command):
    subprocess.run(list(map(str, command)), cwd=root, check=True, timeout=120)

with tempfile.TemporaryDirectory(prefix='nice-source-review-') as temporary:
    work = Path(temporary)
    stub = work / 'TextUtils.java'
    stub.write_text('package android.text; public final class TextUtils {'
                    ' public static boolean isEmpty(CharSequence value) {return value==null||value.length()==0;}}')
    old_packet = work / 'baseline/RedPacketParser.java'
    old_packet.parent.mkdir()
    old_packet.write_text(accepted(packet).replace('package com.nice.mm.runtime.host.payment;',
                                                 'package com.nice.mm.review.baseline.payment;', 1))
    old_transfer = work / 'baseline/TransferMessageParser.kt'
    old_transfer.write_text(accepted(transfer).replace('package com.nice.mm.runtime.features.transfer',
                                                     'package com.nice.mm.review.baseline.transfer', 1))
    run(['javac', '--release', '17', '-d', work, stub, root / packet, old_packet])
    cp = str(work) + ':' + str(libs / 'kotlin-stdlib-2.4.0.jar')
    run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
         'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
         '-classpath', cp, '-d', work, root / transfer, old_transfer, fixtures / 'ParserEquivalenceChecks.kt'])
    run(['java', '-Xmx256m', '-cp', cp, 'com.nice.mm.review.ParserEquivalenceChecksKt'])
    engine = list((root / 'script-engine/src/main/java').rglob('*.java'))
    engine += [fixtures / 'ReflectBehaviorChecks.java']
    current = work / 'current-engine'
    current.mkdir()
    run(['javac', '--release', '17', '-d', current, *engine])
    run(['java', '-Xmx128m', '-cp', current, 'bsh.ReflectBehaviorChecks'])
    previous = work / 'baseline-engine'
    previous.mkdir()
    archive = subprocess.check_output(['git', 'archive', baseline, 'script-engine/src/main/java'], cwd=root)
    with tarfile.open(fileobj=io.BytesIO(archive)) as source_archive:
        source_archive.extractall(work / 'accepted-source', filter='data')
    engine = list((work / 'accepted-source/script-engine/src/main/java').rglob('*.java'))
    engine += [fixtures / 'ReflectBehaviorChecks.java']
    run(['javac', '--release', '17', '-d', previous, *engine])
    run(['java', '-Xmx128m', '-cp', previous, 'bsh.ReflectBehaviorChecks', 'baseline'])
print('PASS accepted/current behavior comparisons; no Android Hook or performance acceptance')
