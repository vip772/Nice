"""Current-source scan installer with real managers and explicit native/host doubles; no APK/ART."""
from pathlib import Path
import argparse, subprocess, tempfile, json
from dpi_fixtures import FIXTURES as PLATFORM_FIXTURES
from dpi_child_fixtures import FIXTURES as CHILD_FIXTURES
from sdk_validation import load_sdk
ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk-classes', type=Path, required=True)
parser.add_argument('--baseline-dependencies', action='store_true', help='Reuse SDK only for dependencies; compile current core, scan and game installers')
args = parser.parse_args()
if args.baseline_dependencies:
    receipt = json.loads((args.sdk_classes / 'validation.json').read_text())
    assert receipt['result'] == 'PASS' and receipt['compiler_result']['returncode'] == 0
    sdk, dependencies = Path(receipt['classes_dir']), [Path(p) for p in receipt['dependencies']]
    print('Dependency baseline only; this run does not certify unchanged full SDK sources', flush=True)
else:
    sdk, dependencies = load_sdk(args.sdk_classes)
fixtures = {**PLATFORM_FIXTURES, **CHILD_FIXTURES}
fixtures['android/app/Activity.java'] = 'package android.app; public class Activity extends android.content.Context {}'
for name in ['f74/d', 'com/tencent/mm/plugin/scanner/view/s', 'com/tencent/qbar/ScanIdentifyReportInfo', 'pc5/kc0',
             'com/tencent/mm/storage/e9', 'com/tencent/mm/plugin/msg/MsgIdTalker', 'p95/d', 'b84/d', 'gd5/tc0']:
    package, _, simple = name.rpartition('/')
    fixtures[name + '.java'] = 'package ' + package.replace('/', '.') + '; public class ' + simple + ' {}'
actual = 'android.app.Activity a,String text,int scanUi,int source,int scene,String extra,int type,int version,f74.d callback,com.tencent.mm.plugin.scanner.view.s view,android.os.Bundle bundle,boolean fromAlbum,int flag,boolean check,com.tencent.qbar.ScanIdentifyReportInfo report,pc5.kc0 result'
legacy = 'android.app.Activity a,String text,int source,int scene,String extra,int type,int version,f74.d callback,com.tencent.mm.plugin.scanner.view.s view,android.os.Bundle bundle,boolean fromAlbum,int flag,boolean check,com.tencent.qbar.ScanIdentifyReportInfo report,pc5.kc0 result'
fixtures['v74/v.java'] = 'package v74; public class v { public void g(' + actual + ') {} }'
fixtures['r84/v.java'] = 'package r84; public class v { public void g(' + actual.replace('f74.d', 'b84.d').replace('pc5.kc0', 'gd5.tc0') + ') {} public void wrong(' + actual + ') {} }'
fixtures['fixture/ScanHosts.java'] = '''package fixture; public class ScanHosts {
 public static class ChildActivity extends android.app.Activity {}
 public void legacy(''' + legacy.replace('android.app.Activity', 'ChildActivity') + ''') {}
 public void arity(android.app.Activity a,String text,int source,int scene) {}
 public void first(Object a,String text,int x,int y,int z,int b,int c,int d,int e,int f,int g,int h,int i,int j,int k) {}
 public void second(android.app.Activity a,Object text,int x,int y,int z,int b,int c,int d,int e,int f,int g,int h,int i,int j,int k) {}
 public int returns(''' + legacy + ''') { return 0; }
''' + '\n'.join(' public void q' + str(i) + '(' + legacy + ') {}' for i in range(14)) + '\n}'
fixtures['com/tencent/mm/storage/emotion/EmojiInfo.java'] = '''package com.tencent.mm.storage.emotion; public class EmojiInfo {
 public String field_md5="",field_content="",field_name="dice",field_svrid="",field_groupId="",field_designerID,field_thumbUrl;
 public int field_size,field_catalog,field_reserved3,field_reserved4,field_source; }'''
fixtures['com/tencent/mm/feature/emoji/b0.java'] = '''package com.tencent.mm.feature.emoji; public class b0 {
 public void sj(String talker,com.tencent.mm.storage.emotion.EmojiInfo emoji,com.tencent.mm.storage.e9 message,
 com.tencent.mm.plugin.msg.MsgIdTalker id,p95.d callback,int flags) {} }'''
with tempfile.TemporaryDirectory(prefix='nice-fake-scan-') as tmp:
    output = Path(tmp); doubles = []
    for name, content in fixtures.items():
        path = output / name; path.parent.mkdir(parents=True, exist_ok=True); path.write_text(content + '\n'); doubles.append(path)
    sources = list((ROOT / 'core/src/main/java').rglob('*.java'))
    runtime = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
    sources += [runtime / 'host/versions/HostCapabilityManifest.java']
    if not args.baseline_dependencies:
        sources += [runtime / 'RuntimeServices.java', *runtime.glob('Shared*.java')]
        sources += [runtime / 'config/ConfigConnectionReceiver.java']
    sources += list((runtime / 'features/scan').glob('*.java'))
    sources += list((runtime / 'host/scan').glob('*.java'))
    sources += list((runtime / 'features/gameemoji').glob('*.java'))
    sources += [runtime / 'host/gameemoji/GameEmojiHost.java', runtime / 'host/gameemoji/GameEmojiReplay.java']
    sources += [runtime / 'host/versions/v8080/GameEmojiDispatch.java', runtime / 'host/versions/v8078/GameEmojiAdapter.java']
    sources += [ROOT / 'scripts/fixtures/dpi/DensityHooks.java']
    sources += list((ROOT / 'scripts/fixtures/scan').glob('*.java'))
    inputs = {p: p.read_bytes() for p in sources}
    cp = ':'.join(map(str, [output, sdk, *dependencies]))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', tmp, *map(str, sources + doubles)], check=True)
    subprocess.run(['java', '-cp', cp, 'com.nice.mm.runtime.FakeScanCameraRuntimeChecks'], check=True, timeout=120)
    assert all(p.read_bytes() == data for p, data in inputs.items()), 'Inputs changed during scan regression'
print('PASS scan current core/installers, both build contracts and game-emoji fallback coexistence; explicit host/API doubles, no ART/device acceptance')
