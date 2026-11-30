"""Run real ConfigStore/MediaStore/archive with explicit Android disk/SQLite doubles."""
from pathlib import Path
import os, tempfile, subprocess
from bubble_image_fixtures import SOURCES as BUBBLE_IMAGES
root=Path(__file__).resolve().parents[1]
fixtures={
'android/net/Uri.java':'''package android.net;public class Uri {public static Uri parse(String s){return new Uri();}public Uri buildUpon(){return this;}public Uri path(String s){return this;}public Uri appendPath(String s){return this;}public Uri build(){return this;}}''',
'android/os/Looper.java':'''package android.os;public class Looper {public static Looper myLooper(){return null;}public static Looper getMainLooper(){return new Looper();}}''',
'android/os/Bundle.java':'''package android.os;public class Bundle {private final java.util.Map<String,Object> values=new java.util.HashMap<>();public void putString(String k,String v){values.put(k,v);}public String getString(String k){return (String)values.get(k);}public String getString(String k,String d){return values.containsKey(k)?(String)values.get(k):d;}public void putByteArray(String k,byte[] v){values.put(k,v);}public void putBoolean(String k,boolean v){values.put(k,v);}public boolean getBoolean(String k){return Boolean.TRUE.equals(values.get(k));}public void putInt(String k,int v){values.put(k,v);}public int getInt(String k){Object v=values.get(k);return v instanceof Number n?n.intValue():0;}public void putLong(String k,long v){values.put(k,v);}public long getLong(String k){Object v=values.get(k);return v instanceof Number n?n.longValue():0L;}public void putBundle(String k,Bundle v){values.put(k,v);}public Bundle getBundle(String k){return (Bundle)values.get(k);}public Object get(String k){return values.get(k);}public boolean containsKey(String k){return values.containsKey(k);}public java.util.Set<String> keySet(){return values.keySet();}public int size(){return values.size();}}''',
'android/database/sqlite/SQLiteException.java':'''package android.database.sqlite;public class SQLiteException extends RuntimeException {public SQLiteException(){}}''',


'android/os/ParcelFileDescriptor.java':'''package android.os;public class ParcelFileDescriptor {public static final int MODE_READ_ONLY=1;public static ParcelFileDescriptor open(java.io.File f,int m){return new ParcelFileDescriptor();}}''',
'android/content/Context.java':'''package android.content;public class Context {final java.io.File root;public Context(java.io.File f){root=f;f.mkdirs();}public Context getApplicationContext(){return this;}public java.io.File getFilesDir(){return root;}public java.io.File getCacheDir(){java.io.File f=new java.io.File(root,"cache");f.mkdirs();return f;}public java.io.File getDatabasePath(String n){return new java.io.File(root,n);}public ContentResolver getContentResolver(){return new ContentResolver();}}''',
'android/content/ContentResolver.java':'''package android.content;public class ContentResolver {public java.io.InputStream openInputStream(android.net.Uri u){return null;}public void notifyChange(android.net.Uri u,Object o){}}''',
'android/util/AtomicFile.java':'''package android.util;import java.io.*;import java.nio.file.*;public class AtomicFile {public static volatile boolean fail;final File f;public AtomicFile(File f){this.f=f;}public File getBaseFile(){return f;}public InputStream openRead()throws IOException{return new FileInputStream(f);}public FileOutputStream startWrite()throws IOException{if(fail)throw new IOException("injected");return new FileOutputStream(f+".new");}public void finishWrite(FileOutputStream o)throws IOException{o.close();Files.move(Path.of(f+".new"),f.toPath(),StandardCopyOption.REPLACE_EXISTING);}public void failWrite(FileOutputStream o)throws IOException{o.close();Files.deleteIfExists(Path.of(f+".new"));}public void delete(){f.delete();}}''',
'com/nice/mm/runtime/config/RuntimeDiagnostics.java':'''package com.nice.mm.runtime.config;public class RuntimeDiagnostics {public RuntimeDiagnostics(android.content.Context c){}public boolean report(android.os.Bundle b,boolean e){return true;}}''',

'com/nice/mm/runtime/config/PaymentConfigProtocol.java':'''package com.nice.mm.runtime.config;public class PaymentConfigProtocol {public record Request(java.util.Map<String,Object> expected,java.util.Map<String,Object> changes){}}''',
'com/nice/mm/runtime/config/AnalysisConfigProtocol.java':'''package com.nice.mm.runtime.config;public class AnalysisConfigProtocol {public record Request(){}public static java.util.Map<String,Object> apply(java.util.Map<String,Object> values,Request request){return values;}public static android.os.Bundle snapshot(java.util.Map<String,Object> values){return new android.os.Bundle();}}''',
'com/nice/mm/runtime/config/SnsFakeConfigProtocol.java':'''package com.nice.mm.runtime.config;public class SnsFakeConfigProtocol {public record Request(boolean acknowledge){}public static java.util.Map<String,Object> apply(java.util.Map<String,Object> values,Request request){return values;}}''',
'com/nice/mm/runtime/host/groupbar/GroupBarStore.java':'''package com.nice.mm.runtime.host.groupbar;public class GroupBarStore {public static void validate(String value){}}''',
'com/nice/mm/runtime/config/PaymentAmountStore.java':'''package com.nice.mm.runtime.config;import java.util.*;import com.nice.mm.core.config.*;public class PaymentAmountStore implements AutoCloseable {public static final String NAME="amount.db";public PaymentAmountStore(android.content.Context c){}public byte[] readConfiguration(){return null;}public static boolean failReplace;public void replace(byte[] b,boolean r)throws java.io.IOException{if(failReplace)throw new java.io.IOException();}public String epoch(){return "epoch";}public boolean contains(String i){return false;}public boolean record(String i,int n,String e,Map<String,Object> m,ConfigSchema s){return true;}public boolean recordCounter(String i,boolean b,String e,Map<String,Object> m,ConfigSchema s){return true;}public void close(){}}''',
'com/nice/mm/runtime/config/TransferRecordStore.java':'''package com.nice.mm.runtime.config;public final class TransferRecordStore implements AutoCloseable {public enum Result {ADDED,DUPLICATE,STALE}public TransferRecordStore(android.content.Context c){throw new AssertionError("Configuration restore must not access transfer operational records");}public android.os.Bundle snapshot(){throw new AssertionError();}public void clear(){throw new AssertionError();}public Result record(String id,int fen,String epoch){throw new AssertionError();}public void close(){}}''',
'RestoreChecks.java':'''import java.io.*;import java.nio.file.*;import java.security.*;import java.util.*;import java.util.concurrent.*;import com.nice.mm.runtime.config.*;import com.nice.mm.core.feature.*;
public class RestoreChecks {
static byte[] archive(Path root,String text)throws Exception {byte[] content=text.getBytes();String id=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content))+".png";Path file=Files.createTempFile(root,"source", ".png");Files.write(file,content);var config=new TreeMap<String,Object>(ConfigStore.SCHEMA.defaults());config.putAll(AutoRedPacketSettings.patch(config,Map.of("hb_auto_enable",true,"hb_reply_media_paths","nice-media:"+id)));var out=new ByteArrayOutputStream();PaymentBackupArchive.write(ConfigStore.SCHEMA,config,Map.of(id,file.toFile()),out);return out.toByteArray();}
 static byte[] raw(Map<String,Object> values)throws Exception{return com.nice.mm.core.config.ConfigCodec.encode(ConfigStore.SCHEMA,values,true);}
 static void reject(ConfigStore store,byte[] bytes,Map<String,Object> before)throws Exception {try{store.restore(new ByteArrayInputStream(bytes));throw new AssertionError("invalid backup accepted");}catch(IOException expected){}if(!store.read().equals(before))throw new AssertionError("rejected restore changed original");}
 public static void main(String[] args)throws Exception {Path root=Files.createTempDirectory("restore-check");try {var context=new android.content.Context(root.toFile());var store=new ConfigStore(context);var before=store.read();for(String presence:List.of("hb_unknown","hb_stats_count","hb_auto_enable,")){var invalid=new TreeMap<String,Object>(before);invalid.put(AutoRedPacketSettings.PRESENT.id(),presence);reject(store,raw(invalid),before);}var invalidTransfer=new TreeMap<String,Object>(before);invalidTransfer.put(AutoTransferSettings.PRESENT.id(),"transfer_unknown");reject(store,raw(invalidTransfer),before);byte[] a=archive(root,"first"),b=archive(root,"second");android.util.AtomicFile.fail=true;try{store.restore(new ByteArrayInputStream(a));throw new AssertionError("failure accepted");}catch(IOException expected){}finally{android.util.AtomicFile.fail=false;}if(!store.read().equals(before))throw new AssertionError("original changed");File[] files=root.resolve("payment-media").toFile().listFiles();if(files!=null&&files.length!=0)throw new AssertionError("rollback leaked attachments");Files.createFile(root.resolve(PaymentAmountStore.NAME));PaymentAmountStore.failReplace=true;try{store.restore(new ByteArrayInputStream(a));throw new AssertionError();}catch(IOException expected){}finally{PaymentAmountStore.failReplace=false;Files.delete(root.resolve(PaymentAmountStore.NAME));}if(!store.read().equals(before))throw new AssertionError();files=root.resolve("payment-media").toFile().listFiles();if(files!=null&&files.length!=0)throw new AssertionError();var executor=Executors.newFixedThreadPool(2);try{var f=executor.submit(()->{store.restore(new ByteArrayInputStream(a));return true;});var g=executor.submit(()->{new ConfigStore(context).restore(new ByteArrayInputStream(b));return true;});f.get(10,TimeUnit.SECONDS);g.get(10,TimeUnit.SECONDS);}finally{executor.shutdownNow();}var current=store.read();var media=new PaymentMediaStore(context);for(var entry:media.referenced(current).entrySet())media.verify(entry.getKey(),entry.getValue());if(!Boolean.TRUE.equals(current.get("auto_redpacket.hb_auto_enable")))throw new AssertionError("config lost");try(var paths=Files.list(root.resolve("cache"))){if(paths.count()!=0)throw new AssertionError("staging leaked");}System.out.println("PASS real ConfigStore restore: configuration commit failure preserves original and rolls back new media; concurrent restores produce consistent configuration/media and remove staging; Android/AtomicFile doubles, SQLite replacement failure injected; not Android SQLite transaction execution");}finally{try(var paths=Files.walk(root)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}}}
'''}
for name, text in BUBBLE_IMAGES.items():
    if name not in fixtures: fixtures[name] = text
fixtures['android/graphics/Bitmap.java'] = fixtures['android/graphics/Bitmap.java'].replace('public int getWidth()', 'public int getAllocationByteCount(){return width*height*4;}public int getWidth()')
fixtures['android/graphics/Bitmap.java'] = fixtures['android/graphics/Bitmap.java'].replace('public enum Config', 'public enum CompressFormat {PNG} public boolean compress(CompressFormat format,int quality,java.io.OutputStream output){return BitmapFactory.encode(this,output);}public enum Config')
fixtures['android/graphics/Bitmap.java'] = fixtures['android/graphics/Bitmap.java'].replace('public byte[] getNinePatchChunk()', 'public static Bitmap createScaledBitmap(Bitmap src,int width,int height,boolean filter){if(width<=0||height<=0)throw new IllegalArgumentException("dimensions");if(src.getWidth()==width&&src.getHeight()==height)return src;Bitmap out=new Bitmap(width,height,src.getPixel(0,0));for(int y=0;y<height;y++)for(int x=0;x<width;x++)out.fixturePixel(x,y,src.getPixel(Math.min(src.getWidth()-1,x*src.getWidth()/width),Math.min(src.getHeight()-1,y*src.getHeight()/height)));return out;}public byte[] getNinePatchChunk()')
fixtures['android/graphics/BitmapFactory.java'] = (root / 'scripts/fixtures/avatar_restore/BitmapFactory.java').read_text()

fixtures['android/net/Uri.java'] = '''package android.net;public class Uri {private final String text;private Uri(String text){this.text=text;}public static Uri parse(String s){return new Uri(s);}public Uri buildUpon(){return this;}public Uri path(String s){return this;}public Uri appendPath(String s){return this;}public Uri build(){return this;}public String toString(){return text;}}'''
fixtures['android/content/ContentResolver.java'] = '''package android.content;public class ContentResolver {public java.io.InputStream openInputStream(android.net.Uri uri)throws java.io.IOException{return new java.io.FileInputStream(new java.io.File(java.net.URI.create(uri.toString())));}public void notifyChange(android.net.Uri uri,Object observer){}}'''
fixtures['HomeBarIconRestoreChecks.java'] = (root / 'scripts/fixtures/home_bar_restore/HomeBarIconRestoreChecks.java').read_text()
fixtures['AvatarRestoreChecks.java'] = (root / 'scripts/fixtures/avatar_restore/AvatarRestoreChecks.java').read_text()
fixtures['BubbleRestoreChecks.java'] = (root / 'scripts/fixtures/bubble/restore/BubbleRestoreChecks.java').read_text()
fixtures['RestoreValidationChecks.java'] = (root / 'scripts/fixtures/restore/RestoreValidationChecks.java').read_text()
with tempfile.TemporaryDirectory(prefix='nice-restore-') as tmp:
    work = Path(tmp)
    android = Path('/usr/lib/android-sdk/platforms/android-36/android.jar')
    libs = Path('/tmp/pl-kotlin-libs')
    stdlib = libs/'kotlin-stdlib-2.4.0.jar'
    core = list((root/'core/src/main/java').rglob('*.java'))
    subprocess.run(['javac','--release','17','-cp',str(android),'-d',tmp,*map(str,core),
        str(root/'runtime/src/main/java/com/nice/mm/runtime/host/HostEnvironment.java')],check=True)
    cp = ':'.join(map(str,[work,android,stdlib]))
    subprocess.run(['java','-Xmx384m','-cp',':'.join(map(str,libs.glob('*.jar'))),
        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17',
        '-classpath',cp,'-d',tmp,str(root/'runtime/src/main/java/com/nice/mm/runtime/host/bubble/MessageBubbleImage.kt'),
        str(root/'runtime/src/main/java/com/nice/mm/runtime/config/BubbleMediaValidation.kt'),
        str(root/'runtime/src/main/java/com/nice/mm/runtime/config/CustomAvatarMedia.java'),
        str(root/'runtime/src/main/java/com/nice/mm/runtime/config/HomeBarIconMedia.java'),
        str(root/'runtime/src/main/java/com/nice/mm/runtime/config/PaymentMediaStore.java'),
        str(root/'runtime/src/main/java/com/nice/mm/runtime/config/ConfigStore.java')],check=True)
    sources = []
    for name, text in fixtures.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    for name in ['ConfigStore', 'CustomAvatarMedia', 'HomeBarIconMedia', 'PaymentMediaStore', 'PaymentBackupArchive', 'MemberTitleConfigProtocol']:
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
    subprocess.run(['java', '-cp', tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android), 'RestoreValidationChecks'], check=True, timeout=30)
    subprocess.run(['java', '-cp', tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android), 'RestoreChecks'], check=True, timeout=30)
    subprocess.run(['java', '-cp', tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android), 'BubbleRestoreChecks'], check=True, timeout=45)
    subprocess.run(['java', '-Xmx256m', '-cp', tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android), 'AvatarRestoreChecks'], check=True, timeout=90)
    subprocess.run(['java', '-Xmx256m', '-cp', tmp + ':' + jar + ':' + str(stdlib) + ':' + str(android), 'HomeBarIconRestoreChecks'], check=True, timeout=45)
