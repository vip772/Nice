"""Exercise original aec157c SDK classes with new explicit native/platform doubles.
The retained SDK was built by the prior final-event batch, and its source stamp is
checked against HEAD. This does not reuse current repaired floating classes.
"""
from pathlib import Path
import hashlib
import json
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[4]
EVIDENCE = Path(__file__).resolve().parent
SDK = Path('/tmp/nice-floating-device-event-final-068dioy6/sdk')
FIXTURE = Path('/tmp/nice-header-reentry-precheck-20261125')
WORK = Path(tempfile.mkdtemp(prefix='nice-header-reentry-before-'))
STAMP = ROOT / 'docs/evidence/floating-extension/device-repair-20261125/final-event/sdk-input-sha256.json'
stamp = json.loads(STAMP.read_text())
baseline = {}
for name in ('host/floating/FloatingChatHeader.kt', 'host/monet/MonetColorPolicy.java', 'host/monet/MonetUiTheme.java'):
    path = 'runtime/src/main/java/com/nice/mm/runtime/' + name
    digest = hashlib.sha256(subprocess.check_output(['git', 'show', 'HEAD:' + path], cwd=ROOT)).hexdigest()
    assert digest == stamp[str(ROOT / path)], 'Retained SDK source does not match original HEAD'
    baseline[path] = digest

code = r'''
package com.nice.mm.runtime;
import android.app.Application;
import android.graphics.drawable.ColorDrawable;
import android.widget.TextView;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetSettings;
import com.nice.mm.runtime.host.monet.MonetColorPolicy;
import com.nice.mm.runtime.host.monet.MonetUiTheme;
import java.lang.reflect.*;
import java.util.*;
public class HeaderBeforeChecks {
 static Class<?> checks=FloatingHeaderSeparatedChecks.class;
 static Object make(String name,Class<?>[] parameters,Object...args)throws Exception {
  var c=Class.forName(checks.getName()+"$"+name).getDeclaredConstructor(parameters);c.setAccessible(true);return c.newInstance(args);
 }
 static Object field(Object o,String n)throws Exception {var f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}
 static Object call(Object o,String n,Object...args)throws Exception {var m=Arrays.stream(o.getClass().getDeclaredMethods()).filter(v->v.getName().equals(n)&&v.getParameterCount()==args.length).findFirst().orElseThrow();m.setAccessible(true);return m.invoke(o,args);}
 public static void main(String[] args)throws Exception {
  Object tree=make("Tree",new Class<?>[0]);
  Object session=make("Session",new Class<?>[]{String.class},"SEPARATED");
  try {
   if(args[0].equals("unread")) {
    TextView count=((android.view.View)field(tree,"left")).findViewById(0x7f0a6ec8);
    call(session,"apply",tree);count.setText("99+");count.setVisibility(0);
    System.out.println("Original native late unread visibility="+count.getVisibility()+" alpha="+count.getAlpha());
    if(count.getAlpha()!=0f)throw new AssertionError("Original split renders the late native unread badge outside the arrow card");
   } else {
    Map<String,Object> config=new HashMap<>();for(var k:MonetSettings.ALL_SETTINGS)config.put(k.id(),k.defaultValue());
    config.put(MonetSettings.ENABLED.id(),true);config.put(MonetSettings.SOURCE.id(),MonetSettings.CUSTOM);config.put(MonetSettings.SEED.id(),"#007F6E");
    MonetUiTheme.configure((Application)field(field(session,"delegate"),"app"),config);
    int nativeColor=((ColorDrawable)field(tree,"headerBackground")).getColor();
    int themed=MonetColorPolicy.map(nativeColor,MonetColorPolicy.Use.BACKGROUND,MonetPalette.custom(0xff007f6e,false),true,true,true,true);
    var bind=checks.getDeclaredMethod("nativeBackgroundOwner",tree.getClass());bind.setAccessible(true);Object owner=bind.invoke(null,tree);
    ((android.view.View)field(tree,"header")).setBackground(new ColorDrawable(themed));
    for(int entry=1;entry<=2;entry++) {
     call(session,"apply",tree);Object state=call(session,"state",tree);
     int actual=(Integer)field(field(state,"decoration"),"surfaceColor");
     System.out.printf("Original entry %d expected=%08x rendered=%08x native=%08x%n",entry,themed,actual,nativeColor);
     if(actual!=themed)throw new AssertionError("Original second entry lost Monet color after native background restore");
     var detach=checks.getDeclaredMethod("detached",android.view.View.class);detach.setAccessible(true);
     var main=android.os.Looper.class.getMethod("onMain",Runnable.class);
     main.invoke(null,(Runnable)()->{try {detach.invoke(null,field(tree,"root"));}catch(Exception e){throw new RuntimeException(e);}});
    }
    if(owner==null)throw new AssertionError();
   }
  } finally {((AutoCloseable)session).close();MonetUiTheme.clear();}
 }
}
'''
source = WORK / 'HeaderBeforeChecks.java'
source.write_text(code)
cp = ':'.join(map(str, [FIXTURE / 'platform', FIXTURE / 'tests', WORK, SDK,
    Path('/tmp/join-json-20240303.jar'), Path('/usr/lib/android-sdk/platforms/android-36/android.jar'),
    Path('/tmp/nice-stage2/api102.jar'), Path('/tmp/pl-kotlin-libs/kotlin-stdlib-2.4.0.jar')]))
subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(WORK), str(source)], check=True)
results = []
for case, expected in (('theme', 'Original second entry lost Monet color'), ('unread', 'Original split renders the late native unread badge')):
    command = ['java', '-ea', '-Djava.awt.headless=true', '-Dnice.install.source=' + str(ROOT / 'scripts/check_custom_balance.py'),
        '-Dnice.install.files=' + str(WORK / 'files'), '-cp', cp, 'com.nice.mm.runtime.HeaderBeforeChecks', case]
    result = subprocess.run(command, cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    with (EVIDENCE / ('before-' + case + '.log')).open('x') as log:
        log.write(result.stdout)
    assert result.returncode != 0 and expected in result.stdout, 'Negative control failed for an unrelated reason: ' + result.stdout
    results.append({'case': case, 'command': command, 'exit_code': result.returncode, 'expected_failure': expected})
    print(result.stdout, flush=True)
report = {'head': subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip(),
    'sdk': str(SDK), 'retained_source_stamp': str(STAMP), 'baseline_sources': baseline,
    'header_class_sha256': hashlib.sha256((SDK / 'com/nice/mm/runtime/host/floating/FloatingChatHeader.class').read_bytes()).hexdigest(),
    'boundary': 'Retained original SDK production classes; new explicit platform/host bodies; no current floating overlay, no ART/pixel claim',
    'results': results}
with (EVIDENCE / 'before-results.json').open('x') as stream:
    stream.write(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
print('PASS both original production failures reproduced independently', flush=True)
