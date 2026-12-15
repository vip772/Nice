"""Current core/card sources on retained SDK dependencies; explicit 8078/8080 host/Android doubles."""
import argparse
import json
from pathlib import Path
import subprocess
from sns_card_fixtures import fixtures, ROOT

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk-classes', type=Path, required=True)
parser.add_argument('--work', type=Path, required=True)
args = parser.parse_args()
metadata = json.loads((args.sdk_classes / 'validation.json').read_text())
assert metadata['result'] == 'PASS' and metadata['compiler_result']['returncode'] == 0
baseline = Path(metadata['classes_dir'])
dependencies = [Path(p) for p in metadata['dependencies']]
work = args.work.resolve()
work.mkdir(parents=True, exist_ok=False)

for version in (8078, 8080):
    folder = work / str(version)
    platform, current, tests = folder / 'platform', folder / 'current', folder / 'tests'
    for directory in (platform, current, tests):
        directory.mkdir(parents=True)
    values = fixtures()
    driver = (ROOT / 'scripts/fixtures/sns_card/SnsCardChecks.java').read_text()
    if version == 8080:
        # This second JVM has only the new feed signatures; a stale old-profile lookup cannot pass.
        def renamed(text):
            for before, after in [('vv5', 'qw5'), ('lk4', 'el4'), ('jk4', 'cl4'), ('im.t6', 'lm.t6'),
                                  ('package im;', 'package lm;'), ('zs3.s1', 'yt3.r1'),
                                  ('package zs3; public final class s1', 'package yt3; public final class r1'),
                                  (' L7()', ' P7()'), (' m0()', ' j0()')]:
                text = text.replace(before, after)
            return text
        old_adapter = values['com/tencent/mm/plugin/sns/ui/improve/component/h2.java']
        for key in list(values):
            if key in ('vv5/s0.java', 'vv5/c.java', 'lk4/b.java', 'jk4/p.java', 'im/t6.java'):
                newkey = key.replace('vv5/', 'qw5/').replace('lk4/', 'el4/').replace('jk4/', 'cl4/').replace('im/', 'lm/')
                values[newkey] = renamed(values[key])
        values['lm/t6.java'] = 'package lm; public class t6 {public String field_userName;}'
        values['cl4/p.java'] = 'package cl4; public class p extends lm.t6 {public p(){} public p(String n){field_userName=n;}}'
        values['el4/b.java'] = 'package el4; public final class b implements qw5.c {public final cl4.p d;public b(String n){d=new cl4.p(n);}}'
        values['yt3/r1.java'] = 'package yt3; public final class r1 {}'
        for key in ('com/tencent/mm/view/recyclerview/WxRecyclerAdapter.java',
                    'com/tencent/mm/plugin/sns/ui/improve/component/ImproveMainUIC.java',
                    'com/tencent/mm/plugin/sns/ui/improve/component/y0.java'):
            values[key] = renamed(values[key])
        values['com/tencent/mm/plugin/sns/ui/improve/component/h2.java'] = '''package com.tencent.mm.plugin.sns.ui.improve.component;
public final class h2 extends com.tencent.mm.view.recyclerview.WxRecyclerAdapter {
 public h2(){} public h2(com.tencent.mm.plugin.mvvmlist.MvvmList unused){}
 public int commits;public void q(zs3.s1 unused){} public void n(yt3.r1 update){commits++;}}'''
        driver = renamed(driver).replace('"q", yt3.r1.class', '"n", yt3.r1.class')
        driver = driver.replace('registry.apply(values, 3180L)', 'registry.apply(values, environment())')
        driver = driver.replace('run.registry.apply(run.values, 3180L)', 'run.registry.apply(run.values, environment())')
        driver = driver.replace('private static void ui(Runnable action)', '''private static FeatureEnvironment environment() {
 return com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(com.nice.mm.core.host.HostProfile.V8080_3220);
 }
 private static void ui(Runnable action)''')
        # Shared observer/home suite uses legacy functions; the migrated card alone is exercised here.
        driver = driver.replace('cleanupDebtAndCapacity(); sharedObserversAndHomepage();', 'cleanupDebtAndCapacity();')
        driver = driver.replace('shared observer/home 20 rounds', 'new exact profile admission')
    paths = []
    for name, text in values.items():
        path = folder / 'src' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    cp = ':'.join(map(str, [tests, current, platform, baseline, Path('/tmp/join-json-20240303.jar'), *dependencies]))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(platform), *map(str, paths)], check=True, cwd=folder)
    production = list((ROOT / 'core/src/main/java').rglob('*.java'))
    production += list((ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/snscard').glob('*.java'))
    production += [ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java']
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(current), *map(str, production)], check=True, cwd=folder)
    generated = folder / 'SnsCardChecks.java'
    generated.write_text(driver)
    drivers = [ROOT / 'runtime/src/test/java/com/nice/mm/runtime/PaymentInstallationBudgetChecks.java',
               ROOT / 'runtime/src/test/java/com/nice/mm/runtime/TransferInstallationBudgetChecks.java', generated]
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(tests), *map(str, drivers)], check=True, cwd=folder)
    subprocess.run(['java', '-ea', '-cp', cp, 'com.nice.mm.runtime.SnsCardChecks'], check=True, timeout=120, cwd=folder)
    print(f'PASS {version} current core/card sources; retained SDK used as baseline dependencies only', flush=True)
