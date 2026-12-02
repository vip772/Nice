"""Compile current friend-direct/statistics production and exercise real owners on JVM.

Requires a completed production Android/API102 SDK for unchanged dependencies.
Android/3180 calls are explicit doubles. No Gradle/APK, device, or user data.
"""
from pathlib import Path
import argparse
import ast
import hashlib
import json
import os
import subprocess
import tempfile
from floating_install_fixtures import extend as floating
from group_statistics_fixtures import extend as statistics
from friend_direct_fixtures import extend as friends

ROOT = Path(__file__).resolve().parents[1]
P = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'


def reply_ui_fixtures(fixtures):
    """Add only the Android text-input methods exercised by the production reply dialog."""
    f = dict(fixtures)

    def add(name: str, source: str) -> None:
        current = f[name]
        marker = current.rfind('}')
        if marker < 0:
            raise AssertionError(f'Fixture declaration is not a class body: {name}')
        f[name] = current[:marker] + source + current[marker:]

    add('android/view/View.java', '''
 public Object getWindowToken(){return this;}
 private boolean selected,saveEnabled=true;private int accessibilityLiveRegion;
 public boolean isSelected(){return selected;} public void setSelected(boolean value){selected=value;}
 public boolean isSaveEnabled(){return saveEnabled;} public void setSaveEnabled(boolean value){saveEnabled=value;}
 public void setAccessibilityLiveRegion(int value){accessibilityLiveRegion=value;}
 public static final int ACCESSIBILITY_LIVE_REGION_POLITE=1;
 ''')
    add('android/widget/TextView.java', '''
 private CharSequence hint;private int inputType,imeOptions,minLines;private android.text.InputFilter[] filters={};
 public CharSequence getHint(){return hint;} public void setHint(CharSequence value){hint=value;}
 public void setHintTextColor(int value){}
 public int getInputType(){return inputType;} public void setInputType(int value){inputType=value;}
 public int getImeOptions(){return imeOptions;} public void setImeOptions(int value){imeOptions=value;}
 public int getMinLines(){return minLines;} public void setMinLines(int value){minLines=value;}
 public android.text.InputFilter[] getFilters(){return filters;} public void setFilters(android.text.InputFilter[] value){filters=value;}
 public void addTextChangedListener(android.text.TextWatcher watcher){}
 ''')
    f['android/text/Editable.java'] = '''package android.text;
public interface Editable extends CharSequence {Editable replace(int start,int end,CharSequence text);void clear();}
'''
    f['android/text/TextWatcher.java'] = '''package android.text;
public interface TextWatcher {void beforeTextChanged(CharSequence value,int start,int count,int after);void onTextChanged(CharSequence value,int start,int before,int count);void afterTextChanged(Editable value);}
'''
    f['android/text/InputFilter.java'] = '''package android.text;
public interface InputFilter {final class LengthFilter implements InputFilter {public final int max;public LengthFilter(int value){max=value;}}
}
'''
    f['android/text/InputType.java'] = '''package android.text;
public final class InputType {public static final int TYPE_CLASS_TEXT=1,TYPE_TEXT_FLAG_MULTI_LINE=0x20000,TYPE_TEXT_FLAG_CAP_SENTENCES=0x4000;private InputType(){}}
'''
    f['android/view/inputmethod/EditorInfo.java'] = '''package android.view.inputmethod;
public final class EditorInfo {public static final int IME_FLAG_NO_EXTRACT_UI=0x10000000,IME_ACTION_NONE=1;private EditorInfo(){}}
'''
    f['android/view/inputmethod/InputMethodManager.java'] = '''package android.view.inputmethod;
public class InputMethodManager {public static final int SHOW_IMPLICIT=1;public boolean showSoftInput(android.view.View view,int flags){return true;}public boolean hideSoftInputFromWindow(Object token,int flags){return true;}}
'''
    f['android/widget/EditText.java'] = '''package android.widget;
public class EditText extends TextView {
 private final java.util.List<android.text.TextWatcher> watchers=new java.util.ArrayList<>();private String value="";private int start,end;
 public EditText(android.content.Context context){super(context);}
 @Override public void addTextChangedListener(android.text.TextWatcher watcher){watchers.add(watcher);}
 @Override public void setText(CharSequence text){String next=text==null?"":text.toString();for(var filter:getFilters())if(filter instanceof android.text.InputFilter.LengthFilter limit&&next.length()>limit.max)next=next.substring(0,limit.max);String previous=value;for(var watcher:watchers)watcher.beforeTextChanged(previous,0,previous.length(),next.length());value=next;start=end=value.length();for(var watcher:watchers)watcher.onTextChanged(value,0,previous.length(),value.length());for(var watcher:watchers)watcher.afterTextChanged(getText());}
 @Override public android.text.Editable getText(){return new android.text.Editable(){public int length(){return value.length();}public char charAt(int index){return value.charAt(index);}public CharSequence subSequence(int a,int b){return value.subSequence(a,b);}public String toString(){return value;}
  public android.text.Editable replace(int a,int b,CharSequence text){EditText.this.setText(value.substring(0,a)+text+value.substring(b));return this;}public void clear(){EditText.this.setText("");}};}
 public int getSelectionStart(){return start;}public int getSelectionEnd(){return end;}public void setSelection(int position){setSelection(position,position);}public void setSelection(int first,int last){start=Math.max(0,Math.min(value.length(),first));end=Math.max(0,Math.min(value.length(),last));}
}
'''
    f['android/widget/ScrollView.java'] = '''package android.widget;
public class ScrollView extends android.view.ViewGroup {private boolean fillViewport;public ScrollView(android.content.Context context){super(context);}public void setFillViewport(boolean value){fillViewport=value;}public boolean isFillViewport(){return fillViewport;}}
'''
    add('android/app/Dialog.java', 'public void setCanceledOnTouchOutside(boolean value){}')
    return f


def reply_native_fixtures(fixtures):
    """Reuse only native video declarations; keep every Nice owner as current production."""
    f = dict(fixtures)

    def add(name, text):
        source = f[name]
        at = source.rfind('}')
        f[name] = source[:at] + text + source[at:]

    video_source = ROOT / 'scripts/check_payment_video_runtime.py'
    video = next(ast.literal_eval(node.value) for node in ast.parse(video_source.read_text()).body
                 if isinstance(node, ast.Assign) and any(isinstance(target, ast.Name) and target.id == 'fixtures' for target in node.targets))
    for name in ('qs5/d2.java', 's61/d3.java', 's61/v2.java'):
        f[name] = video[name]
    add('qs5/d2.java', '''
 public static final java.util.List<d2> prepared=new java.util.concurrent.CopyOnWriteArrayList<>();
 public static volatile java.util.concurrent.CountDownLatch entered,release;
 private void friendPrepare(){
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Native video preparation must be worker");
  if(!new java.io.File(f).isFile()||!new java.io.File(g).isFile())throw new AssertionError("Native video consumes readable source/thumbnail");
  prepared.add(this);var signal=entered;var gate=release;if(signal!=null){entered=null;signal.countDown();if(gate!=null){boolean interrupted=false;for(;;)try{gate.await();break;}catch(InterruptedException error){interrupted=true;}if(interrupted)Thread.currentThread().interrupt();}}
 }
 private void friendComplete(){
  if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper())throw new AssertionError("Native video completion must be main");
  if(!new java.io.File(f).isFile())throw new AssertionError("Video source removed before native main consumption");
 }
 ''')
    f['qs5/d2.java'] = f['qs5/d2.java'].replace('public Object doInBackground(Object[] args){',
        'public Object doInBackground(Object[] args){friendPrepare();').replace('public void onPostExecute(Object result){',
        'public void onPostExecute(Object result){friendComplete();')
    f['android/os/ParcelFileDescriptor.java'] = '''package android.os;
public final class ParcelFileDescriptor implements java.io.Closeable,android.os.Parcelable {
 public static final int MODE_READ_ONLY=0x10000000;
 public static final java.util.concurrent.atomic.AtomicInteger opened=new java.util.concurrent.atomic.AtomicInteger();
 public static volatile java.util.concurrent.CountDownLatch readEntered,readRelease;
 private java.io.RandomAccessFile file;private ParcelFileDescriptor(java.io.File path)throws java.io.IOException {file=new java.io.RandomAccessFile(path,"r");opened.incrementAndGet();}
 public static ParcelFileDescriptor open(java.io.File path,int mode)throws java.io.IOException {if(mode!=MODE_READ_ONLY)throw new AssertionError("Read only");return new ParcelFileDescriptor(path);}
 public java.io.FileDescriptor getFileDescriptor()throws java.io.IOException {return file.getFD();}
 public int describeContents(){return 1;}public void writeToParcel(android.os.Parcel parcel,int flags){}
 public void close()throws java.io.IOException {if(file!=null){var prior=file;file=null;opened.decrementAndGet();prior.close();}}
 private static void friendBeforeRead()throws java.io.IOException {var signal=readEntered;var gate=readRelease;if(signal!=null){readEntered=null;signal.countDown();if(gate!=null){boolean interrupted=false;for(;;)try{gate.await();break;}catch(InterruptedException error){interrupted=true;}if(interrupted)Thread.currentThread().interrupt();}}}
 public static final class AutoCloseInputStream extends java.io.FileInputStream {
  private final ParcelFileDescriptor owner;public AutoCloseInputStream(ParcelFileDescriptor value)throws java.io.IOException{super(value.getFileDescriptor());owner=value;}
  @Override public int read()throws java.io.IOException{friendBeforeRead();return super.read();}
  @Override public int read(byte[] bytes,int offset,int length)throws java.io.IOException{friendBeforeRead();return super.read(bytes,offset,length);}
   @Override public int read(byte[] bytes)throws java.io.IOException{friendBeforeRead();return super.read(bytes);}

  @Override public void close()throws java.io.IOException{try{super.close();}finally{owner.close();}}
 }
}
'''
    f['android/media/MediaMetadataRetriever.java'] = '''package android.media;
public class MediaMetadataRetriever {public static final int METADATA_KEY_DURATION=9,OPTION_CLOSEST_SYNC=2;
 public void setDataSource(String path){if(!new java.io.File(path).isFile())throw new AssertionError("Missing media source");}
 public String extractMetadata(int key){return "1000";}public android.graphics.Bitmap getScaledFrameAtTime(long time,int option,int width,int height){return new android.graphics.Bitmap(width,height,0);}public void release(){}}
'''
    add('android/graphics/Bitmap.java', '''
 public enum CompressFormat {JPEG}
 public boolean compress(CompressFormat format,int quality,java.io.OutputStream output){try{output.write(1);return true;}catch(java.io.IOException failure){return false;}}
 ''')
    f['com/tencent/mm/modelbase/m1.java'] = 'package com.tencent.mm.modelbase;public class m1 {}'
    f['v51/r0.java'] = '''package v51;public class r0 extends com.tencent.mm.modelbase.m1 {
 public final String talker,text;public r0(String talker,String text,int type,int flags,long id,String source){this.talker=talker;this.text=text;}
 public r0(String talker,String text,int type,int flags,Object users,String source){this.talker=talker;this.text=text;}}
'''
    f['com/tencent/mm/modelbase/r1.java'] = '''package com.tencent.mm.modelbase;public class r1 {
 public static final java.util.List<m1> sent=new java.util.concurrent.CopyOnWriteArrayList<>();
 public static final java.util.concurrent.atomic.AtomicInteger attempts=new java.util.concurrent.atomic.AtomicInteger();
 public static volatile boolean failSend;public static volatile Runnable resolved;
 public static volatile java.util.concurrent.CountDownLatch entered,release;
 public boolean h(m1 request,int flags){if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Friend text dispatch must be worker");
  attempts.incrementAndGet();var signal=entered;var gate=release;if(signal!=null){entered=null;signal.countDown();if(gate!=null){boolean interrupted=false;for(;;)try{gate.await();break;}catch(InterruptedException error){interrupted=true;}if(interrupted)Thread.currentThread().interrupt();}}
  if(failSend)return false;sent.add(request);return true;}
 public void d(m1 request){sent.remove(request);}}
'''
    add('gp0/j1.java', '''
 public static com.tencent.mm.modelbase.r1 e(){var callback=com.tencent.mm.modelbase.r1.resolved;if(callback!=null){com.tencent.mm.modelbase.r1.resolved=null;callback.run();}return new com.tencent.mm.modelbase.r1();}
 ''')
    f['rn3/a1.java'] = 'package rn3;public interface a1 {}'
    f['b41/k7.java'] = 'package b41;public interface k7 {}'
    f['ph5/n0.java'] = '''package ph5;public class n0 {public static volatile Runnable resolved;
 public static Object c(Class type){var callback=resolved;if(callback!=null){resolved=null;callback.run();}return new qs5.v5();}}
'''
    f['qs5/v5.java'] = '''package qs5;public class v5 implements rn3.a1 {
 public static final java.util.List<String> recipients=new java.util.concurrent.CopyOnWriteArrayList<>(),paths=new java.util.concurrent.CopyOnWriteArrayList<>();
 public static volatile boolean fail;public static void reset(){recipients.clear();paths.clear();fail=false;}
 public void ij(android.content.Context context,String recipient,String path,int flags,String a,String b,b41.k7 callback){
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Native image dispatch must be worker");
  if(!new java.io.File(path).isFile())throw new AssertionError("Missing native image source");if(fail)throw new IllegalStateException("Native image refusal");
  recipients.add(recipient);paths.add(path);}}
'''
    return f


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True)
    parser.add_argument('--work', type=Path)
    parser.add_argument('--ui-only', action='store_true', help='Compile current roster/reply UI only; do not validate runtime integration')
    args = parser.parse_args()
    assert (args.sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file(), 'Completed production SDK required'
    source = ROOT / 'scripts/check_immersive_first_chat.py'
    prefix = []
    for node in ast.parse(source.read_text()).body:
        if isinstance(node, ast.FunctionDef) and node.name == 'sdk_inputs':
            break
        prefix.append(node)
    ns = {'__file__': str(source)}
    exec(compile(ast.Module(prefix, type_ignores=[]), str(source), 'exec'), ns)
    fixtures = reply_ui_fixtures(friends(statistics(floating(ns['fixtures']))))
    if not args.ui_only:
        fixtures = reply_native_fixtures(fixtures)
    assert not any(name.startswith('com/nice/') for name in fixtures), 'No Nice production substitutions'
    libs, deps = ns['libs'], ns['deps']
    java = list((ROOT / 'core/src/main/java').rglob('*.java'))
    java += [P / name for name in (
        'RuntimeServices.java', 'SharedChatBindings.java', 'SharedFloatingTargets.java', 'SharedEntryLifecycleTargets.java',
        'host/monet/MonetSurfaceHandoff.java', 'host/monet/MonetUiTheme.java', 'host/monet/MonetColorPolicy.java',
        'host/WindowStatusBarHandoff.java', 'host/WindowLayoutHandoff.java', 'host/HostDirectory.java', 'host/HostEnvironment.java',
        'host/groupstatistics/GroupStatisticsQuery.java', 'host/groupstatistics/GroupStatisticsStore.java',
        'platform/HostRecoverySignals.java', 'config/FriendDirectMediaProtocol.java',
        'host/payment/PaymentImageSender.java', 'host/payment/PaymentVideoSender.java',
        'features/floating/FloatingExtensionFeature.java',
        'features/floating/FloatingGroupStatisticsFeature.java', 'features/frienddirect/FriendDirectFeature.java')]
    java += sorted((P / 'host/frienddirect').glob('*.java'))
    kotlin = sorted((P / 'host/floating').glob('*.kt')) + sorted((P / 'host/frienddirect').glob('*.kt'))
    if args.ui_only:
        java = [P / 'host/frienddirect/FriendDirectQuery.java']
        kotlin = [P / 'host/frienddirect/FriendDirectDialog.kt', P / 'host/frienddirect/FriendDirectReplyDialog.kt']
    drivers = [ROOT / 'scripts/fixtures/floating/FloatingInstallerChecks.java',
               ROOT / 'scripts/fixtures/floating/FloatingNavigationOwner.java',
               ROOT / 'scripts/fixtures/friend-direct/FriendDirectRuntimeChecks.java']
    inputs = [*java, *kotlin, *drivers, Path(__file__), ROOT / 'scripts/friend_direct_fixtures.py',
              ROOT / 'scripts/group_statistics_fixtures.py', ROOT / 'scripts/floating_install_fixtures.py', source]
    if not args.ui_only:
        inputs.append(ROOT / 'scripts/check_payment_video_runtime.py')

    def hashes():
        return {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in inputs}

    def run(work):
        work.mkdir(parents=True, exist_ok=True)
        overlay, platform, tests = (work / name for name in ('current', 'platform', 'tests'))
        for folder in (overlay, platform, tests):
            assert not folder.exists() or not any(folder.iterdir()), 'Use fresh compiler outputs'
            folder.mkdir(parents=True, exist_ok=True)
        before = hashes()
        (work / 'inputs-before.json').write_text(json.dumps(before, indent=2) + '\n')
        result = {'returncode': None, 'sdk': str(args.sdk.resolve()), 'input_count': len(before), 'stages': {},
                  'production_substitutions': False, 'ui_only': args.ui_only, 'gradle': False, 'apk': False, 'device': False,
                  'boundary': 'Current SDK-compiled Nice production; Android/3180 doubles; not ART/R8/pixels/real decode/performance'}

        def execute(stage, command, timeout=120):
            log = work / (stage + '.log')
            try:
                with log.open('w') as output:
                    process = subprocess.run(command, stdout=output, stderr=subprocess.STDOUT, timeout=timeout)
                code = process.returncode
            except subprocess.TimeoutExpired:
                code = 124
            result['stages'][stage] = {'returncode': code, 'log': str(log)}
            if code:
                result['returncode'] = code
                (work / 'result.json').write_text(json.dumps(result, indent=2) + '\n')
                print(log.read_text()[-16000:], flush=True)
                raise SystemExit(code)
            print('PASS ' + stage + '; log=' + str(log), flush=True)

        cp = ':'.join(map(str, [overlay, args.sdk, *deps]))
        execute('compile-kotlin', ['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                                  'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
                                  '-Xfriend-paths=' + str(args.sdk), '-classpath', cp, '-d', str(overlay), *map(str, kotlin + java)])
        execute('compile-java', ['javac', '--release', '17', '-cp', cp, '-d', str(overlay), *map(str, java)])
        paths = []
        for name, text in fixtures.items():
            path = platform / 'sources' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            paths.append(path)
        runtime_cp = ':'.join(map(str, [platform, tests, overlay, args.sdk,
                                        Path(os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')), *deps]))
        execute('compile-platform', ['javac', '--release', '17', '-cp', runtime_cp, '-d', str(platform), *map(str, paths)])
        execute('compile-tests', ['javac', '--release', '17', '-cp', runtime_cp, '-d', str(tests), *map(str, drivers)])
        execute('runtime', ['java', '-ea', '-Djava.awt.headless=true',
                            '-Dnice.install.source=' + str(ROOT / 'scripts/check_custom_balance.py'),
                            '-Dnice.install.files=' + str(work / 'files'), '-cp', runtime_cp,
                            'com.nice.mm.runtime.FriendDirectRuntimeChecks', *(['ui'] if args.ui_only else [])])
        after = hashes()
        result['changed_inputs'] = [name for name in before if before[name] != after[name]]
        result['returncode'] = 0 if before == after else 1
        (work / 'result.json').write_text(json.dumps(result, indent=2) + '\n')
        assert before == after, 'Current production/checker inputs changed during regression'
        (work / 'inputs.json').write_text(json.dumps(before, indent=2) + '\n')
        print('PASS ' + ('current roster/reply UI only' if args.ui_only else 'actual friend-direct/statistics owners, touch, paging and cleanup') + '; JVM boundaries only', flush=True)

    if args.work:
        run(args.work)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-friend-direct-runtime-') as temporary:
            run(Path(temporary))


if __name__ == '__main__':
    main()
