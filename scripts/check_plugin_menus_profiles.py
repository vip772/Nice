"""Run both in-tree PL menu integration suites, one host generation per JVM."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import check_forward as forward
from check_pl_menu_message import run_menus
from game_emoji_fixtures import extend as game_extend
from quick_terminate_fixtures import extend, version8080

ROOT = Path(__file__).resolve().parents[1]
FIXTURES = ROOT/'scripts/fixtures'
RUNTIME = ROOT/'runtime/src/main/java/com/nice/mm/runtime'


def compile_current(sdk, work):
    meta = json.loads((sdk/'validation.json').read_text())
    if meta['result'] != 'PASS' or meta['compiler_result']['returncode'] or meta['changed_inputs']:
        raise ValueError('SDK dependency verification failed')
    java = list((ROOT/'core/src/main/java').rglob('*.java'))
    java += list(RUNTIME.glob('*.java')) + list((RUNTIME/'plugin').glob('*.java'))
    java += [RUNTIME/name for name in ('features/plugin/ScriptPluginFeature.java','host/HostDirectory.java',
             'host/versions/HostCapabilityManifest.java', 'platform/MessageStorage.java','host/terminate/QuickTerminateMenu.java',
             'host/payment/PaymentMessagePayload.java', 'host/HostLocators.java')]
    work.mkdir()
    cp = os.pathsep.join(map(str,[work,meta['classes_dir'],*meta['dependencies']]))
    subprocess.run(['javac','--release','17','-cp',cp,'-d',work,*java],check=True,timeout=150)
    print(f'PASS {len(java)} Java files rebuilt against SDK dependencies',flush=True)
    return cp


def run(work, cp, modern):
    work.mkdir()
    fixtures = extend(game_extend(forward.fixtures.copy()))
    types = {'wg':'zg','ug':'xg','tg':'wg','rg':'ug','hd':'kd','0x7f0a38f8':'0x7f0a3896',
             '0x7f0a6b08':'0x7f0a6ab5','V8078_3180':'V8080_3220'}
    pattern = re.compile(r'\b(' + '|'.join(types) + r')\b')
    if modern:
        fault_adapter = fixtures['com/tencent/mm/ui/rg.java']
        fixtures = version8080(fixtures)
        fixtures['com/tencent/mm/ui/ug.java'] = pattern.sub(lambda m: types[m[0]],fault_adapter)
        key = 'com/tencent/mm/ui/zg.java'
        fixtures[key] = fixtures[key].replace('public class zg extends com.tencent.mm.ui.tools.kd {',
                'public class zg extends com.tencent.mm.ui.tools.kd {public android.content.Context t;')
    fixtures['gp0/j1.java'] = fixtures['gp0/j1.java'].replace('public static Object v(Class<?> key)',
                                                          'public static lp0.a v(Class<?> key)')
    fixtures['lp0/a.java'] = 'package lp0;public interface a {}'
    fixtures['tn3/c4.java'] = 'package tn3;public interface c4 extends lp0.a {}'
    for name in ('QuickTerminateChecks.java','QuickSettingsChecks.java','PlPlusMenuChecks.java'):
        text = (FIXTURES/'terminate'/name).read_text()
        fixtures[name] = pattern.sub(lambda m: types[m[0]],text) if modern else text
    paths = []
    for name, text in fixtures.items():
        path = work/'src'/name
        path.parent.mkdir(parents=True,exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths.extend(ROOT/'runtime/src/test/java/com/nice/mm/runtime'/name for name in (
                 'PaymentInstallationBudgetChecks.java','TransferInstallationBudgetChecks.java'))
    for folder in ('balance','message','forward','forward/im','gameemoji'):
        paths.extend(p for p in (FIXTURES/folder).glob('*.java') if p.name != 'ChatBinding8080Checks.java')
    classpath = str(work)+os.pathsep+cp
    subprocess.run(['javac','--release','17','-cp',classpath,'-d',work,*paths],check=True,timeout=100)
    subprocess.run(['java','-ea',f'-Dnice.install.source={forward.source}',f'-Dnice.install.files={work/"host-files"}',
                    f'-Dnice.profile.files={work/"profile-files"}','-cp',classpath,'com.nice.mm.runtime.PlPlusMenuChecks'],
                   check=True,timeout=90)
    run_menus(work/'message',work,cp,modern)
    print('PASS plugin menus ' + work.name,flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work',type=Path,required=True)
    parser.add_argument('--sdk',type=Path,required=True)
    options = parser.parse_args()
    options.work.mkdir(parents=True, exist_ok=False)
    cp = compile_current(options.sdk, options.work/'production')
    for modern in (True,False):
        run(options.work/('3220' if modern else '3180'),cp,modern)
