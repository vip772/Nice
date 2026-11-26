"""Actual bubble renderer + actual Monet background/foreground handoff; Android/native boundaries explicit.
The separate bubble SDK suite exercises FeatureContext/native installation. Here applyDrawable is the bind boundary.
"""
from pathlib import Path
import argparse,importlib.util,subprocess,tempfile
from bubble_image_fixtures import SOURCES as IMAGE
ROOT=Path(__file__).resolve().parents[1]
def run(work,base):
    sdk=base/'sdk';assert sdk.is_dir()
    spec=importlib.util.spec_from_file_location('monet_platform',ROOT/'scripts/fixtures/monet/platform.py')
    platform=importlib.util.module_from_spec(spec);spec.loader.exec_module(platform)
    sources=dict(platform.SOURCES)
    sources['android/graphics/Bitmap.java']=IMAGE['android/graphics/Bitmap.java'].replace('public Bitmap(int w', 'public Bitmap(){this(4,4,0);}public Bitmap(int w').replace('public int getWidth()', 'public int getAllocationByteCount(){return width*height*4;}public int getWidth()')
    sources['android/graphics/Paint.java']=sources['android/graphics/Paint.java'].replace('private int color=',
        'public static final int ANTI_ALIAS_FLAG=1,FILTER_BITMAP_FLAG=2;public Paint(){}public Paint(int flags){}private Shader shader;public Shader getShader(){return shader;}public Shader setShader(Shader value){Shader old=shader;shader=value;return old;}public float measureText(String text){return text.length()*8f;}private int color=')
    sources['android/text/TextPaint.java']='package android.text;public class TextPaint extends android.graphics.Paint {public int linkColor;}'
    sources['android/widget/TextView.java']=sources['android/widget/TextView.java'].replace('private ColorStateList text=',
        'private CharSequence label="";private final android.text.TextPaint paint=new android.text.TextPaint();public void setText(CharSequence value){label=value;}public CharSequence getText(){return label;}public float getTextSize(){return 16;}public android.text.TextPaint getPaint(){return paint;}public int getCurrentTextColor(){return getTextColors().getDefaultColor();}private ColorStateList text=')
    view=sources['android/view/View.java']
    view=view.replace('public Object getTag(int key)', 'private Object sourceTag;public Object getTag(){return sourceTag;}public void setTag(Object value){sourceTag=value;}public Object getTag(int key)')
    sources['android/view/View.java']=view
    sources['android/graphics/Rect.java']=sources['android/graphics/Rect.java'].replace('public Rect() {}','public void set(Rect r){left=r.left;top=r.top;right=r.right;bottom=r.bottom;}public Rect() {}')
    sources['android/graphics/drawable/Drawable.java']=sources['android/graphics/drawable/Drawable.java'].replace('    public Drawable mutate()', '    public boolean getPadding(Rect out){return false;}public void draw(android.graphics.Canvas canvas){}public int getOpacity(){return -3;}public boolean isStateful(){return false;}protected boolean onStateChange(int[] state){return false;}public Drawable mutate()')
    sources['android/graphics/Color.java']=IMAGE['android/graphics/Color.java'].replace('public static int alpha', 'public static int rgb(int r,int g,int b){return 0xff000000|r<<16|g<<8|b;}public static int parseColor(String value){String hex=value.substring(1);long c=Long.parseLong(hex,16);return (int)(hex.length()==6?c|0xff000000L:c);}public static int alpha')
    for name in ('android/graphics/Shader.java','android/graphics/LinearGradient.java'):
        sources[name]=(ROOT/'scripts/fixtures/textcolor/platform'/name).read_text()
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
    production=list((ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/bubble').glob('*.kt'))
    libs=Path('/tmp/pl-kotlin-libs')
    subprocess.run(['java','-Xmx384m','-cp',':'.join(map(str,libs.glob('*.jar'))),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
        '-no-stdlib','-no-reflect','-jvm-target','17','-Xfriend-paths='+str(sdk),'-classpath',':'.join(map(str,deps)),'-d',str(work),*map(str,production)],check=True)
    subprocess.run(['javac','--release','17','-cp',cp,'-d',str(work),str(ROOT/'scripts/fixtures/bubble/monet/BubbleMonetChecks.java')],check=True)
    subprocess.run(['java','-ea','-cp',cp,'com.nice.mm.runtime.host.monet.BubbleMonetChecks'],check=True,timeout=120)
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--message-work',type=Path,required=True);p.add_argument('--work',type=Path);a=p.parse_args()
    if a.work:a.work.mkdir(parents=True,exist_ok=True);run(a.work,a.message_work)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-bubble-monet-') as path:run(Path(path),a.message_work)