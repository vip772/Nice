"""Voice extension production installers and shared consumers on explicit JVM host doubles.
Requires the current complete SDK receipt; no Gradle/APK, native codec or device execution.
"""
import argparse
from pathlib import Path
import os
import subprocess
import check_forward as forward

ROOT = Path(__file__).resolve().parents[1]

def extend(fixtures):
    fixtures = dict(fixtures)
    key = 'android/content/Context.java'
    fixtures[key] = fixtures[key].replace('return new android.content.ClipboardManager();',
        'return name.equals("connectivity") ? new android.net.ConnectivityManager() : new android.content.ClipboardManager();')
    fixtures['android/net/ConnectivityManager.java'] = '''package android.net;
public class ConnectivityManager { public static boolean online=true;
 public NetworkInfo getActiveNetworkInfo(){return new NetworkInfo();} }'''
    fixtures['android/net/NetworkInfo.java'] = '''package android.net;
public class NetworkInfo {public boolean isConnected(){return ConnectivityManager.online;}}'''
    key = 'android/view/View.java'
    fixtures[key] = fixtures[key].replace('public class View implements ViewParent {',
        'public class View implements ViewParent {public boolean focused=true;public boolean hasWindowFocus(){return focused;}')
    key = 'com/tencent/mm/storage/e9.java'
    fixtures[key] = fixtures[key].replace('public class e9 {',
        'public class e9 extends im.c8 {public boolean converted,downloaded=true;public boolean Z1(){return converted;}')
    fixtures['im/c8.java'] = '''package im;public class c8 {
 public long getMsgId(){return ((com.tencent.mm.storage.e9)this).field_msgId;}
 public int z0(){return ((com.tencent.mm.storage.e9)this).field_isSend;} }'''
    fixtures['hn5/a.java'] = 'package hn5;public class a {public com.tencent.mm.storage.e9 b;}'
    fixtures['am5/d.java'] = 'package am5;public class d {public hn5.a d=new hn5.a();}'
    fixtures['gk5/d.java'] = 'package gk5;public class d {public com.tencent.mm.ui.chatting.manager.c c=new com.tencent.mm.ui.chatting.manager.c();}'
    fixtures['ak5/l2.java'] = 'package ak5;public interface l2 {}'
    fixtures['com/tencent/mm/ui/chatting/manager/c.java'] = '''package com.tencent.mm.ui.chatting.manager;
public class c {public final com.tencent.mm.ui.chatting.component.vo component=new com.tencent.mm.ui.chatting.component.vo();
 public Object a(Class<?> contract){if(contract!=ak5.l2.class)throw new AssertionError();return component;} }'''
    fixtures['com/tencent/mm/ui/chatting/component/vo.java'] = '''package com.tencent.mm.ui.chatting.component;
public class vo implements ak5.l2 {public final java.util.List<Long> calls=new java.util.ArrayList<>();public boolean queued;
 public boolean y0(long id){return queued;}
 public void b(com.tencent.mm.storage.e9 m,boolean automatic,int a,int b,int c){
  if(!automatic||a!=0||b!=0||c!=0)throw new AssertionError("Native arguments changed");calls.add(m.field_msgId);} }'''
    fixtures['com/tencent/mm/ui/chatting/viewitems/nq.java'] = '''package com.tencent.mm.ui.chatting.viewitems;
public class nq {public static boolean o(com.tencent.mm.storage.e9 m){return m.downloaded;} }'''
    fixtures['com/tencent/mm/ui/chatting/viewitems/bq.java'] = '''package com.tencent.mm.ui.chatting.viewitems;
public class bq {public void n(h0 holder,gk5.d chat,am5.d message,String name){} }'''
    key = 'android/os/ParcelFileDescriptor.java'
    fixtures[key] = fixtures[key].replace('public void close()throws java.io.IOException {',
        'public static boolean failClose;public void close()throws java.io.IOException {if(failClose)throw new java.io.IOException("close fixture");')
    key = 'wb0/b.java'
    fixtures[key] = fixtures[key].replace('public class b implements rn3.u0 {',
        '''public class b implements rn3.u0 {
 public static java.util.concurrent.CountDownLatch entered,release;
 private static void block(){if(entered==null)return;entered.countDown();boolean interrupted=false;
  while(true)try{release.await();break;}catch(InterruptedException e){interrupted=true;}
  if(interrupted)Thread.currentThread().interrupt();}''').replace(
        'if(write)throw new AssertionError("Read only");', 'block();if(write)throw new AssertionError("Read only");')
    fixtures['com/nice/mm/runtime/VoiceExtensionRuntimeChecks.java'] = (
        ROOT/'scripts/fixtures/voice/VoiceExtensionRuntimeChecks.java').read_text()
    fixtures['com/nice/mm/runtime/FakeVoiceDurationRuntimeChecks.java'] = (
        ROOT/'scripts/fixtures/voice/FakeVoiceDurationRuntimeChecks.java').read_text()
    key = 'com/tencent/mm/ui/chatting/component/n5.java'
    fixtures[key] = fixtures[key].replace('public java.util.List d;',
        'public n5(){} public n5(l5 parent,java.util.List messages,ck5.j menu,android.view.View view){g=parent;d=messages;} public java.util.List d;')
    key = 'com/tencent/mm/ui/chatting/component/m5.java'
    fixtures[key] = fixtures[key].replace('public class m5 {',
        'public class m5 {public l5 d;public m5(){}public m5(l5 parent){d=parent;}')
    fixtures['ck5/j.java'] = 'package ck5;public class j {}'
    fixtures['v61/o.java'] = fixtures['v61/o.java'].replace('public static boolean cdn;',
        'public static Runnable created;public static boolean cdn;').replace('v61.d1.order.add("normal");',
        'v61.d1.order.add("normal");if(created!=null)created.run();').replace('v61.d1.order.add("cdn");',
        'v61.d1.order.add("cdn");if(created!=null)created.run();')
    fixtures['me/yun/silk/SilkCodec.java'] = '''package me.yun.silk;
public class SilkCodec {
 public int getFileType(String path){return path.endsWith(".mp3")?2:path.endsWith(".silk")?1:0;}
 public long getDuration(String path){return 2000;}
 public int silkToMp3(String input,String output,int rate){return copy(input,output);}
 public int silkToPcm(String input,String output,int rate){return copy(input,output);}
 public int pcmToSilk(String input,String output,int a,int b,int channels){return copy(input,output);}
 public static int copy(String input,String output){try{java.nio.file.Files.copy(java.nio.file.Path.of(input),java.nio.file.Path.of(output),java.nio.file.StandardCopyOption.REPLACE_EXISTING);return 0;}catch(Exception e){return -1;}}
}'''
    fixtures['me/yun/silk/AacCodec.java'] = '''package me.yun.silk;public class AacCodec {
 public static int autoToSilkCompat(String input,String output,SilkCodec codec,int rate){return SilkCodec.copy(input,output);}}
'''
    fixtures['com/nice/mm/runtime/VoiceTransferRuntimeChecks.java'] = (
        ROOT/'scripts/fixtures/voice/VoiceTransferRuntimeChecks.java').read_text()
    fixtures['fixture/DensityHooks.java'] = (ROOT/'scripts/fixtures/dpi/DensityHooks.java').read_text()
    return fixtures

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True)
    parser.add_argument('--work', type=Path, required=True)
    args = parser.parse_args()
    if args.work.exists() and any(args.work.iterdir()):
        parser.error('--work must be fresh')
    args.work.mkdir(parents=True, exist_ok=True)
    forward.fixtures = extend(forward.fixtures)
    forward.run(args.work, args.sdk)
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    cp = ':'.join(map(str, [xml, Path(os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')),
                            args.work, args.sdk, *forward.deps]))
    subprocess.run(['java', '-Dnice.install.source='+str(forward.source),
                    '-Dnice.install.files='+str(args.work/'host-files'),
                    '-Dnice.profile.files='+str(args.work/'profile-files'), '-Dnice.plugin.test.files='+str(args.work/'plugin-files'), '-cp', cp,
                    'com.nice.mm.runtime.VoiceExtensionRuntimeChecks'], check=True, timeout=120)
    subprocess.run(['java', '-Dnice.install.source='+str(forward.source),
                    '-Dnice.install.files='+str(args.work/'host-files'),
                    '-Dnice.profile.files='+str(args.work/'profile-files'), '-Dnice.plugin.test.files='+str(args.work/'plugin-files'), '-cp', cp,
                    'com.nice.mm.runtime.FakeVoiceDurationRuntimeChecks'], check=True, timeout=120)
    subprocess.run(['java', '-Dnice.install.source='+str(forward.source),
                    '-Dnice.install.files='+str(args.work/'host-files'),
                    '-Dnice.profile.files='+str(args.work/'profile-files'), '-Dnice.plugin.test.files='+str(args.work/'plugin-files'), '-cp', cp,
                    'com.nice.mm.runtime.VoiceTransferRuntimeChecks'], check=True, timeout=120)
    print('PASS voice extension and all forward bridge consumers; JVM doubles, no ART/codec/UI/performance acceptance')
if __name__ == '__main__':
    main()
