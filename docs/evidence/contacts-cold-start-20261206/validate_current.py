from pathlib import Path
import json, os, subprocess, sys, time
ROOT = Path('/root/Nice')
TASK = Path('/tmp/nice-contacts-cold-20261206')
SDK = TASK / 'sdk-final'
WORK = TASK / 'current-cold'
env = dict(os.environ, JAVA_HOME='/usr/lib/jvm/java-17-openjdk-arm64', GIT_PAGER='cat', PAGER='cat')
env['PATH'] = env['JAVA_HOME'] + '/bin:' + env['PATH']
rows = []
def run(name, command, limit=240):
    start = time.monotonic()
    with (TASK / (name + '.log')).open('w') as log:
        try:
            rc = subprocess.run(command, cwd=ROOT, env=env, stdout=log, stderr=subprocess.STDOUT, timeout=limit).returncode
        except subprocess.TimeoutExpired:
            rc = 124
    (TASK / (name + '.rc')).write_text(str(rc) + '\n')
    rows.append(dict(name=name, command=command, returncode=rc, seconds=round(time.monotonic()-start, 2)))
    (TASK / 'current-results.json').write_text(json.dumps(rows, ensure_ascii=False, indent=2) + '\n')
    print(name, rc, flush=True)
    return rc
meta = json.loads((SDK / 'validation.json').read_text())
assert meta['result'] == 'PASS' and not meta['changed_inputs']
if run('cold-final', ['python3', 'scripts/check_home_cold_start.py', '--sdk-classes', str(SDK), '--work', str(WORK), '--case', 'all']):
    raise SystemExit(1)
cp = ':'.join(map(str, [WORK/'platform', WORK/'tests', WORK/'native', Path(meta['classes_dir']), Path('/tmp/join-json-20240303.jar'), *meta['dependencies']]))
helper = ROOT/'scripts/fixtures/immersive'
drivers = ['ImmersiveBackgroundResumeChecks', 'ImmersiveFirstChatChecks', 'FloatingImmersiveBackgroundHandoffChecks', 'FloatingUnderlayPaddingChecks', 'ViewGroupTouchSharingChecks']
if run('related-compile', ['javac', '--release', '17', '-cp', cp, '-d', str(WORK/'tests'), *[str(helper/(name+'.java')) for name in drivers]]):
    raise SystemExit(1)
for name in ['HomeExtensionChecks', 'ImmersiveRuntimeRegressionChecks', *drivers]:
    run('related-'+name, ['java', '-ea', '-Djava.awt.headless=true', '-Dnice.install.source='+str(ROOT/'scripts/check_custom_balance.py'), '-Dnice.install.files='+str(WORK/('files-'+name)), '-cp', cp, 'com.nice.mm.runtime.'+name], 180)
for name, command, limit in [
    ('entry-final', ['python3', 'scripts/check_entry_visibility.py'], 180),
    ('entry-sharing', ['python3', 'scripts/check_entry_lifecycle_sharing.py', '--sdk', meta['classes_dir'], '--work', str(TASK/'entry-sharing')], 240),
    ('home-side-static', ['python3', 'scripts/check_home_side.py'], 60),
    ('homebar', ['python3', 'scripts/check_home_bar_runtime.py', '--sdk', meta['classes_dir'], '--work', str(TASK/'homebar'), '--suite', 'all'], 360),
    ('host-status', ['python3', 'scripts/check_host_runtime_status.py'], 180),
    ('project-jdk17', ['python3', 'scripts/check_project.py'], 360),
]:
    run(name, command, limit)
# Read current declarations, not the older budget text. Compiled core identity is rechecked below.
source = TASK/'BudgetSnapshot.java'
text = Path('/tmp/nice-home-cold-start-20261206/BudgetSnapshot.java').read_text()
text = text.replace('System.out.println("home="', 'System.out.println("hidden=" + plan.budget(MeEntryVisibilitySettings.ID));\n        System.out.println("home="', 1)
source.write_text(text)
(TASK/'budget-current').mkdir(exist_ok=True)
if run('budget-compile', ['javac','--release','17','-cp',meta['classes_dir'],'-d',str(TASK/'budget-current'),str(source)],60) == 0:
    run('budget', ['java','-cp',str(TASK/'budget-current')+':'+meta['classes_dir'],'BudgetSnapshot'],60)
sys.path.insert(0,str(ROOT/'scripts'))
from sdk_validation import load_sdk
load_sdk(SDK)
print('FINISHED',len(rows),'groups;',sum(row['returncode'] != 0 for row in rows),'failures',flush=True)
raise SystemExit(1 if any(row['returncode'] for row in rows) else 0)
