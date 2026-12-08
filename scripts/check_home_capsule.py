"""Actual capsule owner/registry/shared bindings; explicit Android and 3180 JVM bodies.
Requires a fresh SDK compilation of the worktree. No Gradle, APK, ART or pixel claims.
"""
from pathlib import Path
import argparse
import ast
import hashlib
import json
import os
import subprocess
from floating_install_fixtures import extend
from sdk_validation import load_sdk

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk-classes', type=Path, required=True)
parser.add_argument('--work', type=Path, required=True)
args = parser.parse_args()
classes, dependencies = load_sdk(args.sdk_classes)
implementation = (ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/homecapsule/HomeCapsuleRuntime.java').read_text()
assert 'setElevation(' not in implementation and 'setTranslationZ(' not in implementation, 'Capsule shadow must preserve native Z'
assert 'outline.setAlpha(0f)' in implementation, 'Transparent clipping outline must not promise opaque coverage'

source = ROOT / 'scripts/check_immersive_first_chat.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.FunctionDef) and node.name == 'sdk_inputs':
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(nodes, type_ignores=[]), str(source), 'exec'), namespace)
fixtures = extend(namespace['fixtures'])
for name in ('com/tencent/mm/ui/conversation/ConversationListView.java', 'jo5/y0.java'):
    fixtures[name] = namespace['fixtures'][name]
fixtures['android/graphics/RectF.java'] = fixtures['android/graphics/RectF.java'].replace(
    'public RectF(){}', 'public RectF(){}public float height(){return bottom-top;}')
# Android Paint color includes alpha; setColor replaces any earlier setAlpha.
fixtures['android/graphics/Paint.java'] = fixtures['android/graphics/Paint.java'].replace(
    'private int alpha=255,color;', 'private int alpha=255,color=0xff000000;').replace(
    'public void setColor(int c){color=c;}', 'public void setColor(int c){color=c;alpha=c>>>24;}').replace(
    'public void setAlpha(int value){alpha=value;}',
    'public void setAlpha(int value){alpha=value;color=(color&0x00ffffff)|(value<<24);}').replace(
    'public void setStrokeWidth(float v){}', 'private float stroke;public void setStrokeWidth(float v){stroke=v;}public float getStrokeWidth(){return stroke;}')
fixtures['android/content/Context.java'] = fixtures['android/content/Context.java'].replace(
    'public android.content.res.Resources getResources(){return new android.content.res.Resources();}',
    'private final android.content.res.Resources resources=new android.content.res.Resources();public android.content.res.Resources getResources(){return resources;}')
fixtures['android/content/res/Resources.java'] = fixtures['android/content/res/Resources.java'].replace(
    'public Configuration getConfiguration(){return new Configuration();}',
    'private final Configuration config=new Configuration();public Configuration getConfiguration(){return config;}')
fixtures['com/tencent/mm/ui/conversation/o2.java'] = '''package com.tencent.mm.ui.conversation;
public class o2 extends android.widget.BaseAdapter {public android.view.View getView(int p,android.view.View v,android.view.ViewGroup g){return v;}}
'''
# Native 3180 fields are explicit memory-only fixtures; getItem must not be consulted.
fixtures['jo5/y0.java'] = fixtures['jo5/y0.java'].replace(
    'public final class y0 extends android.widget.BaseAdapter {',
    'public final class y0 extends android.widget.BaseAdapter {public f q=new f();')
fixtures['jo5/f.java'] = 'package jo5;public final class f {public java.util.List<z> d=new java.util.ArrayList<>();}'
fixtures['jo5/z.java'] = 'package jo5;public final class z {public boolean q;public z(boolean top){q=top;}}'
fixtures['android/widget/HeaderViewListAdapter.java'] = fixtures['android/widget/HeaderViewListAdapter.java'].replace(
    'private ListAdapter wrapped;', 'public int headers;public int getHeadersCount(){return headers;}private ListAdapter wrapped;')
fixtures['android/widget/ListView.java'] = fixtures['android/widget/ListView.java'].replace(
    'public int headers,sets;', 'public int first;public int getFirstVisiblePosition(){return first;}public int headers,sets;')
# Observe real Android dispatch without turning a layout into a production draw hook.
fixtures['android/view/View.java'] = fixtures['android/view/View.java'].replace(
    'public void invalidateOutline(){}', 'public int outlineInvalidations;public void invalidateOutline(){outlineInvalidations++;}')
fixtures['android/graphics/Shader.java'] = 'package android.graphics;public class Shader {public enum TileMode{CLAMP}}'
fixtures['android/graphics/LinearGradient.java'] = 'package android.graphics;\npublic class LinearGradient extends Shader {public static int created;public final float x0,y0,x1,y1;\npublic LinearGradient(float x0,float y0,float x1,float y1,int[] colors,float[] positions,TileMode mode){\n if((x0==x1&&y0==y1)||colors.length!=positions.length)throw new IllegalArgumentException();this.x0=x0;this.y0=y0;this.x1=x1;this.y1=y1;created++;}}'
fixtures['android/graphics/Paint.java'] = fixtures['android/graphics/Paint.java'].replace(
    'public void setStyle', 'public Shader shader;public Shader setShader(Shader s){Shader old=shader;shader=s;return old;}public void setStyle')
# Android Drawable.setBounds dispatches the protected onBoundsChange override.
fixtures['android/graphics/drawable/Drawable.java'] = fixtures['android/graphics/drawable/Drawable.java'].replace(
    'bounds.set(a,b,c,d);', 'bounds.set(a,b,c,d);onBoundsChange(bounds);').replace(
    'public void draw(', 'protected void onBoundsChange(android.graphics.Rect bounds){}public void draw(')
# Recording boundary only: verifies clip/translation calls, never simulates GPU pixels.
fixtures['android/graphics/Canvas.java'] = fixtures['android/graphics/Canvas.java'].replace(
    'public Canvas(){}', 'public boolean clipRect(int l,int t,int r,int b){return clipRect((float)l,(float)t,(float)r,(float)b);}public final java.util.List<float[]> roundRects=new java.util.ArrayList<>();public int rounds,exclusions,saves,restores;public float tx,ty;public final RectF excluded=new RectF();public Canvas(){}public void translate(float x,float y){tx+=x;ty+=y;}').replace(
    'public int save(){return 1;}', 'public int save(){saves++;return 1;}').replace(
    'public boolean clipOutPath(Path path){return true;}', 'public boolean clipOutPath(Path path){exclusions++;excluded.set(path.rect.left,path.rect.top,path.rect.right,path.rect.bottom);return true;}').replace(
    'public void drawRoundRect(RectF r,float rx,float ry,Paint paint){}', 'public void drawRoundRect(RectF r,float rx,float ry,Paint paint){rounds++;roundRects.add(new float[]{r.left,r.top,r.right,r.bottom,rx,ry});}').replace(
    'public void restoreToCount(int count){}', 'public void restoreToCount(int count){restores++;}')
work = args.work.resolve()
if work.exists() and any(work.iterdir()):
    parser.error('--work must be empty')
platform, current, tests = (work / name for name in ('platform', 'current', 'tests'))
for folder in (platform, current, tests):
    folder.mkdir(parents=True, exist_ok=True)
production = list((ROOT / 'core/src/main/java').rglob('*.java'))
base = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
production += [base / name for name in ('RuntimeServices.java', 'SharedHomeSurfaceTargets.java',
    'SharedChatBindings.java', 'host/homecapsule/HomeCapsuleRuntime.java', 'host/homecapsule/HomeConversationGroups.java',
    'features/homecapsule/HomeCapsuleFeature.java', 'platform/ListCardVisuals.java', 'platform/FeatureUi.java', 'platform/HostRecoverySignals.java')]
drivers = [ROOT / 'runtime/src/test/java/com/nice/mm/runtime/PaymentInstallationBudgetChecks.java',
           ROOT / 'runtime/src/test/java/com/nice/mm/runtime/TransferInstallationBudgetChecks.java',
           ROOT / 'scripts/fixtures/home_capsule/HomeCapsuleChecks.java']
inputs = [*production, *drivers, Path(__file__), ROOT / 'scripts/floating_install_fixtures.py']
before = {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in inputs}
cp = ':'.join(map(str, [current, classes, *dependencies]))
subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(current), *map(str, production)], check=True)
paths = []
for name, text in fixtures.items():
    path = platform / 'src' / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)
    paths.append(path)
runtime_cp = ':'.join(map(str, [tests, platform, current, classes,
    Path(os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')), *dependencies]))
subprocess.run(['javac', '--release', '17', '-cp', runtime_cp, '-d', str(platform), *map(str, paths)], check=True)
subprocess.run(['javac', '--release', '17', '-cp', runtime_cp, '-d', str(tests), *map(str, drivers)], check=True)
subprocess.run(['java', '-ea', '-cp', runtime_cp, 'com.nice.mm.runtime.HomeCapsuleChecks'], check=True, timeout=120)
assert before == {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in inputs}
(work / 'inputs.json').write_text(json.dumps(before, indent=2) + '\n')
(work / 'classpath.txt').write_text(runtime_cp)
print('PASS actual capsule owner and shared managers; unchanged source inputs; JVM bodies, not device acceptance')
