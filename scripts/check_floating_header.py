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
parser.add_argument('--case', choices=('all', 'theme', 'unread', 'shadow', 'native-fill', 'frame', 'header-shadow', 'announcement', 'pinned-shell'), default='all')
args = parser.parse_args()
assert (args.sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file()

# Independently verify the retained native layout contract used by this behavior fixture.
android = '{http://schemas.android.com/apk/res/android}'
resource_hashes = {}
announcement_resources = {}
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
        if name == 'ba':
            up = next(v for v in node.iter() if v.get(android + 'id') == '@id/actionbar_up_indicator')
            assert up.get(android + 'clickable') == 'true'
            assert any(v.get(android + 'id') == '@id/a4p' for v in up)
            count = next(v for v in up if v.get(android + 'id') == '@id/osp')
            assert count.tag == 'TextView' and count.get(android + 'visibility') == 'gone'
for name in ('xq', 'xr'):
    path = args.decoded / 'res/layout' / (name + '.xml')
    node = ET.fromstring(path.read_bytes())
    announcement_resources[name] = hashlib.sha256(path.read_bytes()).hexdigest()
    assert node.tag == 'LinearLayout' and node.get(android + 'id') == '@id/bkd'
    assert node.get(android + 'background') == ('@color/a07' if name == 'xq' else '@drawable/bce')
    icon = next((view for view in node.iter() if view.get(android + 'id') == '@id/ln'), None)
    text = next((view for view in node.iter() if view.get(android + 'id') == '@id/ll'), None)
    assert icon is not None and icon.get(android + 'src') == '@raw/icons_filled_notify'
    assert text is not None and text.tag == 'TextView'
    assert icon is not node and text is not node
resource_hashes.update({'announcement_' + name: value for name, value in announcement_resources.items()})
for name in ('s3', 's4'):
    path = args.decoded / 'res/layout' / (name + '.xml')
    node = ET.fromstring(path.read_bytes())
    resource_hashes[name] = hashlib.sha256(path.read_bytes()).hexdigest()
    assert node.tag == 'FrameLayout'
    if name == 's3':
        assert any(view.tag == 'RelativeLayout' and view.get(android + 'id') == '@id/hyi' for view in node.iter())
        assert any(view.tag == 'com.tencent.mm.view.recyclerview.MaxHeightWxRecyclerView'
                   and view.get(android + 'id') == '@id/m98' for view in node.iter())
    else:
        assert node.get(android + 'background') == '@drawable/bce'
        assert any(view.get(android + 'src') == '@raw/icon_stick' for view in node.iter())
        assert any(view.tag == 'TextView' and view.get(android + 'id') == '@id/omd'
                   and view.get(android + 'layout_weight') == '1.0' for view in node.iter())
public_path = args.decoded / 'res/values/public.xml'
public = ET.fromstring(public_path.read_bytes())
for name, value in (('osp', 0x7f0a6ec8), ('actionbar_up_indicator', 0x7f0a0158), ('a4p', 0x7f0a05f7),
                    ('bkd', 0x7f0a0f6a), ('ln', 0x7f0a021c), ('ll', 0x7f0a021a)):
    assert int(next(v for v in public if v.get('type') == 'id' and v.get('name') == name).get('id'), 16) == value
resource_hashes['public'] = hashlib.sha256(public_path.read_bytes()).hexdigest()

source = ROOT / 'scripts/check_immersive_first_chat.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.FunctionDef) and node.name == 'sdk_inputs':
        break
    nodes.append(node)
ns = {'__file__': str(source)}
exec(compile(ast.Module(nodes, type_ignores=[]), str(source), 'exec'), ns)
fixtures, libs, deps = extend(ns['fixtures']), ns['libs'], ns['deps']
compiler_jars = list(libs.glob('*.jar'))
sdk_receipt = args.sdk.parent / 'validation.json'
if sdk_receipt.is_file():
    resolved = [Path(name) for name in json.loads(sdk_receipt.read_text())['dependencies']]
    compiler_jars = [path for path in resolved if path.name.startswith((
        'kotlin-compiler-embeddable-', 'kotlin-stdlib-', 'kotlin-script-runtime-',
        'kotlin-reflect-', 'kotlinx-coroutines-core-jvm-', 'annotations-'))]
    stdlib = [path for path in resolved if path.name.startswith('kotlin-stdlib-')
              and not path.name.startswith(('kotlin-stdlib-jdk', 'kotlin-stdlib-common'))]
    assert len(stdlib) == 1 and any(path.name.startswith('kotlin-compiler-embeddable-') for path in compiler_jars)
    assert all(path.is_file() for path in compiler_jars)
    deps = [path for path in deps if not path.name.startswith('kotlin-stdlib-')] + stdlib
# Recycler ancestry uses this real Android interface method; the shared double is minimal.
fixtures['android/view/ViewParent.java'] = fixtures['android/view/ViewParent.java'].replace(
    'public interface ViewParent {', 'public interface ViewParent {ViewParent getParent();')
# The shared installer suite never executes the separated renderer; provide its
# Android value-object/drawing boundaries locally, without faking production logic.
fixtures['android/graphics/RectF.java'] = '''package android.graphics;public class RectF {public float left,top,right,bottom;public RectF(){}public RectF(float l,float t,float r,float b){set(l,t,r,b);}public boolean isEmpty(){return left>=right||top>=bottom;}public void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}public void set(RectF r){set(r.left,r.top,r.right,r.bottom);}public void setEmpty(){set(0,0,0,0);}public void offset(float x,float y){left+=x;right+=x;top+=y;bottom+=y;}public float width(){return right-left;}public float height(){return bottom-top;}public float centerX(){return (left+right)/2;}public void union(RectF r){if(r.isEmpty())return;if(isEmpty()){set(r);return;}left=Math.min(left,r.left);top=Math.min(top,r.top);right=Math.max(right,r.right);bottom=Math.max(bottom,r.bottom);}}'''
fixtures['android/graphics/Canvas.java'] = '''package android.graphics;public class Canvas {private Bitmap bitmap;public final java.util.List<Integer> fills=new java.util.ArrayList<>();public final java.util.List<int[]> draws=new java.util.ArrayList<>();private final java.util.ArrayDeque<Integer> saved=new java.util.ArrayDeque<>();public int clips,shadowDraws,failAtDraw=-1;public Canvas(){}public Canvas(Bitmap b){bitmap=b;}public boolean getClipBounds(Rect r){r.left=r.top=Integer.MIN_VALUE;r.right=r.bottom=Integer.MAX_VALUE;return true;}public int save(){saved.push(clips);return saved.size();}public void restoreToCount(int count){while(saved.size()>=count)clips=saved.pop();}public boolean clipRect(float l,float t,float r,float b){return l<r&&t<b;}public boolean clipOutPath(Path path){clips++;return true;}public void translate(float x,float y){}public void sample(android.view.View view){if(bitmap!=null&&view.getBackground() instanceof android.graphics.drawable.ColorDrawable c)bitmap.color=c.getColor();}public void drawRoundRect(RectF r,float x,float y,Paint p){if(draws.size()==failAtDraw)throw new IllegalStateException("canvas failure");fills.add(p.getColor());draws.add(new int[]{p.getColor(),p.getAlpha(),clips});if(p.hasShadowLayer)shadowDraws++;}}'''
# Keep remove-failure behavior local to this focused header fixture.
view_group = fixtures['android/view/ViewGroup.java']
old_remove = 'public void removeView(View value){if(failRemove)throw new IllegalStateException("Remove fixture");children.remove(value);value.parent(null);}'
new_remove = '''public int fixtureFailRemove,fixtureRemoveCalls;public void removeView(View value){fixtureRemoveCalls++;if(failRemove||fixtureFailRemove==1)throw new IllegalStateException("parent removal before mutation fixture");children.remove(value);value.parent(null);if(fixtureFailRemove==2)throw new IllegalStateException("parent removal after mutation fixture");}'''
assert view_group.count(old_remove) == 1, 'Header ViewGroup removeView fixture contract changed'
fixtures['android/view/ViewGroup.java'] = view_group.replace(old_remove, new_remove)
fixtures['android/view/View.java'] = fixtures['android/view/View.java'].replace('public void draw(android.graphics.Canvas canvas){}', 'public void draw(android.graphics.Canvas canvas){canvas.sample(this);}')
# Model Android's explicit request/layout flag for the frame-admission contract.
fixtures['android/view/View.java'] = fixtures['android/view/View.java'].replace('public boolean isLayoutRequested(){return false;}', 'private boolean layoutRequested;public boolean isLayoutRequested(){return layoutRequested;}public void fixtureLayoutComplete(){layoutRequested=false;}').replace('public void requestLayout(){}', 'public void requestLayout(){layoutRequested=true;}').replace('params = value;', 'params = value;requestLayout();')
fixtures['android/graphics/drawable/ColorDrawable.java'] = '''package android.graphics.drawable;public class ColorDrawable extends Drawable {private int color;public ColorDrawable(int c){color=c;}public int getColor(){return color;}}'''
fixtures['android/graphics/Paint.java'] = fixtures['android/graphics/Paint.java'].replace('public void setColor(int c){}', 'private int color;public void setColor(int c){color=c;}public int getColor(){return color;}')
# Preserve each context's configuration so AUTO really executes both system modes.
fixtures['android/content/Context.java'] = fixtures['android/content/Context.java'].replace('public android.content.res.Resources getResources(){return new android.content.res.Resources();}', 'private final android.content.res.Resources resources=new android.content.res.Resources();public android.content.res.Resources getResources(){return resources;}')
fixtures['android/content/res/Resources.java'] = fixtures['android/content/res/Resources.java'].replace('public Configuration getConfiguration(){return new Configuration();}', 'private final Configuration config=new Configuration();public Configuration getConfiguration(){return config;}')
fixtures['android/content/res/Configuration.java'] = fixtures['android/content/res/Configuration.java'].replace('public class Configuration {', 'public class Configuration {public static final int UI_MODE_NIGHT_NO=0x10;')
fixtures['android/graphics/drawable/GradientDrawable.java'] = fixtures['android/graphics/drawable/GradientDrawable.java'].replace('public class GradientDrawable extends Drawable {', 'public class GradientDrawable extends Drawable {public static final int RECTANGLE=0;')
fixtures['android/graphics/Bitmap.java'] = fixtures['android/graphics/Bitmap.java'].replace('public class Bitmap {', 'public class Bitmap {public static final class Config {public static final Config ARGB_8888=new Config();}public static Bitmap createBitmap(int w,int h,Config c){return new Bitmap(w,h,0);}public int getPixel(int x,int y){return color;}')
fixtures['android/graphics/Color.java'] = fixtures['android/graphics/Color.java'].replace('public class Color {', 'public class Color {public static int alpha(int c){return c>>>24;}')
fixtures['android/graphics/Paint.java'] = fixtures['android/graphics/Paint.java'].replace('public void setShadowLayer(float a,float b,float c,int d){}', 'public boolean hasShadowLayer;public void setShadowLayer(float a,float b,float c,int d){hasShadowLayer=true;}').replace('public void clearShadowLayer(){}', 'public void clearShadowLayer(){hasShadowLayer=false;}')
fixtures['androidx/appcompat/widget/Toolbar.java'] = '''package androidx.appcompat.widget;public class Toolbar extends android.view.ViewGroup {public Toolbar(android.content.Context c){super(c);}}'''
fixtures['com/tencent/mm/ui/widget/WXActionMenuView.java'] = '''package com.tencent.mm.ui.widget;public class WXActionMenuView extends android.widget.LinearLayout {public WXActionMenuView(android.content.Context c){super(c);}}'''
java = list((ROOT / 'core/src/main/java').rglob('*.java'))
java += [P / name for name in ('RuntimeServices.java', 'SharedChatBindings.java', 'SharedFloatingTargets.java', 'SharedEntryLifecycleTargets.java',
    'host/monet/MonetSurfaceHandoff.java', 'host/monet/MonetUiTheme.java', 'host/monet/MonetColorPolicy.java',
    'host/WindowStatusBarHandoff.java', 'host/WindowLayoutHandoff.java',
    'platform/HostRecoverySignals.java', 'features/floating/FloatingExtensionFeature.java')]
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
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, compiler_jars)),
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
        'com.nice.mm.runtime.FloatingHeaderSeparatedChecks', *([] if args.case == 'all' else [args.case])], check=True, timeout=120)
    assert before == fingerprints(), 'Inputs changed during header regression; rerun final sources'
    (work / 'input-sha256.json').write_text(json.dumps({'sources': before, 'native_layouts': resource_hashes}, indent=2) + '\n')
    print('PASS current production floating header: native3180 structure, separated cards, replacement, fallback and restore; JVM bodies only', flush=True)

if args.work:
    run(args.work)
else:
    with tempfile.TemporaryDirectory(prefix='nice-floating-header-') as temporary:
        run(Path(temporary))
