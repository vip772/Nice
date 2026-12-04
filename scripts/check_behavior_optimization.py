#!/usr/bin/env python3
"""Compare unchanged Git baseline with the current worktree, without Gradle/APK.
JDK17 is the CI reference. The suite validates core contracts, not ART performance.
"""
import argparse
import io
import json
from pathlib import Path
import subprocess
import tarfile
import tempfile

ROOT = Path(__file__).resolve().parents[1]
BASELINE = '313773dae2406cab668c958d5a5ff7d3dc2def91'


def run(args, **kwargs):
    return subprocess.run(list(map(str, args)), cwd=ROOT, check=True, timeout=120, **kwargs)


def verify_keep_rules(revision):
    path = 'app/proguard-rules.pro'
    old = subprocess.check_output(['git', 'show', f'{revision}:{path}'], cwd=ROOT, text=True)
    new = (ROOT / path).read_text()
    def rules(text):
        return {line.strip() for line in text.splitlines() if line.strip() and not line.lstrip().startswith('#')}
    previous, current = rules(old), rules(new)
    removed = previous - current
    assert len(removed) == 9 and not current - previous
    assert '-keep class com.nice.mm.runtime.plugin.** { *; }' in current
    assert all(line.startswith('-keep class com.nice.mm.runtime.plugin.Plugin') and
               line.endswith(' { public *; }') for line in removed)
    # Every removed class/member set is a subset of the remaining unconditional keep.
    # This does NOT claim the release R8 output, dynamic execution or APK size was tested.
    return sorted(removed)


def check(out, baseline):
    fixture = ROOT / 'core/src/test/java/com/nice/mm/core/BehaviorOptimizationChecks.java'
    revision = subprocess.check_output(['git', 'rev-parse', '--verify', baseline + '^{commit}'], cwd=ROOT, text=True).strip()
    removed = verify_keep_rules(revision)
    with tempfile.TemporaryDirectory(prefix='nice-behavior-optimization-') as temp:
        work = Path(temp)
        archive = subprocess.check_output(['git', 'archive', revision, 'core/src/main/java'], cwd=ROOT)
        old_root = work / 'before'
        with tarfile.open(fileobj=io.BytesIO(archive)) as source:
            source.extractall(old_root, filter='data')
        bytecode = {}
        for label, root in [('before', old_root), ('after', ROOT)]:
            target = work / (label + '-classes')
            target.mkdir()
            production = sorted((root / 'core/src/main/java').rglob('*.java'))
            run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', target, *production, fixture])
            with (out / (label + '.log')).open('w') as log:
                run(['java', '-Xmx256m', '-cp', target, 'com.nice.mm.core.BehaviorOptimizationChecks', out / (label + '.config')], stdout=log, stderr=subprocess.STDOUT)
            bytecode[label] = subprocess.check_output(['javap', '-c', '-p', '-classpath', str(target),
                'com.nice.mm.core.lifecycle.SharedHooks$Point', 'com.nice.mm.core.config.ConfigSchema',
                'com.nice.mm.core.feature.FeatureCatalog', 'com.nice.mm.core.feature.FeatureRegistry'], text=True)
            (out / (label + '.javap.txt')).write_text(bytecode[label])
        assert (out / 'before.log').read_bytes() == (out / 'after.log').read_bytes(), 'Behavior transcript changed'
        assert (out / 'before.config').read_bytes() == (out / 'after.config').read_bytes(), 'Encoded defaults changed'
        def point(code):
            return code.split('public final class com.nice.mm.core.config.ConfigSchema')[0]
        assert 'java/util/List.iterator' in point(bytecode['before'])
        assert 'java/util/List.iterator' not in point(bytecode['after'])
        assert 'java/util/Collection.containsAll' in bytecode['before']
        assert 'java/util/Collection.containsAll' not in bytecode['after']
        assert 'java/util/Collection.contains:' in bytecode['before']
        assert 'java/util/Collection.contains:' not in bytecode['after']
    report = {'baseline': revision, 'after': 'current worktree', 'transcript_equal': True,
              'encoded_configuration_equal': True, 'checks': (out / 'after.log').read_text().splitlines(),
              'removed_keep_rules': removed, 'proof': 'unconditional plugin.** all-members keep covers all nine removed rules',
              'bytecode': 'no List.iterator dispatch call; no values Collection.contains/containsAll call',
              'boundary': 'JDK core behavior + static keep-set equivalence; no release R8, ART, APK size or runtime performance acceptance'}
    (out / 'result.json').write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
    print(report['checks'][-1])
    print('PASS old/current transcripts + binary configuration equal; keep-set and JVM bytecode checks')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--baseline', default=BASELINE)
    parser.add_argument('--out', type=Path, required=True)
    args = parser.parse_args()
    args.out = args.out.resolve()
    args.out.mkdir(parents=True, exist_ok=True)
    check(args.out, args.baseline)
