"""Voice extension production installers and shared consumers on explicit JVM host doubles.
Requires the current complete SDK receipt; no Gradle/APK, native codec or device execution.
"""
import argparse
from pathlib import Path
import os
import subprocess
import check_forward as forward
from sdk_validation import load_sdk

ROOT = Path(__file__).resolve().parents[1]

def extend(fixtures):
    fixtures = dict(fixtures)
    # Expose the real requested delay. Tests advance the existing delayed queue explicitly.
    handler = 'android/os/Handler.java'
    fixtures[handler] = fixtures[handler].replace('public boolean postDelayed(Runnable action,long delay){', '''
        private static volatile long lastDelay;
        public static Runnable onlyTimer(long expected) {
            return delayed.size()==1 && lastDelay==expected ? delayed.get(0) : null;
        }
        public boolean postDelayed(Runnable action,long delay){
            if(delay>0)lastDelay=delay;''')
    fixtures['bm/y0.java'] = 'package bm; public final class y0 { public boolean stop(){return true;} public long c(){return 17;} }'
    key = 'android/content/Intent.java'
    fixtures[key] = fixtures[key].replace('public String className;', 'public String className;public int flags;'
        'public static final int FLAG_ACTIVITY_NO_ANIMATION=0x10000;').replace(
        'addFlags(int flags){return this;}', 'addFlags(int flags){this.flags|=flags;return this;}')
    key = 'android/os/Looper.java'
    fixtures[key] = fixtures[key].replace('private static final Looper MAIN=',
        'private static final Thread MAIN_THREAD=Thread.currentThread(); public Thread getThread(){return MAIN_THREAD;}'
        'private static final Looper MAIN=')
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
    fixtures.setdefault('com/tencent/mm/ui/chatting/viewitems/ps.java',
        '''package com.tencent.mm.ui.chatting.viewitems;public class ps {
 public am5.d a;public ps(){}public ps(com.tencent.mm.storage.e9 message){a=new am5.d();a.d.b=message;}
 public com.tencent.mm.storage.e9 c(){return a==null?null:a.d.b;}}''')
    key = 'com/tencent/mm/ui/chatting/viewitems/bq.java'
    fixtures[key] = fixtures[key].replace('public class bq {',
        'public class bq {public boolean T(android.view.View v,gk5.d c,com.tencent.mm.storage.e9 m){return true;}')
    fixtures['com/tencent/mm/ui/chatting/viewitems/iq.java'] = fixtures[key].replace('class bq', 'class iq')
    key = 'com/tencent/mm/storage/e9.java'
    if 'field_createTime' not in fixtures[key]:
        fixtures[key] = fixtures[key].replace('public boolean converted', 'public long field_createTime;public boolean converted')
    key = 'android/content/ContentValues.java'
    fixtures[key] = fixtures[key].replace('public class ContentValues extends java.util.HashMap<String,Object>{',
        'public class ContentValues extends java.util.HashMap<String,Object>{'
        'public Long getAsLong(String k){Object v=get(k);return v==null?null:Long.valueOf(v.toString());}')
    key = 'android/os/Bundle.java'
    fixtures[key] = fixtures[key].replace('public class Bundle extends BaseBundle implements Parcelable {', '''public class Bundle extends BaseBundle implements Parcelable {
 public void putBundle(String k,Bundle v){values.put(k,v);}
 public Bundle getBundle(String k){return (Bundle)values.get(k);}
''')
    fixtures['android/media/MediaExtractor.java'] = '''package android.media;
import java.io.*;import java.nio.charset.StandardCharsets;
public class MediaExtractor {
 private MediaFormat track;
 public void setDataSource(FileDescriptor fd)throws IOException {
  String header = new String(new FileInputStream(fd).readNBytes(12), StandardCharsets.US_ASCII);
  if(header.startsWith("ID3")) track = new MediaFormat("audio/mpeg",46900000L,24000);
  else if(header.startsWith("#!AMR")) track = new MediaFormat("audio/3gpp",2320000L,8000);
  else throw new IOException("unrecognized fixture media");
 }
 public MediaFormat getTrackFormat(int index){return track;}
 public int getTrackCount(){return track==null?0:1;}
 public void release(){}
}'''
    fixtures['android/media/MediaFormat.java'] = '''package android.media;
public class MediaFormat {
 public static final String KEY_MIME="mime",KEY_DURATION="durationUs",KEY_SAMPLE_RATE="sample-rate";
 private final String mime;private final long duration;private final int rate;
 public MediaFormat(String mime,long duration,int rate){this.mime=mime;this.duration=duration;this.rate=rate;}
 public boolean containsKey(String k){return true;}
 public String getString(String k){return mime;}
 public long getLong(String k){return duration;}
 public int getInteger(String k){return rate;}
}'''
    fixtures['android/media/PlaybackParams.java'] = """package android.media;
public class PlaybackParams {
 private float speed=1f; public PlaybackParams allowDefaults(){return this;}
 public PlaybackParams setSpeed(float speed){this.speed=speed;return this;}
 public float getSpeed(){return speed;}
}"""
    fixtures['android/media/AudioAttributes.java'] = """package android.media;
public class AudioAttributes {
 public static class Builder {
  public Builder setUsage(int value){return this;}
  public Builder setContentType(int value){return this;}
  public AudioAttributes build(){return new AudioAttributes();}
 }
}"""
    fixtures['android/media/MediaPlayer.java'] = """package android.media;
public class MediaPlayer {
 public static volatile MediaPlayer last;
 public int prepareCalls,starts,speedStarts,pauses,position,positionReads; public boolean released,rejectSpeed; public float speed=1f;
 public MediaPlayer(){last=this;}
 public String url; public byte[] header; public java.io.FileDescriptor descriptor;
 public void setAudioAttributes(AudioAttributes value){}
 public void setDataSource(String value){url=value;}
 public void setDataSource(java.io.FileDescriptor descriptor)throws java.io.IOException {
  if(!descriptor.valid())throw new java.io.IOException("closed descriptor");
  this.descriptor=descriptor;
  header=new java.io.FileInputStream(descriptor).readNBytes(3);
 }
 public interface OnPreparedListener{void onPrepared(MediaPlayer p);}
 public interface OnCompletionListener{void onCompletion(MediaPlayer p);}
 public interface OnErrorListener{boolean onError(MediaPlayer p,int what,int extra);}
 private OnPreparedListener prepared; private OnCompletionListener completed;
 public void setOnPreparedListener(OnPreparedListener listener){prepared=listener;}
 public void setOnCompletionListener(OnCompletionListener listener){completed=listener;}
 public void completePlayback(){completed.onCompletion(this);}
 private OnErrorListener error;
 public void setOnErrorListener(OnErrorListener listener){error=listener;}
 public boolean failPlayback(){return error.onError(this,1,0);}
 public void prepareAsync(){prepareCalls++;} public void completePreparation(){prepared.onPrepared(this);}
 public int getDuration(){return 2320;} public int getCurrentPosition(){positionReads++;return position;}
 public void start(){starts++;} public void pause(){pauses++;} public void seekTo(int value){position=value;}
 public boolean failRelease;
 public void release(){if(failRelease)throw new IllegalStateException("release fixture");released=true;}
 public PlaybackParams getPlaybackParams(){return new PlaybackParams().setSpeed(speed);}
 public void setPlaybackParams(PlaybackParams params){if(rejectSpeed)throw new IllegalArgumentException();speed=params.getSpeed();speedStarts++;}
}"""
    fixtures['com/nice/mm/runtime/ForwardVoicePlayerChecks.java'] = (
        ROOT/'scripts/fixtures/voice/ForwardVoicePlayerChecks.java').read_text()
    for suite in ('VoicePlaybackChecks', 'VoicePlaybackActionChecks'):
        fixtures[f'com/nice/mm/runtime/{suite}.java'] = (ROOT/f'scripts/fixtures/voice/{suite}.java').read_text()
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
 public static volatile boolean unavailable;
 public static long duration=2000;
 public static SilkCodec open(){if(unavailable)throw new UnsatisfiedLinkError("codec fixture");return new SilkCodec();}
 public int getFileType(String path){return path.endsWith(".mp3")?2:path.endsWith(".silk")?1:0;}
 // The legacy native type gate misses 03; conversions search for magic independently.
 public long getDuration(String path){
    try(var input=new java.io.FileInputStream(path)){return input.read()==3?0:duration;}
    catch(Exception e){return 0;}
 }
 public static volatile java.util.concurrent.CountDownLatch converting,finishConversion;
 public static volatile int frames;
 public static final java.util.concurrent.atomic.AtomicInteger timedPackets=new java.util.concurrent.atomic.AtomicInteger(),
        conversions=new java.util.concurrent.atomic.AtomicInteger();
 public int packetFrames(byte[] packet,int length){timedPackets.incrementAndGet();return frames;}
 public int silkToMp3(String input,String output,int rate){
    try {
      if(converting!=null){conversions.incrementAndGet();converting.countDown();
        if(!finishConversion.await(8,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("codec test timeout");}
      byte[] bytes=java.nio.file.Files.readAllBytes(java.nio.file.Path.of(input));
      if(bytes.length>3&&(bytes[0]=='#'||bytes[0]==2||bytes[0]==3)) {
        java.nio.file.Files.writeString(java.nio.file.Path.of(output),"ID3 converted-by-codec-fixture");return 0;
      }
      return copy(input,output);
    } catch(Exception e) {return -1;}
  }
 public static boolean observe, failDecode, failPanel;
 public static int panelWrites;
 public static int reads, writes, inputHz;
 public static byte[] encodedPcm;
 public static byte[] signal(int size){
   var bytes=java.nio.ByteBuffer.allocate(size).order(java.nio.ByteOrder.LITTLE_ENDIAN);
   while(bytes.hasRemaining())bytes.putShort((short)(10000*Math.sin(.13*bytes.position())));
   return bytes.array();
 }
 public int silkToPcm(String input,String output,int rate){
   if(!observe)return copy(input,output);
   reads++;
   if(failDecode || rate!=24000)return -1;
   try {
     byte[] data=java.nio.file.Files.readAllBytes(java.nio.file.Path.of(input));
     if(data[0]!=2)return -1;
     int packets=0;
     for(int p=10; p<data.length;) {
       int size=(data[p]&255) | (data[p+1]&255)<<8; p+=2;
       if(size==65535) break;
       if(p+size>data.length) return -1;
       p+=size; packets++;
     }
     java.nio.file.Files.write(java.nio.file.Path.of(output),signal(packets*960));
     return 0;
   } catch(Exception e){return -1;}
 }
 public int pcmToPanelSilk(String input,String output,int hz,int limit,java.util.function.BooleanSupplier active){
   panelWrites++;
   if(failPanel || !active.getAsBoolean() || limit!=10485760)return -1;
   if(pcmToSilk(input,output,24000,hz,1)!=0)return -1;
   try{
     var path=java.nio.file.Path.of(output);
     byte[] data=java.util.Arrays.copyOf(java.nio.file.Files.readAllBytes(path),174);
     data[10]=(byte)160;data[172]=data[173]=(byte)255;
     java.nio.file.Files.write(path,data);return 0;
   }catch(Exception e){return -1;}
 }
 public int pcmToSilk(String input,String output,int a,int b,int channels){
   if(!output.endsWith("normalized.silk"))return copy(input,output);
   if(observe){
     if(a!=24000 || channels!=1)return -1;
     try {encodedPcm=java.nio.file.Files.readAllBytes(java.nio.file.Path.of(input));}
     catch(Exception e){return -1;}
     writes++; inputHz=b;
   }
   try { java.nio.file.Files.write(java.nio.file.Path.of(output),
       new byte[]{2,'#','!','S','I','L','K','_','V','3',4,0,(byte)0x88,0,0,0});return 0; }
   catch(Exception e){return -1;}
 }
 public static int copy(String input,String output){try{java.nio.file.Files.copy(java.nio.file.Path.of(input),java.nio.file.Path.of(output),java.nio.file.StandardCopyOption.REPLACE_EXISTING);return 0;}catch(Exception e){return -1;}}
}'''
    fixtures['me/yun/silk/AacCodec.java'] = '''package me.yun.silk;public class AacCodec {
 public static int autoToSilkCompat(String input,String output,SilkCodec codec,int rate){return SilkCodec.copy(input,output);}
 public static class PcmDecodeResult {
   private final int code; PcmDecodeResult(int code){this.code=code;}
   public int getCode(){return code;} public int getSampleRate(){return OwnedMonoDecoder.sampleRate;}
 }
 public static final class OwnedMonoDecoder implements AutoCloseable {
   public static int sampleRate=8000;
   public long getAudioBytes(){return 320;}
   public static volatile boolean failClose;
   public static volatile Runnable afterPcm;
   public static volatile int closed;
   public PcmDecodeResult decode(String input,String pcm,long limit,java.util.function.BooleanSupplier active){
     if(!active.getAsBoolean())return new PcmDecodeResult(-804);
     var result=decodeVoiceToMonoPcm(input,pcm,limit);
     var hook=afterPcm;
     if(hook!=null)hook.run();
     return active.getAsBoolean()?result:new PcmDecodeResult(-804);
   }
   public void close(){if(failClose)throw new IllegalStateException("decoder close fixture");closed++;}
 }
 public static PcmDecodeResult decodeVoiceToMonoPcm(String input,String pcm,long limit){
   if(limit<320)return new PcmDecodeResult(-803);
   try{java.nio.file.Files.write(java.nio.file.Path.of(pcm),SilkCodec.observe ? SilkCodec.signal(320) : new byte[320]);return new PcmDecodeResult(0);}
   catch(Exception e){return new PcmDecodeResult(-804);}
 }}
'''
    fixtures['com/nice/mm/runtime/VoiceTransferRuntimeChecks.java'] = (
        ROOT/'scripts/fixtures/voice/VoiceTransferRuntimeChecks.java').read_text()
    fixtures['fixture/DensityHooks.java'] = (ROOT/'scripts/fixtures/dpi/DensityHooks.java').read_text()
    # WeChat 3180 b41.y1.u() can throw the account gate's exact exception before config storage is available.
    fixtures['b41/c.java'] = 'package b41;public final class c extends RuntimeException {}'
    key = 'b41/y1.java'
    fixtures[key] = fixtures[key].replace('public static String u(){return current;}',
        'public static volatile RuntimeException failure;public static String u(){'
        'RuntimeException pending=failure;if(pending!=null)throw pending;return current;}')
    return fixtures

def check_stable_playback_surface():
    panel = (ROOT/'app/src/main/java/com/nice/mm/VoicePlaybackPanel.kt').read_text()
    screen = (ROOT/'app/src/main/java/com/nice/mm/ForwardActivity.kt').read_text()
    assert 'val actionBusy = busy && player.prepared' in panel
    assert 'val message = if (busy && !actionBusy) "" else status' in panel
    assert 'if (actionBusy) LinearProgressIndicator' in panel and 'player.loaded' not in panel
    assert 'PlaybackDurationStatus(if (comparable) mismatch else null)' in panel
    assert 'minLines = 1, maxLines = 1' in panel and 'null -> Color.Transparent' in panel
    assert 'Icons.Filled.Check' in panel and 'tint = Color.White' in panel and 'Icons.Filled.Warning' in panel
    assert 'Text("关闭")' not in panel and 'Text("保存")' in panel and 'Text("转发")' in panel
    assert 'BackHandler { closeSurface() }' in screen and 'onClick = { closeSurface() }' in screen
    close = screen.split('private fun closeSurface()', 1)[1].split('private fun release()', 1)[0]
    assert 'if (options.editing)' in close and 'options.takeover && options.floating' in close
    assert 'voice.prepared && session.check()' in close and 'FloatingVoiceSession.transfer' in close and 'finish()' in close
    assert 'if (!handedOff) voice.close()' in screen and 'if (!handedOff) voice.visible(false)' in screen
    page = (ROOT/'app/src/main/java/com/nice/mm/ui/VoiceExtensionPage.kt').read_text()
    assert 'VoicePlaybackTakeoverSettings.ENABLED' not in page and 'FeatureSwitchCard(VoicePreviewSettings.TITLE' in page
    menu = (ROOT/'app/src/main/java/com/nice/mm/VoicePlaybackOptions.kt').read_text()
    assert 'if (options.floating)' in menu and 'selectableGroup()' in menu and 'role = Role.RadioButton' in menu
    assert '悬浮图标' in menu and '悬浮胶囊' in menu and 'Takeover.STYLE.id()' in menu
    assert '原神启动' in menu and 'FloatingVoiceBallet.read(it, true)' in menu and 'Takeover.styleIn(values)' in menu
    assert menu.count('StyleCard(Modifier.') == 3 and 'FloatingVoiceDog' not in menu
    assert (ROOT / 'app/src/main/assets/nice/voice/ballet.nvb').is_file()
    assert 'store.updateAll(Takeover.styleUpdate(' in menu and menu.count('SampleClose(') == 3
    assert 'private var failed by mutableStateOf(false)' in screen and '(!playbackWindow || ready || failed)' in screen
    assert 'ready && voicePreviewOnly && voiceBusy && voiceInfo == null' in screen
    assert '!switchingPage && !waitingForInfo &&' in screen and 'voiceInfo = null; voice.clear()' in screen
    assert 'PlaybackTransport(player, actual,' in panel and 'player.duration.takeIf { it > 0 } ?: sourceMs' in panel
    transport = panel.split('private fun PlaybackTransport(', 1)[1].split('private val voiceBeatProfile', 1)[0]
    assert 'heightIn(min = 52.dp)' in transport and 'shape = MaterialTheme.shapes.small' in transport
    playing_gate = transport.split('if (player.playing) {', 1)[1].split('                }\n                Row', 1)[0]
    assert 'VoicePlaybackBeat(' in playing_gate and 'Text("波形不可用"' in playing_gate
    assert transport.count('VoicePlaybackBeat(') == 1 and 'Canvas(' not in transport
    beat = panel.split('private fun VoicePlaybackBeat(', 1)[1].split('private fun SeekTrack(', 1)[0]
    assert 'player.waveformPosition(' in beat and 'val x = (index + .5f) * step' in beat
    assert 'Offset(x, center - half), Offset(x, center + half)' in beat
    print('PASS playback source contract: playing-only fixed-axis beat without idle space; duration, actions and dismissal preserved')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True)
    parser.add_argument('--work', type=Path, required=True)
    args = parser.parse_args()
    check_stable_playback_surface()
    if args.work.exists() and any(args.work.iterdir()):
        parser.error('--work must be fresh')
    sdk, dependencies = load_sdk(args.sdk.resolve().parent)
    if sdk.resolve() != args.sdk.resolve():
        parser.error('--sdk does not match the production SDK receipt')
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
    subprocess.run(['java', '-Dnice.install.source='+str(forward.source),
                    '-Dnice.install.files='+str(args.work/'host-files'), '-cp', cp,
                    'com.nice.mm.runtime.VoicePlaybackChecks'], check=True, timeout=120)
    subprocess.run(['java', '-Dnice.install.source='+str(forward.source),
                    '-Dnice.install.files='+str(args.work/'host-files'), '-cp', cp,
                    'com.nice.mm.runtime.VoicePlaybackActionChecks'], check=True, timeout=120)
    player_cp = cp + ':' + ':'.join(map(str, dependencies))
    subprocess.run(['java', '-Dnice.install.files='+str(args.work/'host-files'), '-cp', player_cp,
                    'com.nice.mm.runtime.ForwardVoicePlayerChecks'], check=True, timeout=30)
    print('PASS voice extension and all forward bridge consumers; JVM doubles, no ART/codec/UI/performance acceptance')
if __name__ == '__main__':
    main()
