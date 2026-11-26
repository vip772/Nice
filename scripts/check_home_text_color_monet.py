"""Actual homepage renderer + actual Monet handoff against explicit JVM Android doubles.
The separate home SDK suite exercises native installation and shared RuntimeServices.
This suite invokes the real renderer at the native-bind boundary; no ART/pixel claims.
"""
from pathlib import Path
import argparse
import importlib.util
import subprocess
import tempfile
ROOT = Path(__file__).resolve().parents[1]

def run(work, base):
    sdk = base/'sdk'
    assert sdk.is_dir(), 'Run check_home_text_color.py with --work first'
    spec = importlib.util.spec_from_file_location('monet_platform',ROOT/'scripts/fixtures/monet/platform.py')
    platform = importlib.util.module_from_spec(spec);spec.loader.exec_module(platform)
    sources = dict(platform.SOURCES)
    sources["android/text/TextPaint.java"] = "package android.text;public class TextPaint extends android.graphics.Paint {public int linkColor;}"
    # Native colour parsing is supplied by the same precise six/eight-digit home double below.
    sources['android/graphics/Paint.java'] = sources['android/graphics/Paint.java'].replace('private int color=',
        'private Shader shader;public Shader getShader(){return shader;}public Shader setShader(Shader value){Shader old=shader;shader=value;return old;}public float measureText(String text){return text.length()*8f;}private int color=')
    sources['android/widget/TextView.java'] = sources['android/widget/TextView.java'].replace('private ColorStateList text=',
        'private CharSequence label="";private final android.text.TextPaint paint=new android.text.TextPaint();public void setText(CharSequence value){label=value;}public CharSequence getText(){return label;}public float getTextSize(){return 16;}public android.text.TextPaint getPaint(){return paint;}public android.text.Layout getLayout(){return null;}private ColorStateList text=')
    for name in ('android/graphics/Shader.java','android/graphics/LinearGradient.java'):
        sources[name]=(ROOT/'scripts/fixtures/textcolor/platform'/name).read_text()
    sources['android/view/View.java'] = sources['android/view/View.java'].replace('public Object getTag(int key)',
        'private Object sourceTag;public int getLeft(){return 0;}public int getTop(){return 0;}public Object getTag(){return sourceTag;}public void setTag(Object value){sourceTag=value;}public Object getTag(int key)')
    # Reuse only the source LruCache double, not the home graph's widget or production implementations.
    from home_text_color_fixtures import build
    home_platform = build(base)
    for name in ('android/util/LruCache.java', 'android/graphics/Color.java'):
        sources[name] = home_platform[name]
    paths=[]
    for name,text in sources.items():
        path=work/'stubs'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);paths.append(path)
    paths+=list((ROOT/'core/src/main/java').rglob('*.java'))
    paths+=list((ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/monet').glob('*.java'))
    paths+=[ROOT/'runtime/src/main/java/com/nice/mm/runtime/features/monet/MonetFeature.java']
    paths+=list((ROOT/'scripts/fixtures/monet').glob('*.java'))
    deps=[sdk,Path('/tmp/nice-stage2/api102.jar'),Path('/tmp/pl-kotlin-libs/kotlin-stdlib-2.4.0.jar'),Path('/usr/lib/android-sdk/platforms/android-36/android.jar')]
    cp=':'.join(map(str,[work,*deps]))
    subprocess.run(['javac','--release','17','-cp',cp,'-d',str(work),*map(str,paths)],check=True)
    production=list((ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/homecolor').glob('*.kt'))
    libs=Path('/tmp/pl-kotlin-libs')
    subprocess.run(['java','-Xmx384m','-cp',':'.join(map(str,libs.glob('*.jar'))),
        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17',
        '-Xfriend-paths='+str(sdk),'-classpath',':'.join(map(str,deps)),'-d',str(work),*map(str,production)],check=True)
    subprocess.run(['javac','--release','17','-cp',cp,'-d',str(work),
        str(ROOT/'scripts/fixtures/homecolor/HomeMonetChecks.java')],check=True)
    subprocess.run(['java','-ea','-cp',cp,'com.nice.mm.runtime.host.monet.HomeMonetChecks'],check=True,timeout=120)

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--message-work',type=Path,required=True)
    parser.add_argument('--work',type=Path)
    args=parser.parse_args()
    if args.work:
        args.work.mkdir(parents=True,exist_ok=True);run(args.work,args.message_work)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-home-monet-') as path:run(Path(path),args.message_work)