"""Read-only final worktree/evidence verification. No build, git staging, remote or device actions."""
from pathlib import Path
import hashlib
import json
import re
import subprocess

ROOT = Path('/root/Nice')
E = ROOT / 'docs/evidence/round-avatar'
def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()
def git(*args):
    return subprocess.check_output(['git', '-C', str(ROOT), *args]).decode()

def main():
    assert git('branch', '--show-current').strip() == 'dev'
    head = git('rev-parse', 'HEAD').strip()
    assert head == '9430470f9de4a3c8a4ae6a79c9ad7ff95263e08d'
    assert git('diff', '--cached', '--name-only') == '', 'Unexpected staged files'
    subprocess.run(['git', '-C', str(ROOT), 'diff', '--check'], check=True)
    before = json.loads((E / 'ui-inputs-before-final.json').read_text())
    ui = json.loads((E / 'ui-verification-final.json').read_text())
    assert ui['exitCode'] == 0 and ui['changedInputs'] == []
    assert ui['dependenciesVerified'] == 81 and all(ui['metadataMatch'].values())
    current_paths = [p for module in ('app', 'core', 'runtime', 'script-engine')
                     for p in (ROOT / module / 'src').rglob('*')
                     if p.is_file() and p.suffix in ('.java', '.kt')]
    current_paths += [p for p in (ROOT / 'scripts').rglob('*')
                      if p.is_file() and p.suffix in ('.py', '.java', '.kt')]
    current_paths += [ROOT / p for p in ('build.gradle.kts', 'settings.gradle.kts', 'app/build.gradle.kts',
                      'core/build.gradle.kts', 'runtime/build.gradle.kts', 'script-engine/build.gradle.kts',
                      'gradle.properties', 'docs/evidence/round-avatar/check_ui_sdk.py')]
    now = {str(p.relative_to(ROOT)): sha(p) for p in sorted(set(current_paths))}
    assert now == before, 'Current production/check/build input set differs from final full SDK/Compose check'
    compiled = json.loads((E / 'delivery-sdk-inputs.json').read_text())
    for path, digest in compiled.items():
        assert sha(ROOT / path) == digest, path
    rounds = json.loads((E / 'delivery-round-result.json').read_text())
    for group in ('productionInputs', 'checkInputs'):
        for path, digest in rounds[group].items():
            assert sha(ROOT / path) == digest, path
    successes = ('project-final', 'runtime-final', 'runtime-delivery', 'ui-sdk-final', 'shared-consumers-final',
                 'sns-final-second', 'pinned-final', 'home-final', 'framework-hooks', 'restore', 'floating', 'homebar')
    results = {}
    for name in successes:
        assert (E / (name + '.rc')).read_text().strip() == '0', name
        results[name] = {'returnCode': 0, 'logSha256': sha(E / (name + '.log'))}
    for name in ('shared-consumers', 'sns-final'):
        assert (E / (name + '.rc')).read_text().strip() == '1', 'Historical failure missing: ' + name
    b = json.loads((E / 'baseline.json').read_text())
    source = Path('/root/pl/app/src/main/java/t/mma/hooks/items/roundavatar')
    assert {p.name: sha(p) for p in source.glob('*.kt')} == b['source_hashes']
    source_status = subprocess.check_output(['git', '-C', '/root/pl', 'status', '--porcelain']).decode()
    assert not source_status, 'Source repo changed'
    # Review local links added by this task, not unrelated historical repository documents.
    for relative in ('docs/ROUND_AVATAR.md', 'docs/evidence/round-avatar/REVIEW.md', 'docs/evidence/round-avatar/DELIVERY.md'):
        path = ROOT / relative
        for target in re.findall(r'\]\(([^)]+)\)', path.read_text()):
            if not target.startswith(('https:', 'http:', '#')):
                assert (path.parent / target.split('#', 1)[0]).is_file(), (path, target)
    # Changed and untracked files are both part of the delivered worktree. Generated manifest excluded from its own hash.
    tracked = git('diff', '--name-only', '-z').split('\0')
    untracked = git('ls-files', '--others', '--exclude-standard', '-z').split('\0')
    excluded = {'docs/evidence/round-avatar/final-verification.json', 'docs/evidence/round-avatar/final-worktree-files.json'}
    delivered = {name: sha(ROOT / name) for name in sorted(set(filter(None, tracked + untracked))) if name not in excluded}
    (E / 'final-worktree-files.json').write_text(json.dumps(delivered, indent=2, ensure_ascii=False) + '\n')
    result = {'head': head, 'branch': 'dev', 'localOriginDev': git('rev-parse', 'origin/dev').strip(),
              'remoteFetchDuringFinalCheck': False, 'stagedFiles': [], 'diffCheck': 0, 'finalInputCount': len(now),
              'finalInputDrift': [], 'deliveryFileCountExcludingSelfManifests': len(delivered),
              'sourceWorktree': source_status, 'successfulLogs': results,
              'historicalFailuresPreserved': ['shared-consumers.rc=1', 'sns-final.rc=1'],
              'version': '1.0.128 (137), unchanged during local-only task',
              'status': '4/4 source/local delivery; device and Android/R8 acceptance pending',
              'gitActions': 'No staging, commit or push', 'limits': 'No Gradle/APK/R8/ART/device/CI or measured RAM/performance evidence'}
    (E / 'final-verification.json').write_text(json.dumps(result, indent=2, ensure_ascii=False) + '\n')
    print('PASS final worktree:', len(now), 'production/check/build inputs unchanged,', len(delivered),
          'delivery files inventoried,', len(successes), 'success logs checked; index empty; no staging/commit/push')

if __name__ == '__main__':
    main()
