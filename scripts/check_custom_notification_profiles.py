"""Run all notification owner suites on isolated 3180 and 3220 ABI fixtures."""
import argparse
import json
from pathlib import Path
import subprocess

from avatar_runtime_fixtures import production_inputs
from check_custom_notification import ROOT, hashes, SUITES
from check_round_avatar import targeted_inputs
from custom_notification_fixtures import profile_sources


def inputs():
    java, kotlin, checks = targeted_inputs()
    runtime = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
    for folder in ('features/customnotification', 'host/customnotification'):
        java.extend((runtime / folder).glob('*.java'))
    java.extend(runtime / name for name in ('host/HostEnvironment.java', 'host/HostDomains.java',
                'host/payment/PaymentNetwork.java', 'host/payment/PaymentTextSender.java',
                'host/payment/PaymentXmlSender.java', 'platform/MessageStorage.java', 'platform/HostRecoverySignals.java'))
    kotlin.extend(runtime / 'host/quickread' / name for name in ('QuickReadOperation.kt', 'NotificationReadAccess.kt'))
    checks.extend((ROOT / 'scripts/fixtures/custom-notification').rglob('*.java'))
    checks.extend(ROOT / 'scripts' / name for name in ('check_custom_notification_profiles.py',
                  'check_custom_notification.py', 'custom_notification_fixtures.py'))
    return java, kotlin, checks


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path, required=True)
    parser.add_argument('--sdk', type=Path, required=True, help='Retained SDK dependency build directory')
    parser.add_argument('--candidate', action='store_true', help='Test unpublished CUSTOM_NOTIFICATION on 3220 only')
    args = parser.parse_args()
    root = args.work.resolve()
    root.mkdir(parents=True, exist_ok=False)
    meta = json.loads((args.sdk / 'validation.json').read_text())
    assert meta['result'] == 'PASS' and not meta['compiler_result']['returncode'] and not meta['changed_inputs']
    baseline = Path(meta['classes_dir'])
    current = root / 'current'
    current.mkdir()
    java, kotlin, checks = inputs()
    before = hashes([*java, *kotlin, *checks], ROOT)
    ns = production_inputs()
    cp = ':'.join(map(str, [current, baseline, *meta['dependencies']]))
    libs = ':'.join(map(str, ns['libs'].glob('*.jar')))
    subprocess.run(['java', '-Xmx384m', '-cp', libs, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-Xfriend-paths=' + str(baseline),
                    '-classpath', cp, '-d', current, *kotlin, *java], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', current, *java], check=True)
    print(f'PASS targeted SDK/API102 {len(java)} Java + {len(kotlin)} Kotlin, retained dependencies {baseline}', flush=True)
    for profile in ('V8078_3180', 'V8080_3220'):
        modern = profile == 'V8080_3220'
        out = root / profile
        paths = []
        for name, text in profile_sources(ns['fixtures'], modern).items():
            path = out / 'src' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            paths.append(path)
        fixture_cp = ':'.join((str(out), '/tmp/join-json-20240303.jar', cp))
        subprocess.run(['javac', '--release', '17', '-cp', fixture_cp, '-d', out, *paths], check=True)
        subprocess.run(['java', '-ea', '-Dnice.profile=' + profile,
                        '-Dnice.candidate=' + str(modern and args.candidate).lower(),
                        '-Dnice.install.files=' + str(out / 'files'), '-Dnice.install.source=' + __file__,
                        '-cp', fixture_cp, 'com.nice.mm.runtime.CustomNotificationChecks'], check=True, timeout=300)
    assert before == hashes([p for group in inputs() for p in group], ROOT), 'Target sources changed during regression'
    print(f'PASS both profiles, {len(SUITES)} suites each, stable target inputs. Android, host, directory and API102 are JVM doubles.')


if __name__ == '__main__':
    main()
