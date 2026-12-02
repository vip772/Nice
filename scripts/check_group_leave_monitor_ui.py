from pathlib import Path
import argparse
import hashlib
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
FIXTURE_ROOT = ROOT / 'scripts/fixtures/group_leave_monitor_ui'
OUT = None
FIXTURES = {
'android/net/Uri.java': r'''package android.net; public final class Uri { private final String id; private Uri(String id){this.id=id;} public static Uri parse(String id){return new Uri(id);} public String toString(){return id;} }''',
'android/content/Context.java': r'''package android.content; import java.io.File; public class Context { private final File files; private final ContentResolver resolver=new ContentResolver(); public Context(File files){this.files=files;} public File getFilesDir(){return files;} public ContentResolver getContentResolver(){return resolver;} }''',
'android/content/ContentResolver.java': r'''package android.content; import android.net.Uri; import java.io.*; import java.util.*; public final class ContentResolver { private final Map<String,String> types=new HashMap<>(); private final Map<String,File> files=new HashMap<>(); public void add(Uri uri,String type,File file){types.put(uri.toString(),type);files.put(uri.toString(),file);} public String getType(Uri uri){return types.get(uri.toString());} public File source(Uri uri)throws IOException{File file=files.get(uri.toString());if(file==null)throw new IOException("unavailable");return file;} }''',
'android/webkit/MimeTypeMap.java': r'''package android.webkit; public final class MimeTypeMap { private static final MimeTypeMap INSTANCE=new MimeTypeMap(); public static MimeTypeMap getSingleton(){return INSTANCE;} public String getExtensionFromMimeType(String type){return switch(type){case "image/png"->"png";case "image/gif"->"gif";case "audio/ogg"->"ogg";case "video/mp4"->"mp4";case "application/pdf"->"pdf";default->null;};} }''',
'android/os/Bundle.java': r'''package android.os; import java.util.*; public final class Bundle {private final Map<String,Object> data=new HashMap<>(); public void putString(String key,String value){data.put(key,value);}public String getString(String key){Object value=data.get(key);return value instanceof String text?text:null;}public void putInt(String key,int value){data.put(key,value);}public int getInt(String key){Object value=data.get(key);return value instanceof Integer number?number:0;}public void putBoolean(String key,boolean value){data.put(key,value);}public boolean getBoolean(String key){return Boolean.TRUE.equals(data.get(key));}public void putLong(String key,long value){data.put(key,value);}public long getLong(String key){Object value=data.get(key);return value instanceof Long number?number:0L;}public void putStringArrayList(String key,ArrayList<String> value){data.put(key,value);}public ArrayList<String> getStringArrayList(String key){@SuppressWarnings("unchecked") ArrayList<String> values=(ArrayList<String>)data.get(key);return values;}public void putParcelableArrayList(String key,ArrayList<?> value){data.put(key,value);}@SuppressWarnings("unchecked")public <T>ArrayList<T> getParcelableArrayList(String key){return (ArrayList<T>)data.get(key);} }''',
'com/nice/mm/runtime/config/PaymentMediaStore.java': r'''package com.nice.mm.runtime.config;
import android.content.Context;import android.net.Uri;import java.io.*;import java.security.*;
public final class PaymentMediaStore {
 public static final String PREFIX="nice-media:"; public static int imports,published;public static long lastMax; private final File directory;
 public PaymentMediaStore(Context context){directory=new File(context.getFilesDir(),"payment-media");if(!directory.isDirectory()&&!directory.mkdirs())throw new IllegalStateException();}
 @FunctionalInterface public interface Validator{void validate(File file)throws IOException;}
 public File resolve(String id)throws IOException{File file=new File(directory,id);if(!file.isFile())throw new IOException("missing");return file;}
 public static String identity(File file,String extension)throws IOException{try{MessageDigest digest=MessageDigest.getInstance("SHA-256");try(InputStream input=new FileInputStream(file)){byte[] buffer=new byte[8192];int n;while((n=input.read(buffer))!=-1)digest.update(buffer,0,n);}StringBuilder result=new StringBuilder();for(byte b:digest.digest())result.append(String.format(java.util.Locale.ROOT,"%02x",b));return result+"."+extension;}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
 public String importDocument(Context context,Uri uri,String extension,long max,Validator validator)throws IOException{
  imports++;lastMax=max;File staged=context.getContentResolver().source(uri);if(staged.length()==0||staged.length()>max||uri.toString().contains("failure"))throw new IOException("invalid source");
  validator.validate(staged);String id=identity(staged,extension);File target=new File(directory,id);if(!target.isFile()){try(RandomAccessFile output=new RandomAccessFile(target,"rw")){output.setLength(staged.length());}published++;}return PREFIX+id;
 }
}''',
'GroupLeaveMonitorImportChecks.java': r'''import android.content.*;import android.net.Uri;import com.nice.mm.runtime.config.*;import java.io.*;import java.nio.file.*;import java.util.*;import org.json.*;
public final class GroupLeaveMonitorImportChecks {
 static int assertions;static final long M=1024L*1024L;static final Path ROOT;
 static{try{ROOT=Files.createTempDirectory("nice-glm-import-data-");}catch(IOException e){throw new ExceptionInInitializerError(e);}}
 static void check(boolean ok,String message){assertions++;if(!ok)throw new AssertionError(message);}
 static Context context()throws IOException{PaymentMediaStore.imports=0;PaymentMediaStore.published=0;return new Context(Files.createTempDirectory(ROOT,"case-").toFile());}
 static Map<String,Object> config(){Map<String,Object> m=new LinkedHashMap<>();m.put("group_leave_monitor.group_overrides","{}");m.put("group_leave_monitor.reply_templates","[]");m.put("group_leave_monitor.reply_template_bindings","[]");return m;}
 static Uri document(Context c,String id,String mime,String content)throws IOException{File file=new File(c.getFilesDir(),id);Files.writeString(file.toPath(),content);Uri uri=Uri.parse(id);c.getContentResolver().add(uri,mime,file);return uri;}
 static Uri sized(Context c,String id,long bytes)throws IOException{File file=new File(c.getFilesDir(),id);try(RandomAccessFile output=new RandomAccessFile(file,"rw")){output.setLength(bytes);}Uri uri=Uri.parse(id);c.getContentResolver().add(uri,"application/pdf",file);return uri;}
 static void retained(Context c,Map<String,Object> m,int count,long[] sizes,String include)throws IOException{JSONArray refs=new JSONArray();File dir=new File(c.getFilesDir(),"payment-media");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException();for(int i=0;i<count;i++){String id=i==0&&include!=null?include:String.format(java.util.Locale.ROOT,"%064x.png",10000+i);File file=new File(dir,id);try(RandomAccessFile output=new RandomAccessFile(file,"rw")){output.setLength(sizes==null?1:sizes[i]);}refs.put("nice-media:"+id);}m.put("group_leave_monitor.join_images",refs.toString());}
 static void reject(Context c,List<Uri> docs,int mode,Map<String,Object> m,String message)throws Exception{try{GroupLeaveMonitorMedia.importDocuments(c,docs,mode,m);throw new AssertionError("accepted "+message);}catch(IOException expected){assertions++;}}
 public static void main(String[] args)throws Exception{
  Context c=context();Map<String,Object> m=config();Uri a=document(c,"a","image/png","a"),b=document(c,"b","image/png","b");List<String> refs=GroupLeaveMonitorMedia.importDocuments(c,List.of(a,a,b),3,m);
  check(refs.size()==3&&refs.get(0).equals(refs.get(1))&&!refs.get(0).equals(refs.get(2)),"ordered duplicate imports preserved");check(PaymentMediaStore.published==2,"only two distinct identities published");check(PaymentMediaStore.lastMax==100*M,"feature single-file max is supplied to staged store");check(!m.containsKey("group_leave_monitor.join_images"),"configuration snapshot never mutated");
  reject(c,Collections.nCopies(65,a),3,m,"65 entries");check(PaymentMediaStore.imports==3,"entry preflight happens before any new import call");
  c=context();m=config();a=document(c,"image","image/png","a");b=document(c,"audio","audio/ogg","b");reject(c,List.of(a,b),3,m,"mixed MIME selection");check(PaymentMediaStore.imports==0&&PaymentMediaStore.published==0,"all MIME types preflight before publication");
  c=context();m=config();a=document(c,"new","image/png","new");retained(c,m,64,null,null);reject(c,List.of(a),3,m,"65th distinct reference");check(PaymentMediaStore.published==0,"aggregate count rejects staged file before publication");
  c=context();m=config();a=document(c,"same","image/png","same");String same=PaymentMediaStore.identity(c.getContentResolver().source(a),"png");retained(c,m,64,null,same);refs=GroupLeaveMonitorMedia.importDocuments(c,List.of(a,a),3,m);check(refs.size()==2&&refs.get(0).equals("nice-media:"+same),"existing identity can repeat at distinct cap64");check(PaymentMediaStore.published==0,"duplicate at cap creates no new immutable file");
  c=context();m=config();List<Uri> replacement=new ArrayList<>();for(int i=0;i<64;i++)replacement.add(document(c,"replacement-"+i,"image/png","new-"+i));refs=GroupLeaveMonitorMedia.importDocuments(c,replacement,3,m);check(refs.size()==64&&new HashSet<>(refs).size()==64,"64 distinct replacement references accepted with destination projected out");
  c=context();m=config();a=document(c,"one-byte","image/png","x");retained(c,m,3,new long[]{100*M,100*M,56*M},null);reject(c,List.of(a),3,m,"256MiB plus one byte");check(PaymentMediaStore.published==0,"aggregate bytes reject before publication");
  c=context();m=config();a=document(c,"one-byte","image/png","x");retained(c,m,3,new long[]{100*M,100*M,56*M-1},null);refs=GroupLeaveMonitorMedia.importDocuments(c,List.of(a),3,m);check(refs.size()==1&&PaymentMediaStore.published==1,"exact aggregate256MiB accepted");
  c=context();m=config();a=sized(c,"oversized",100*M+1);reject(c,List.of(a),7,m,"100MiB plus one byte");check(PaymentMediaStore.published==0&&PaymentMediaStore.lastMax==100*M,"per-file cap prevents oversize publication");
  c=context();m=config();a=sized(c,"exact-single",100*M);refs=GroupLeaveMonitorMedia.importDocuments(c,List.of(a),7,m);check(refs.size()==1,"exact100MiB file accepted");
  c=context();m=config();a=document(c,"empty","image/png","");reject(c,List.of(a),3,m,"empty file");check(PaymentMediaStore.published==0,"empty file not published");
  c=context();m=config();a=document(c,"first","image/png","first");b=document(c,"failure-second","image/png","second");List<String> result=List.of("unchanged");try{result=GroupLeaveMonitorMedia.importDocuments(c,List.of(a,b),3,m);throw new AssertionError("partial batch returned");}catch(IOException expected){assertions++;}check(result.equals(List.of("unchanged")),"failed batch exposes no partial reference list");check(PaymentMediaStore.published==1,"staged first bytes remain unused for existing cleanup, without configuration refs");
  c=context();m=config();a=document(c,"cancelled","image/png","cancelled");Thread.currentThread().interrupt();try{reject(c,List.of(a),3,m,"interrupted staged validation");}finally{Thread.interrupted();}check(PaymentMediaStore.published==0,"cancelled staged validation does not publish");
  for(int mode:new int[]{3,4,5,6,7}){c=context();m=config();String mime=switch(mode){case 3->"image/png";case 4->"audio/ogg";case 5->"video/mp4";case 6->"image/gif";default->"application/pdf";};a=document(c,"mode-"+mode,mime,"payload"+mode);refs=GroupLeaveMonitorMedia.importDocuments(c,List.of(a),mode,m);check(refs.size()==1,"supported media mode "+mode);}
  System.out.println("PASS "+assertions+" actual import-helper checks with explicit staged-store/Android ABI: ordered duplicates; MIME batch preflight; distinct64/65; replacement; aggregate256MiB boundaries; file100MiB boundaries; empty/cancel/failure keeps refs atomic (unused prior bytes left for normal cleanup)");
 }
}''',
'GroupLeaveMonitorFavoriteUiCodecChecks.java': r'''import android.os.Bundle;import java.lang.reflect.*;import java.util.*;import com.nice.mm.runtime.config.GroupLeaveFavoritesProtocol;
public final class GroupLeaveMonitorFavoriteUiCodecChecks {
 static int assertions;static Method decode;
 static Bundle row(String id){Bundle b=new Bundle();b.putString("id",id);b.putString("title","favorite "+id);b.putString("snippet","summary");b.putInt("type",2);b.putLong("updateTime",1L);return b;}
 static Bundle page(int count){Bundle b=new Bundle();b.putInt("version",GroupLeaveFavoritesProtocol.VERSION);b.putString("account","account");b.putString("cursor","");b.putBoolean("hasMore",false);ArrayList<Bundle> rows=new ArrayList<>();for(int i=1;i<=count;i++)rows.add(row(Integer.toString(i)));b.putParcelableArrayList("rows",rows);return b;}
 static Object accept(Bundle b,String cursor)throws Exception{Object result=decode.invoke(null,b,cursor);assertions++;return result;}
 static void reject(Bundle b,String cursor,String what)throws Exception{try{decode.invoke(null,b,cursor);throw new AssertionError("accepted "+what);}catch(InvocationTargetException expected){if(!(expected.getCause() instanceof IllegalStateException))throw expected;assertions++;}}
 public static void main(String[]args)throws Exception{decode=Class.forName("com.nice.mm.ui.GroupLeaveMonitorPickersKt").getDeclaredMethod("decodeMonitorFavoritePage",Bundle.class,String.class);decode.setAccessible(true);
  accept(page(20),"");reject(page(21),"","21 rows");Bundle b=page(0);b.putBoolean("hasMore",true);b.putString("cursor","next");accept(b,"");reject(b,"next","cursor without progress");b.putString("cursor","x".repeat(128));accept(b,"");b.putString("cursor","x".repeat(129));reject(b,"","oversized cursor");
  b=page(1);b.<Bundle>getParcelableArrayList("rows").get(0).putString("title","x".repeat(256));accept(b,"");b.<Bundle>getParcelableArrayList("rows").get(0).putString("title","x".repeat(257));reject(b,"","oversized title");
  b=page(1);b.<Bundle>getParcelableArrayList("rows").get(0).putString("snippet","x".repeat(512));accept(b,"");b.<Bundle>getParcelableArrayList("rows").get(0).putString("snippet","x".repeat(513));reject(b,"","oversized snippet");
  b=page(1);b.putString("account","x".repeat(512));accept(b,"");b.putString("account","x".repeat(513));reject(b,"","oversized account");b.putString("account","");reject(b,"","empty account");
  b=page(2);b.<Bundle>getParcelableArrayList("rows").get(1).putString("id","1");reject(b,"","duplicate page identity");
  for(String id:new String[]{"0","-1","9223372036854775808","invalid"}){b=page(1);b.<Bundle>getParcelableArrayList("rows").get(0).putString("id",id);reject(b,"","invalid favorite "+id);}
  b=page(1);b.putInt("version",2);reject(b,"","wrong protocol version");b=page(1);b.<Bundle>getParcelableArrayList("rows").get(0).putString("title","bad\u0000title");reject(b,"","NUL title");b=page(1);b.<Bundle>getParcelableArrayList("rows").get(0).putString("title","bad\ud800");reject(b,"","invalid surrogate title");
  b=page(1);b.<Bundle>getParcelableArrayList("rows").get(0).putInt("type",-1);accept(b,"");b.<Bundle>getParcelableArrayList("rows").get(0).putInt("type",256);reject(b,"","invalid type");
  System.out.println("PASS "+assertions+" compiled favorite UI decoder checks on explicit Bundle ABI: real protocol20/21 rows, empty advancing pages, cursor/title/snippet/account bounds, positive-long identities, duplicate refusal, Unicode and version/type checks");
 }
}''',
}
def run(classes_dir: Path, output: Path, sdk_dir: Path) -> None:
    global OUT
    OUT = output.resolve()
    OUT.mkdir(parents=True, exist_ok=True)
    if not (classes_dir / 'com/nice/mm/ui/GroupLeaveMonitorPickersKt.class').is_file():
        raise SystemExit('classes-dir does not contain the fresh compiled favorite picker')
    cache = Path('/tmp/nice-homebar-sdk-deps')
    json_jar = Path('/tmp/nice-local-checks/org/json/json/20240303/json-20240303.jar')
    android_jar = Path('/tmp/nice-android37-sdk/android.jar')
    kotlin = cache / 'org/jetbrains/kotlin'
    compiler_jars = [kotlin/'kotlin-compiler-embeddable/2.4.20/kotlin-compiler-embeddable-2.4.20.jar',
                     kotlin/'kotlin-stdlib/2.4.20/kotlin-stdlib-2.4.20.jar',
                     kotlin/'kotlin-reflect/2.4.20/kotlin-reflect-2.4.20.jar',
                     kotlin/'kotlin-script-runtime/2.4.20/kotlin-script-runtime-2.4.20.jar',
                     cache/'org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.9.0/kotlinx-coroutines-core-jvm-1.9.0.jar',
                     cache/'org/jetbrains/annotations/23.0.0/annotations-23.0.0.jar']
    required = [json_jar, android_jar, *compiler_jars]
    if any(not path.is_file() for path in required):
        raise SystemExit('Focused UI fixture dependency is missing')
    jars = sorted(cache.rglob('*.jar'))
    deps = [classes_dir, sdk_dir, json_jar, android_jar, *sorted(sdk_dir.glob('*.aar.jar')), *jars]
    cp = ':'.join(map(str, deps))
    for name, content in FIXTURES.items():
        target = OUT/name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content)
    codec = FIXTURE_ROOT/'GroupLeaveMonitorFavoriteUiCodecChecks.java'
    codec_target = OUT/'GroupLeaveMonitorFavoriteUiCodecChecks.java'
    codec_target.write_text(codec.read_text())
    java_tests = [FIXTURE_ROOT/name for name in ('GroupLeaveMonitorMediaChecks.java', 'GroupLeaveMonitorUiInputChecks.java')]
    sources = [str(OUT/name) for name in FIXTURES if name.endswith('.java') and name != 'GroupLeaveMonitorFavoriteUiCodecChecks.java']
    sources += [str(codec_target), *map(str, java_tests), str(ROOT/'runtime/src/main/java/com/nice/mm/runtime/config/GroupLeaveMonitorMedia.java')]
    classes = OUT/'classes'
    classes.mkdir(exist_ok=True)
    command = ['javac', '--release', '17', '-Xlint:all', '-Werror', '-cp', cp, '-d', str(classes), *sources]
    result = subprocess.run(command, timeout=30)
    if result.returncode: raise SystemExit(result.returncode)

    kotlin = Path('/tmp/nice-homebar-sdk-deps/org/jetbrains/kotlin')
    compiler_jar = kotlin/'kotlin-compiler-embeddable/2.4.20/kotlin-compiler-embeddable-2.4.20.jar'
    compiler = ['java', '-Xmx640m', '-cp', ':'.join(map(str, compiler_jars)), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17']
    edit_test = FIXTURE_ROOT/'GroupLeaveMonitorEditsChecks.kt'
    command = [*compiler, '-Werror', '-Xfriend-paths='+str(classes_dir), '-classpath', str(classes)+':'+cp, '-d', str(classes), str(edit_test)]
    result = subprocess.run(command, timeout=60)
    if result.returncode: raise SystemExit(result.returncode)

    runtime_cp = str(classes)+':'+cp
    drivers = ('GroupLeaveMonitorImportChecks', 'GroupLeaveMonitorFavoriteUiCodecChecks',
               'GroupLeaveMonitorMediaChecks', 'GroupLeaveMonitorUiInputChecks',
               'com.nice.mm.ui.GroupLeaveMonitorEditsChecks')
    for driver in drivers:
        result = subprocess.run(['java', '-cp', runtime_cp, driver], timeout=55)
        if result.returncode: raise SystemExit(result.returncode)
    hashes = {}
    for relative in ('com/nice/mm/ui/GroupLeaveMonitorPickersKt.class',
                     'com/nice/mm/ui/GroupLeaveMonitorEditsKt.class',
                     'com/nice/mm/ui/GroupLeaveMonitorScreensKt.class'):
        file = classes_dir/relative
        if file.is_file(): hashes[relative] = hashlib.sha256(file.read_bytes()).hexdigest()
    print('PASS fresh-class UI/edit/import fixtures; compiled UI was not rebuilt; explicit JVM/Bundle/MediaStore doubles, no ART acceptance', flush=True)
    (OUT/'result.json').write_text(__import__('json').dumps({'status':'passed','classesDir':str(classes_dir),
        'productionClassSha256':hashes,'fixtures':list(drivers),
        'boundary':'Current compiled Kotlin UI/decoder/edits; explicit JVM Bundle and MediaStore doubles; no Android ART/layout acceptance.'},indent=2)+'\n')
    print('Fixture output: '+str(OUT), flush=True)


def main() -> None:
    parser = argparse.ArgumentParser(description='Run permanent focused settings/UI behavior fixtures against freshly compiled Kotlin classes; does not compile UI production.')
    parser.add_argument('--classes-dir', type=Path, required=True)
    parser.add_argument('--sdk-dir', type=Path)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    run(args.classes_dir.resolve(), args.output.resolve(), (args.sdk_dir or args.classes_dir).resolve())


if __name__ == '__main__':
    main()
