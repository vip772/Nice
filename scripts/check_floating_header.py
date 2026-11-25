"""Production floating header separated layout, native-part replacement and restoration.

Compiles current floating production classes against real SDK signatures; only Android,
3180 declarations and API102 entry bodies are JVM doubles. No Gradle/APK/ART/pixel claims.
The existing installer fixture supplies real FeatureContext/registry/resource ownership.
"""
from pathlib import Path
import argparse
import ast
import hashlib
import json
import os
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from floating_install_fixtures import extend

ROOT = Path(__file__).resolve().parents[1]
P = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk', type=Path, required=True)
parser.add_argument('--work', type=Path)
parser.add_argument('--decoded', type=Path, default=Path('/sdcard/Download/wechat8078_decoded'))
parser.add_argument('--header-source', type=Path, help='Explicit old production source for a negative control')
args = parser.parse_args()
assert (args.sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file()

# Independently verify the retained native layout contract used by this behavior fixture.
android = '{http://schemas.android.com/apk/res/android}'
resource_hashes = {}
for name in ('ss', 'bb', 'ba', 'bl'):
    path = args.decoded / 'res/layout' / (name + '.xml')
    node = ET.fromstring(path.read_bytes())
    resource_hashes[name] = hashlib.sha256(path.read_bytes()).hexdigest()
    if name == 'ss':
        assert any(v.get(android + 'layout') == '@layout/bb' for v in node.iter())
    elif name == 'bb':
        assert node.tag == 'androidx.appcompat.widget.ActionBarContainer'
        assert any(v.tag == 'androidx.appcompat.widget.Toolbar' for v in node)
    else:
        assert node.tag == 'RelativeLayout'
        assert any(v.get(android + 'layout_centerInParent') == 'true' for v in node)
        right = [v for v in node if v.get(android + 'layout_alignParentRight') == 'true']
        assert len(right) == 1 and any(v.tag == 'LinearLayout' for v in right[0])

source = ROOT / 'scripts/check_immersive_first_chat.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.FunctionDef) and node.name == 'sdk_inputs':
        break
    nodes.append(node)
ns = {'__file__': str(source)}
exec(compile(ast.Module(nodes, type_ignores=[]), str(source), 'exec'), ns)
fixtures, libs, deps = extend(ns['fixtures']), ns['libs'], ns['deps']
# The shared installer suite never executes the separated renderer; provide its
# Android value-object/drawing boundaries locally, without faking production logic.
fixtures['android/graphics/RectF.java'] = '''package android.graphics;public class RectF {public float left,top,right,bottom;public RectF(){}public RectF(float l,float t,float r,float b){set(l,t,r,b);}public boolean isEmpty(){return left>=right||top>=bottom;}public void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}public void set(RectF r){set(r.left,r.top,r.right,r.bottom);}public void setEmpty(){set(0,0,0,0);}public void offset(float x,float y){left+=x;right+=x;top+=y;bottom+=y;}public float width(){return right-left;}public float height(){return bottom-top;}public float centerX(){return (left+right)/2;}public void union(RectF r){if(r.isEmpty())return;if(isEmpty()){set(r);return;}left=Math.min(left,r.left);top=Math.min(top,r.top);right=Math.max(right,r.right);bottom=Math.max(bottom,r.bottom);}}'''
fixtures['android/graphics/Canvas.java'] = '''package android.graphics;public class Canvas {public Canvas(){}public Canvas(Bitmap b){}public void translate(float x,float y){}public void drawRoundRect(RectF r,float x,float y,Paint p){}}'''
fixtures['android/graphics/Bitmap.java'] = fixtures['android/graphics/Bitmap.java'].replace('public class Bitmap {', 'public class Bitmap {public static final class Config {public static final Config ARGB_8888=new Config();}public static Bitmap createBitmap(int w,int h,Config c){return new Bitmap(w,h,0);}public int getPixel(int x,int y){return color;}')
fixtures['android/graphics/Color.java'] = fixtures['android/graphics/Color.java'].replace('public class Color {', 'public class Color {public static int alpha(int c){return c>>>24;}')
fixtures['androidx/appcompat/widget/Toolbar.java'] = '''package androidx.appcompat.widget;public class Toolbar extends android.view.ViewGroup {public Toolbar(android.content.Context c){super(c);}}'''
fixtures['com/tencent/mm/ui/widget/WXActionMenuView.java'] = '''package com.tencent.mm.ui.widget;public class WXActionMenuView extends android.widget.LinearLayout {public WXActionMenuView(android.content.Context c){super(c);}}'''
java = list((ROOT / 'core/src/main/java').rglob('*.java'))
java += [P / name for name in ('RuntimeServices.java', 'SharedChatBindings.java', 'SharedFloatingTargets.java',
    'host/monet/MonetSurfaceHandoff.java', 'host/WindowStatusBarHandoff.java', 'host/WindowLayoutHandoff.java',
    'features/floating/FloatingExtensionFeature.java')]
kotlin = sorted((P / 'host/floating').glob('*.kt'))
if args.header_source:
    kotlin = [args.header_source if path.name == 'FloatingChatHeader.kt' else path for path in kotlin]
drivers = [ROOT / 'scripts/fixtures/floating/FloatingInstallerChecks.java',
           ROOT / 'scripts/fixtures/floating/FloatingNavigationOwner.java',
           ROOT / 'scripts/fixtures/floating_header/FloatingHeaderSeparatedChecks.java']
inputs = [*java, *kotlin, *drivers, Path(__file__), ROOT / 'scripts/floating_install_fixtures.py',
          ROOT / 'scripts/first_chat_fixtures.py', source]
def fingerprints():
    return {str(path): hashlib.sha256(path.read_bytes()).hexdigest() for path in inputs}

def run(work):
    work.mkdir(parents=True, exist_ok=True)
    overlay, platform, tests = (work / name for name in ('current', 'platform', 'tests'))
    for folder in (overlay, platform, tests):
        assert not folder.exists() or not any(folder.iterdir()), 'Use fresh output directories'
        folder.mkdir(parents=True, exist_ok=True)
    before = fingerprints()
    sdk_cp = ':'.join(map(str, [overlay, args.sdk, *deps]))
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
        '-classpath', sdk_cp, '-d', str(overlay), *map(str, kotlin + java)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', sdk_cp, '-d', str(overlay), *map(str, java)], check=True)
    paths = []
    for name, text in fixtures.items():
        path = platform / 'sources' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    runtime_cp = ':'.join(map(str, [platform, tests, overlay, args.sdk,
        Path(os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')), *deps]))
    subprocess.run(['javac', '--release', '17', '-cp', runtime_cp, '-d', str(platform), *map(str, paths)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', runtime_cp, '-d', str(tests), *map(str, drivers)], check=True)
    subprocess.run(['java', '-ea', '-Djava.awt.headless=true', '-Dnice.install.source=' + str(ROOT / 'scripts/check_custom_balance.py'),
        '-Dnice.install.files=' + str(work / 'files'), '-cp', runtime_cp,
        'com.nice.mm.runtime.FloatingHeaderSeparatedChecks'], check=True, timeout=120)
    assert before == fingerprints(), 'Inputs changed during header regression; rerun final sources'
    (work / 'input-sha256.json').write_text(json.dumps({'sources': before, 'native_layouts': resource_hashes}, indent=2) + '\n')
    print('PASS current production floating header: native3180 structure, separated cards, replacement, fallback and restore; JVM bodies only', flush=True)

if args.work:
    run(args.work)
else:
    with tempfile.TemporaryDirectory(prefix='nice-floating-header-') as temporary:
        run(Path(temporary))
