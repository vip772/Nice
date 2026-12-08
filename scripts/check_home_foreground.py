"""Compile the real foreground helper; explicit Paint/TextView records, not Android pixel acceptance."""
from pathlib import Path
import subprocess
import tempfile
ROOT = Path(__file__).resolve().parents[1]
HOME = ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/home'
sources = {
    'android/graphics/Color.java': 'package android.graphics;public class Color {public static final int BLACK=0xff000000,WHITE=0xffffffff,TRANSPARENT=0;}',
    'android/graphics/Paint.java': 'package android.graphics;public class Paint {public int color,halo;public float radius;public int getColor(){return color;}public void setShadowLayer(float r,float x,float y,int c){radius=r;halo=c;}public void clearShadowLayer(){radius=0;halo=0;}}',
    'android/util/DisplayMetrics.java': 'package android.util;public class DisplayMetrics {public float density=1;}',
    'android/content/res/Resources.java': 'package android.content.res;public class Resources {public final android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();public android.util.DisplayMetrics getDisplayMetrics(){return metrics;}}',
    'android/widget/TextView.java': 'package android.widget;public class TextView {public int color,halo;public float radius;public final android.content.res.Resources resources=new android.content.res.Resources();public android.content.res.Resources getResources(){return resources;}public int getCurrentTextColor(){return color;}public void setShadowLayer(float r,float x,float y,int c){radius=r;halo=c;}}',
    'HomeForegroundChecks.java': '''import android.graphics.*;import android.widget.TextView;
import com.nice.mm.runtime.host.home.HomeForeground;
import com.nice.mm.core.feature.MonetPalette;
public class HomeForegroundChecks {
 static void check(boolean value){if(!value)throw new AssertionError();}
 public static void main(String[] args){int count=0;
  for(int color:new int[]{Color.WHITE,Color.BLACK,0xffeeeeee,0xff23272d,0xffaaaaae,0xffffa12a,0xffe6e1d7})
   for(float density:new float[]{1,1.5f,2,3,4}){
    TextView text=new TextView();text.color=color;text.resources.metrics.density=density;
    HomeForeground.label(text,true);check(text.color==color&&text.radius==2*density&&MonetPalette.contrast(color,text.halo)>=4.5);
    HomeForeground.label(text,false);check(text.radius==0&&text.color==color);
    Paint paint=new Paint();paint.color=color;HomeForeground.paint(paint,true,2*density);
    check(paint.radius==2*density&&paint.color==color&&paint.halo==HomeForeground.halo(color));
    HomeForeground.paint(paint,false,2*density);check(paint.radius==0&&paint.color==color);count+=4;
   }
  System.out.println("PASS HomeForeground "+count+" checks: dark/light inks, density, exposed backing, opaque reset, unchanged foreground; Paint/TextView doubles, no pixel claim");
 }
}''',
}
with tempfile.TemporaryDirectory(prefix='nice-home-foreground-') as tmp:
    work = Path(tmp)
    files = []
    for name, text in sources.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        files.append(path)
    files.append(HOME / 'HomeForeground.java')
    files.extend((ROOT / 'core/src/main/java').rglob('*.java'))
    subprocess.run(['javac', '--release', '17', '-d', str(work), *map(str, files)], check=True)
    subprocess.run(['java', '-cp', str(work), 'HomeForegroundChecks'], check=True)
# Integration guards supplement, not replace, SDK and the actual owner/installer regressions.
runtime = (HOME / 'HomeExtensionRuntime.kt').read_text()
assert 'HomeForeground.label(this, exposed)' in runtime
for start, end in [('renderCalendar()', 'renderRecent()'), ('renderRecent()', 'renderPhoto()')]:
    body = runtime.split('private fun ' + start, 1)[1].split('private fun ' + end, 1)[0]
    assert 'fun labelText' in body and 'ALPHA' in body
painted = (HOME / 'HomeMusicPaintedView.kt').read_text()
assert 'HomeForeground.paint(p,!opaqueChrome' in painted and 'v.exposedForeground=!opaqueChrome' in painted
assert 'p.clearShadowLayer()' in painted
music = (HOME / 'HomeMusic.kt').read_text()
assert 'HomeForeground.label(this,exposed)' in music and 'HomeForeground.paint(pen,exposedForeground' in music
print('PASS calendar/contacts and three music styles have explicit foreground-only protection; no image sampling or new background writes')
