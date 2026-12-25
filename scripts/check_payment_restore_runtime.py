"""Run real ConfigStore/MediaStore/archive with explicit Android disk/SQLite doubles."""
from pathlib import Path
import os, tempfile, subprocess
from bubble_image_fixtures import SOURCES as BUBBLE_IMAGES
root=Path(__file__).resolve().parents[1]
fixtures={
'android/net/Uri.java':'''package android.net;public class Uri {public static Uri parse(String s){return new Uri();}public Uri buildUpon(){return this;}public Uri path(String s){return this;}public Uri appendPath(String s){return this;}public Uri build(){return this;}}''',
'android/os/Looper.java':'''package android.os;public class Looper {public static Looper myLooper(){return null;}public static Looper getMainLooper(){return new Looper();}}''',
'android/os/Bundle.java':'''package android.os;public class Bundle {private final java.util.Map<String,Object> values=new java.util.HashMap<>();public void putString(String k,String v){values.put(k,v);}public String getString(String k){return (String)values.get(k);}public String getString(String k,String d){return values.containsKey(k)?(String)values.get(k):d;}public void putByteArray(String k,byte[] v){values.put(k,v);}public byte[] getByteArray(String k){return (byte[])values.get(k);}public void putBoolean(String k,boolean v){values.put(k,v);}public boolean getBoolean(String k){return Boolean.TRUE.equals(values.get(k));}public void putInt(String k,int v){values.put(k,v);}public int getInt(String k){Object v=values.get(k);return v instanceof Number n?n.intValue():0;}public void putLong(String k,long v){values.put(k,v);}public long getLong(String k){Object v=values.get(k);return v instanceof Number n?n.longValue():0L;}public void putBundle(String k,Bundle v){values.put(k,v);}public Bundle getBundle(String k){return (Bundle)values.get(k);}public Object get(String k){return values.get(k);}public boolean containsKey(String k){return values.containsKey(k);}public java.util.Set<String> keySet(){return values.keySet();}public int size(){return values.size();}public boolean isEmpty(){return values.isEmpty();}}''',
'android/database/sqlite/SQLiteException.java':'''package android.database.sqlite;public class SQLiteException extends RuntimeException {public SQLiteException(){}}''',


'android/os/ParcelFileDescriptor.java':'''package android.os;public class ParcelFileDescriptor {public static final int MODE_READ_ONLY=1;public static ParcelFileDescriptor open(java.io.File f,int m){return new ParcelFileDescriptor();}}''',
'android/content/Context.java':'''package android.content;public class Context {final java.io.File root;public Context(java.io.File f){root=f;f.mkdirs();}public Context getApplicationContext(){return this;}public android.content.pm.PackageManager getPackageManager(){return new android.content.pm.PackageManager();}public java.io.File getFilesDir(){return root;}public java.io.File getCacheDir(){java.io.File f=new java.io.File(root,"cache");f.mkdirs();return f;}public java.io.File getDatabasePath(String n){return new java.io.File(root,n);}public ContentResolver getContentResolver(){return new ContentResolver();}}''',
'android/content/ContentResolver.java':'''package android.content;public class ContentResolver {public java.io.InputStream openInputStream(android.net.Uri u){return null;}public void notifyChange(android.net.Uri u,Object o){}}''',
'android/util/AtomicFile.java':'''package android.util;import java.io.*;import java.nio.file.*;public class AtomicFile {public static volatile boolean fail;final File f;public AtomicFile(File f){this.f=f;}public File getBaseFile(){return f;}public InputStream openRead()throws IOException{return new FileInputStream(f);}public FileOutputStream startWrite()throws IOException{if(fail)throw new IOException("injected");return new FileOutputStream(f+".new");}public void finishWrite(FileOutputStream o)throws IOException{o.close();Files.move(Path.of(f+".new"),f.toPath(),StandardCopyOption.REPLACE_EXISTING);}public void failWrite(FileOutputStream o)throws IOException{o.close();Files.deleteIfExists(Path.of(f+".new"));}public void delete(){f.delete();}}''',
'com/nice/mm/runtime/config/RuntimeDiagnostics.java':'''package com.nice.mm.runtime.config;public class RuntimeDiagnostics {public RuntimeDiagnostics(android.content.Context c){}public boolean report(android.os.Bundle b,boolean e){return true;}public android.os.Bundle snapshot(){var b=new android.os.Bundle();b.putString("state","fixture-available");return b;}public void clearEvents(){}}''',

'com/nice/mm/runtime/host/groupbar/GroupBarStore.java':'''package com.nice.mm.runtime.host.groupbar;public class GroupBarStore {public static void validate(String value){}}''',
'com/nice/mm/runtime/config/PaymentAmountStore.java':'''package com.nice.mm.runtime.config;import java.util.*;import com.nice.mm.core.config.*;public class PaymentAmountStore implements AutoCloseable {public static final String NAME="amount.db";public PaymentAmountStore(android.content.Context c){}public static byte[] configuration;public byte[] readConfiguration(){return configuration;}public static boolean failReplace;public void replace(byte[] b,boolean r)throws java.io.IOException{if(failReplace)throw new java.io.IOException();configuration=b.clone();}public String epoch(){return "epoch";}public boolean contains(String i){return false;}public boolean record(String i,int n,String e,Map<String,Object> m,ConfigSchema s){return true;}public boolean recordCounter(String i,boolean b,String e,Map<String,Object> m,ConfigSchema s){return true;}public void close(){}}''',
'com/nice/mm/runtime/config/TransferRecordStore.java':'''package com.nice.mm.runtime.config;public final class TransferRecordStore implements AutoCloseable {public enum Result {ADDED,DUPLICATE,STALE}public static boolean allowSnapshots,failSnapshots;public TransferRecordStore(android.content.Context c){if(!allowSnapshots)throw new AssertionError("Configuration restore must not access transfer operational records");}public android.os.Bundle snapshot(){if(failSnapshots)throw new android.database.sqlite.SQLiteException();return new android.os.Bundle();}public void clear(){throw new AssertionError();}public Result record(String id,int fen,String epoch){throw new AssertionError();}public void close(){}}''',
'RestoreChecks.java':'''import java.io.*;import java.nio.file.*;import java.security.*;import java.util.*;import java.util.concurrent.*;import com.nice.mm.runtime.config.*;import com.nice.mm.core.feature.*;
public class RestoreChecks {
static byte[] archive(Path root,String text)throws Exception {byte[] content=text.getBytes();String id=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content))+".png";Path file=Files.createTempFile(root,"source", ".png");Files.write(file,content);var config=new TreeMap<String,Object>(ConfigStore.SCHEMA.defaults());config.putAll(AutoRedPacketSettings.patch(config,Map.of("hb_auto_enable",true,"hb_reply_media_paths","nice-media:"+id)));var out=new ByteArrayOutputStream();PaymentBackupArchive.write(ConfigStore.SCHEMA,config,Map.of(id,file.toFile()),out);return out.toByteArray();}
 static byte[] raw(Map<String,Object> values)throws Exception{return com.nice.mm.core.config.ConfigCodec.encode(ConfigStore.SCHEMA,values,true);}
 static void reject(ConfigStore store,byte[] bytes,Map<String,Object> before)throws Exception {try{store.restore(new ByteArrayInputStream(bytes));throw new AssertionError("invalid backup accepted");}catch(IOException expected){}if(!store.read().equals(before))throw new AssertionError("rejected restore changed original");}
 public static void main(String[] args)throws Exception {Path root=Files.createTempDirectory("restore-check");try {var context=new android.content.Context(root.toFile());var store=new ConfigStore(context);var before=store.read();for(String presence:List.of("hb_unknown","hb_stats_count","hb_auto_enable,")){var invalid=new TreeMap<String,Object>(before);invalid.put(AutoRedPacketSettings.PRESENT.id(),presence);reject(store,raw(invalid),before);}var invalidTransfer=new TreeMap<String,Object>(before);invalidTransfer.put(AutoTransferSettings.PRESENT.id(),"transfer_unknown");reject(store,raw(invalidTransfer),before);byte[] a=archive(root,"first"),b=archive(root,"second");android.util.AtomicFile.fail=true;try{store.restore(new ByteArrayInputStream(a));throw new AssertionError("failure accepted");}catch(IOException expected){}finally{android.util.AtomicFile.fail=false;}if(!store.read().equals(before))throw new AssertionError("original changed");File[] files=root.resolve("payment-media").toFile().listFiles();if(files!=null&&files.length!=0)throw new AssertionError("rollback leaked attachments");Files.createFile(root.resolve(PaymentAmountStore.NAME));PaymentAmountStore.failReplace=true;try{store.restore(new ByteArrayInputStream(a));throw new AssertionError();}catch(IOException expected){}finally{PaymentAmountStore.failReplace=false;Files.delete(root.resolve(PaymentAmountStore.NAME));}if(!store.read().equals(before))throw new AssertionError();files=root.resolve("payment-media").toFile().listFiles();if(files!=null&&files.length!=0)throw new AssertionError();var executor=Executors.newFixedThreadPool(2);try{var f=executor.submit(()->{store.restore(new ByteArrayInputStream(a));return true;});var g=executor.submit(()->{new ConfigStore(context).restore(new ByteArrayInputStream(b));return true;});f.get(10,TimeUnit.SECONDS);g.get(10,TimeUnit.SECONDS);}finally{executor.shutdownNow();}var current=store.read();var media=new PaymentMediaStore(context);for(var entry:media.referenced(current).entrySet())media.verify(entry.getKey(),entry.getValue());if(!Boolean.TRUE.equals(current.get("auto_redpacket.hb_auto_enable")))throw new AssertionError("config lost");try(var paths=Files.list(root.resolve("cache"))){if(paths.count()!=0)throw new AssertionError("staging leaked");}System.out.println("PASS real ConfigStore restore: configuration commit failure preserves original and rolls back new media; concurrent restores produce consistent configuration/media and remove staging; Android/AtomicFile doubles, SQLite replacement failure injected; not Android SQLite transaction execution");}finally{try(var paths=Files.walk(root)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}}}
'''}
fixtures['com/nice/mm/runtime/config/GroupLeaveInviteCountStore.java'] = 'package com.nice.mm.runtime.config;public final class GroupLeaveInviteCountStore implements AutoCloseable {public static final String NAME="nice-group-invite-counts-v1.db";public static final Object SERIAL=new Object();public GroupLeaveInviteCountStore(android.content.Context c){throw new AssertionError("Unrelated invitation SQLite storage accessed");}public void applyReset(String epoch,java.util.Collection<String> rooms){throw new AssertionError();}public int add(String account,String room,String inviter,int delta){throw new AssertionError();}public void close(){}}'
fixtures.update({'android/content/ContentProvider.java': 'package android.content;public abstract class ContentProvider {public Context fixtureContext;public Context getContext(){return fixtureContext;}public abstract boolean onCreate();public abstract android.os.Bundle call(String m,String a,android.os.Bundle e);public abstract android.database.Cursor query(android.net.Uri u,String[] p,String s,String[] a,String sort);public abstract String getType(android.net.Uri u);public abstract android.net.Uri insert(android.net.Uri u,ContentValues v);public abstract int delete(android.net.Uri u,String s,String[] a);public abstract int update(android.net.Uri u,ContentValues v,String s,String[] a);public abstract android.os.ParcelFileDescriptor openFile(android.net.Uri u,String m)throws java.io.FileNotFoundException;}', 'android/content/ContentValues.java': 'package android.content;public final class ContentValues {}', 'android/database/Cursor.java': 'package android.database;public interface Cursor {}', 'android/content/pm/PackageManager.java': 'package android.content.pm;public final class PackageManager {public String[] getPackagesForUid(int uid){return new String[]{"com.tencent.mm"};}}', 'android/os/Binder.java': 'package android.os;public final class Binder {public static int getCallingUid(){return 100;}}', 'android/os/Process.java': 'package android.os;public final class Process {public static int myUid(){return 100;}}'})
for name, text in BUBBLE_IMAGES.items():
    if name not in fixtures: fixtures[name] = text
fixtures['android/graphics/Bitmap.java'] = fixtures['android/graphics/Bitmap.java'].replace('public int getWidth()', 'public int getAllocationByteCount(){return width*height*4;}public int getWidth()')
fixtures['android/graphics/Bitmap.java'] = fixtures['android/graphics/Bitmap.java'].replace('public enum Config', 'public enum CompressFormat {PNG} public boolean compress(CompressFormat format,int quality,java.io.OutputStream output){return BitmapFactory.encode(this,output);}public enum Config')
fixtures['android/graphics/Bitmap.java'] = fixtures['android/graphics/Bitmap.java'].replace('public byte[] getNinePatchChunk()', 'public static Bitmap createScaledBitmap(Bitmap src,int width,int height,boolean filter){if(width<=0||height<=0)throw new IllegalArgumentException("dimensions");if(src.getWidth()==width&&src.getHeight()==height)return src;Bitmap out=new Bitmap(width,height,src.getPixel(0,0));for(int y=0;y<height;y++)for(int x=0;x<width;x++)out.fixturePixel(x,y,src.getPixel(Math.min(src.getWidth()-1,x*src.getWidth()/width),Math.min(src.getHeight()-1,y*src.getHeight()/height)));return out;}public byte[] getNinePatchChunk()')
fixtures['android/graphics/BitmapFactory.java'] = (root / 'scripts/fixtures/avatar_restore/BitmapFactory.java').read_text()

fixtures['android/net/Uri.java'] = '''package android.net;public class Uri {private final String text;private Uri(String text){this.text=text;}public static Uri parse(String s){return new Uri(s);}public Uri buildUpon(){return this;}public Uri path(String s){return this;}public Uri appendPath(String s){return this;}public Uri build(){return this;}public java.util.List<String> getPathSegments(){return java.util.List.of();}public String toString(){return text;}}'''
fixtures['android/content/ContentResolver.java'] = '''package android.content;public class ContentResolver {public java.io.InputStream openInputStream(android.net.Uri uri)throws java.io.IOException{return new java.io.FileInputStream(new java.io.File(java.net.URI.create(uri.toString())));}public void notifyChange(android.net.Uri uri,Object observer){}}'''
fixtures['HomeBarIconRestoreChecks.java'] = (root / 'scripts/fixtures/home_bar_restore/HomeBarIconRestoreChecks.java').read_text()
fixtures['AvatarRestoreChecks.java'] = (root / 'scripts/fixtures/avatar_restore/AvatarRestoreChecks.java').read_text()
fixtures['BubbleRestoreChecks.java'] = (root / 'scripts/fixtures/bubble/restore/BubbleRestoreChecks.java').read_text()
fixtures['ConfigProviderIsolationChecks.java'] = (root / 'scripts/fixtures/restore/ConfigProviderIsolationChecks.java').read_text()
fixtures['ForwardConfigStoreChecks.java'] = (root / 'scripts/fixtures/restore/ForwardConfigStoreChecks.java').read_text()
fixtures['RestoreValidationChecks.java'] = (root / 'scripts/fixtures/restore/RestoreValidationChecks.java').read_text()
fixtures['SpecifiedMentionStoreChecks.java'] = (root / 'scripts/fixtures/restore/SpecifiedMentionStoreChecks.java').read_text()
fixtures['android/os/Binder.java'] = """package android.os; public final class Binder {
    public static int fixtureUid = Process.myUid();
    public static int getCallingUid(){return fixtureUid;}
    public static long clearCallingIdentity(){int old=fixtureUid;fixtureUid=Process.myUid();return old;}
    public static void restoreCallingIdentity(long token){fixtureUid=(int)token;}
}"""
fixtures['android/content/pm/PackageManager.java'] = """package android.content.pm;public final class PackageManager {
    public static final int PERMISSION_GRANTED=0;
    public String[] getPackagesForUid(int uid){
        if(uid==103)return null;
        if(uid==104)return new String[]{"com.tencent.mm","other.package"};
        return new String[]{uid==101?"com.tencent.mm":"other.package"};
    }
}"""
fixtures['android/os/Process.java'] = fixtures['android/os/Process.java'].replace('public static int myUid()', 'public static int myPid(){return 11;}public static int myUid()')
fixtures['android/content/Context.java'] = fixtures['android/content/Context.java'].replace(
    'public class Context {', """public class Context {
    public String getPackageName(){return "com.nice.mm";}
    public boolean denyGrant; public int grants;
    public void grantUriPermission(String pkg,android.net.Uri uri,int flags){
        if(android.os.Binder.getCallingUid()!=android.os.Process.myUid() || !"com.tencent.mm".equals(pkg)
                || uri!=com.nice.mm.runtime.config.ConfigStore.URI || flags!=1)throw new AssertionError();
        grants++; if(denyGrant)throw new SecurityException();
    }
    public int checkUriPermission(android.net.Uri uri,int pid,int uid,int flags){throw new AssertionError();}
    public void sendOrderedBroadcast(Intent intent,String p,BroadcastReceiver r,android.os.Handler h,
            int code,String data,android.os.Bundle extras){throw new AssertionError("unexpected fallback");}
    """)
fixtures['android/util/AtomicFile.java'] = fixtures['android/util/AtomicFile.java'].replace(
    'InputStream openRead()', 'FileInputStream openRead()')
fixtures['android/os/Bundle.java'] = fixtures['android/os/Bundle.java'].replace('public void putBoolean(',
    'public boolean getBoolean(String k,boolean d){return containsKey(k)?getBoolean(k):d;}public void putBoolean(')
fixtures['android/os/Bundle.java'] = fixtures['android/os/Bundle.java'].replace('public void putString(',
    'public void putStringArray(String k,String[] v){values.put(k,v);}public void putString(')
fixtures['android/content/ContentResolver.java'] = fixtures['android/content/ContentResolver.java'].replace('public class ContentResolver {',
    'public class ContentResolver {public static ContentProvider fixtureProvider;public android.os.Bundle call(android.net.Uri uri,String m,String a,android.os.Bundle e){return fixtureProvider.call(m,a,e);}')
with tempfile.TemporaryDirectory(prefix='nice-restore-') as tmp:
    work = Path(tmp)
    android = Path('/usr/lib/android-sdk/platforms/android-36/android.jar')
    libs = Path('/tmp/pl-kotlin-libs')
    stdlib = libs/'kotlin-stdlib-2.4.0.jar'
    core = list((root/'core/src/main/java').rglob('*.java'))
    host = root / 'runtime/src/main/java/com/nice/mm/runtime/host'
    host_sources = [host / 'HostEnvironment.java', host / 'versions/HostBuildProfiles.java',
                    *sorted((host / 'versions').glob('*/HostBuildEvidence.java'))]
    subprocess.run(['javac','--release','17','-cp',str(android),'-d',tmp,*map(str,core),
                    *map(str,host_sources)],check=True)
    cp = ':'.join(map(str,[work,android,stdlib]))
    subprocess.run(['java','-Xmx384m','-cp',':'.join(map(str,libs.glob('*.jar'))),
        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17',
        '-classpath',cp,'-d',tmp,str(root/'runtime/src/main/java/com/nice/mm/runtime/host/bubble/MessageBubbleImage.kt'),
        str(root/'runtime/src/main/java/com/nice/mm/runtime/config/BubbleMediaValidation.kt'),
        str(root/'runtime/src/main/java/com/nice/mm/runtime/config/CustomAvatarMedia.java'),
        str(root/'runtime/src/main/java/com/nice/mm/runtime/config/HomeBarIconMedia.java'),
        str(root/'runtime/src/main/java/com/nice/mm/runtime/config/PaymentMediaStore.java'),
        str(root/'runtime/src/main/java/com/nice/mm/runtime/config/ConfigStore.java')],check=True)
    sources = [host.parent / 'license' / name for name in ('OfflineLicenseProtocol.java', 'OfflineLicenseStore.java')]
    for name, text in fixtures.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    for name in ['ConfigStore', 'CustomAvatarMedia', 'HomeBarIconMedia', 'PaymentMediaStore', 'PaymentBackupArchive', 'MemberTitleConfigProtocol', 'GroupLeaveMonitorConfig', 'ConfigConnectionReceiver', 'ReceiverTransport', 'ConfigProvider', 'SpecifiedMentionConfig', 'PaymentConfigProtocol', 'AnalysisConfigProtocol', 'SnsFakeConfigProtocol']:
        relative = 'runtime/src/main/java/com/nice/mm/runtime/config/' + name + '.java'
        if name == 'ConfigStore' and os.environ.get('NICE_RESTORE_REVISION'):
            archived = work / 'production' / (name + '.java')
            archived.parent.mkdir(parents=True, exist_ok=True)
            archived.write_bytes(subprocess.check_output(
                ['git', 'show', os.environ['NICE_RESTORE_REVISION'] + ':' + relative], cwd=root))
            sources.append(archived)
        else:
            sources.append(root / relative)
    jar = '/tmp/join-json-20240303.jar'
    subprocess.run(['javac', '--release', '17', '-cp', cp+':'+jar, '-d', tmp, *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android), 'ConfigProviderIsolationChecks'], check=True, timeout=30)
    subprocess.run(['java', '-cp', tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android), 'ForwardConfigStoreChecks'], check=True, timeout=30)
    subprocess.run(['java', '-cp', tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android), 'RestoreValidationChecks'], check=True, timeout=30)
    subprocess.run(['java', '-cp', tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android), 'RestoreChecks'], check=True, timeout=30)
    subprocess.run(['java', '-cp', tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android), 'BubbleRestoreChecks'], check=True, timeout=45)
    subprocess.run(['java', '-Xmx256m', '-cp', tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android), 'AvatarRestoreChecks'], check=True, timeout=90)
    subprocess.run(['java', '-Xmx256m', '-cp', tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android), 'HomeBarIconRestoreChecks'], check=True, timeout=45)
    if not os.environ.get('NICE_RESTORE_REVISION'):
        subprocess.run(['java', '-cp', tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android), 'SpecifiedMentionStoreChecks'], check=True, timeout=30)
    from check_config_store_compatibility import check_store_archives
    check_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                         os.environ.get('NICE_CONFIG_STORE_COMPAT_REPORT'),
                         feature=os.environ.get('NICE_CONFIG_COMPAT_FEATURE', 'disable_hot_update.enabled'))
    from check_new_group_mute_compatibility import check_direct_store_archives
    check_direct_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                                os.environ.get('NICE_NEW_GROUP_MUTE_COMPAT_REPORT'))

    text_mention_report = os.environ.get('NICE_TEXT_MENTION_COMPAT_REPORT')
    if text_mention_report:
        check_direct_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                                    text_mention_report,
                                    baseline='5e5d29a4dedf9e17c664b66bc60e70c71783f8e7',
                                    feature='mention_text.enabled', check_upgrade=True)
    specified_report = os.environ.get('NICE_SPECIFIED_MENTION_COMPAT_REPORT')
    if specified_report:
        check_direct_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android), specified_report,
                                    baseline='f43bf824bd8a354a1e42f340371c9fed0af40d96',
                                    feature='mention_text.enabled', retained_key=True, check_upgrade=True,
                                    integer_feature='mention_extension.hidden_carrier', integer_value=3, integer_default=0,
                                    string_feature='mention_extension.specified_targets',
                                    string_value='acct_a' + chr(9) + 'hidden_mentions_targets_123@chatroom' + chr(9) + 'wxid_x,wxid_y')
    capsule_report = os.environ.get('NICE_HOME_CAPSULE_COMPAT_REPORT')
    if capsule_report:
        check_direct_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                                    capsule_report,
                                    baseline='9b13766743d5a8cee6d955bd00505438b255e390',
                                    feature='home_capsule_list.enabled')

    appearance_report = os.environ.get('NICE_HOME_CAPSULE_APPEARANCE_COMPAT_REPORT')
    if appearance_report:
        for level in (2, 4):
            report = Path(appearance_report).with_name(Path(appearance_report).stem + '-' + str(level) + '.json')
            check_direct_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                                        report, baseline='b1817cf6e4cce4269305926ab5e93a8f046352ba',
                                        feature='home_capsule_list.glass',
                                        integer_feature='home_capsule_list.shadow', integer_value=level,
                                        parent_feature='home_capsule_list.enabled')

    style_report = os.environ.get('NICE_HOME_LIST_STYLE_COMPAT_REPORT')
    if style_report:
        from check_home_list_style_compatibility import check_home_list_style_archives
        check_home_list_style_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                                       style_report)

    sns_card_report = os.environ.get('NICE_SNS_CARD_COMPAT_REPORT')
    if sns_card_report:
        check_direct_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                                    sns_card_report,
                                    baseline='a78e3d02b829b2718558952096c658109cc1c1a5',
                                    feature='sns_card.enabled', check_upgrade=True)
    details_report = os.environ.get('NICE_RED_PACKET_DETAILS_COMPAT_REPORT')
    if details_report:
        check_direct_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                                    details_report,
                                    baseline='5b447be0280eecb00fc9e438eb5db406e81ccc84',
                                    feature='red_packet_details.enabled', check_upgrade=True)

    floating_report = os.environ.get('NICE_FLOATING_VOICE_COMPAT_REPORT')
    if floating_report:
        check_direct_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                                    floating_report, baseline='f47a26d0d3ec154731f944b52a3fbbc8f6d03355',
                                    feature='voice_playback_takeover.floating', check_upgrade=True,
                                    string_feature='voice_playback_takeover.floating_style',
                                    string_value='capsule', string_default='icon')
    ballet_report = os.environ.get('NICE_VOICE_BALLET_COMPAT_REPORT')
    if ballet_report:
        check_direct_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                                    ballet_report, baseline='2c7dfeee23614fa50ea212b9c4feb81c6a5a12da',
                                    feature='voice_playback_takeover.floating_dog', retained_key=True, check_upgrade=True)
    dog_report = os.environ.get('NICE_VOICE_DOG_COMPAT_REPORT')
    if dog_report:
        check_direct_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                                    dog_report, baseline='2be66f10bccee15ed3f3c8914199e2992fa5e6ae',
                                    feature='voice_playback_takeover.floating_dog', check_upgrade=True)
    voice_report = os.environ.get('NICE_VOICE_PLAYBACK_COMPAT_REPORT')
    if voice_report:
        check_direct_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                                    voice_report,
                                    baseline='e8fbd30268e6904433cdfd96917013d813ad93d5',
                                    feature='voice_playback_takeover.enabled', check_upgrade=True)

    retired_voice_report = os.environ.get('NICE_RETIRED_VOICE_SAVE_COMPAT_REPORT')
    if retired_voice_report:
        check_direct_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                                    retired_voice_report,
                                    baseline='e33bc3980cb8823ce25acb281bf8125ab53c60bd',
                                    feature='chat_voice_save.enabled', check_upgrade=True, retained_key=True)
    hifi_report = os.environ.get('NICE_HIFI_COMPAT_DIR')
    if hifi_report:
        for source, initial in [('local', '0'), ('music', '2')]:
            check_direct_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                                        str(Path(hifi_report) / (source + '.json')),
                                        baseline='975ede48f497100ccc34a8f35f9516be2b8a2c42',
                                        feature='voice_panel.hifi', check_upgrade=True,
                                        string_feature='voice_panel.' + source + '_tone',
                                        string_value='5,85,43,26,15,10,1', string_default=initial)
    panel_report = os.environ.get('NICE_VOICE_PANEL_COMPAT_REPORT')
    if panel_report:
        check_direct_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                                    panel_report,
                                    baseline='cfb853b9c3fb2897869470007e0b62e3782381c9',
                                    feature='voice_panel.enabled', check_upgrade=True)

    recall_report = os.environ.get('NICE_DYNAMIC_RECALL_COMPAT_DIR')
    if recall_report:
        for name, value, default in [('style', 2, 0), ('period', 300, 2400), ('width', 12, 3)]:
            check_direct_store_archives(work, tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android),
                str(Path(recall_report) / (name + '.json')),
                baseline='bd55c5ae855e0348b55b13e7e16e3a3215b66e96',
                feature='anti_recall.dynamic', parent_feature='anti_recall.enabled', check_upgrade=True,
                integer_feature='anti_recall.dynamic_' + name, integer_value=value, integer_default=default,
                string_feature='anti_recall.dynamic_colors', string_value='#102030,#88445566,#abcdef',
                string_default='#FF4D67,#7C6BFF,#FFC857')
