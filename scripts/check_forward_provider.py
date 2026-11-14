"""Compile production share Provider/files against SDK; run real disk with explicit UID/grant doubles.
No Gradle/APK/R8 or Android Binder/Chooser acceptance.
"""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
android = Path('/usr/lib/android-sdk/platforms/android-36/android.jar')
fixtures = {
    'android/content/ContentProvider.java': '''package android.content;
public abstract class ContentProvider {
 private Context context;public void attach(Context value){context=value;}public Context getContext(){return context;}
 public abstract boolean onCreate();public android.os.Bundle call(String m,String a,android.os.Bundle e){return null;}
 public abstract android.os.ParcelFileDescriptor openFile(android.net.Uri u,String m)throws java.io.FileNotFoundException;
 public abstract android.database.Cursor query(android.net.Uri u,String[] p,String s,String[] a,String o);
 public abstract String getType(android.net.Uri u);public abstract android.net.Uri insert(android.net.Uri u,ContentValues v);
 public abstract int update(android.net.Uri u,ContentValues v,String s,String[] a);public abstract int delete(android.net.Uri u,String s,String[] a);
}''',
    'android/content/ContentValues.java': 'package android.content;public class ContentValues {}',
    'android/content/Intent.java': 'package android.content;public class Intent {public static final int FLAG_GRANT_READ_URI_PERMISSION=1;}',
    'android/content/pm/PackageManager.java': '''package android.content.pm;
public class PackageManager {public static final int PERMISSION_GRANTED=0,PERMISSION_DENIED=-1;
 public final java.util.Map<Integer,String[]> packages=new java.util.HashMap<>();
 public String[] getPackagesForUid(int uid){return packages.get(uid);}}
''',
    'android/content/Context.java': '''package android.content;
public class Context {
 private final java.io.File root;public Context(java.io.File root){this.root=root;}
 public final android.content.pm.PackageManager pm=new android.content.pm.PackageManager();
 public final java.util.Set<String> grants=new java.util.HashSet<>();public int revocations;
 public java.io.File getNoBackupFilesDir(){return root;}public android.content.pm.PackageManager getPackageManager(){return pm;}
 public int checkCallingUriPermission(android.net.Uri uri,int flags){return flags==1&&grants.contains(android.os.Binder.getCallingUid()+":"+uri)?0:-1;}
 public void grant(int uid,android.net.Uri uri){grants.add(uid+":"+uri);}
 public void grantUriPermission(String name,android.net.Uri uri,int flags){if(!name.equals("com.tencent.mm")||flags!=1)throw new AssertionError("Unexpected grant");grant(200,uri);}
 public void revokeUriPermission(android.net.Uri uri,int flags){if(flags!=1)throw new AssertionError("Unexpected revoke");grants.removeIf(value->value.endsWith(":"+uri));revocations++;}
}''',
    'android/net/Uri.java': '''package android.net;
public final class Uri {
 private final java.net.URI value;private Uri(String value){this.value=java.net.URI.create(value);}
 public static Uri parse(String value){return new Uri(value);}public String getAuthority(){return value.getAuthority();}
 public java.util.List<String> getPathSegments(){return java.util.Arrays.stream(value.getPath().split("/")).filter(s->!s.isEmpty()).toList();}
 public Builder buildUpon(){return new Builder(value.toString());}public String toString(){return value.toString();}
 public static final class Builder {private String value;Builder(String value){this.value=value;}
 public Builder appendPath(String path){value+="/"+path;return this;}public Uri build(){return Uri.parse(value);}}
}''',
    'android/os/Binder.java': 'package android.os;public class Binder {public static int callingUid=100;public static int getCallingUid(){return callingUid;}}',
    'android/os/Process.java': 'package android.os;public class Process {public static int myUid(){return 100;}}',
    'android/os/BaseBundle.java': '''package android.os;
public class BaseBundle {private final java.util.Map<String,Object> values=new java.util.HashMap<>();
 public void putLong(String k,long v){values.put(k,v);}public long getLong(String k){return (Long)values.getOrDefault(k,0L);}
 public void putString(String k,String v){values.put(k,v);}public String getString(String k){return (String)values.get(k);}
 public void putBoolean(String k,boolean v){values.put(k,v);}public boolean getBoolean(String k){return Boolean.TRUE.equals(values.get(k));}}
''',
    'android/os/Bundle.java': 'package android.os;public class Bundle extends BaseBundle {}',
    'android/os/ParcelFileDescriptor.java': '''package android.os;
public final class ParcelFileDescriptor implements java.io.Closeable {
 public static final int MODE_WRITE_ONLY=0x20000000,MODE_TRUNCATE=0x04000000,MODE_READ_ONLY=0x10000000;
 private final java.io.RandomAccessFile file;private ParcelFileDescriptor(java.io.RandomAccessFile file){this.file=file;}
 public static ParcelFileDescriptor open(java.io.File path,int mode)throws java.io.FileNotFoundException {
  try{var f=new java.io.RandomAccessFile(path,mode==MODE_READ_ONLY?"r":"rw");if((mode&MODE_TRUNCATE)!=0)f.setLength(0);return new ParcelFileDescriptor(f);}
  catch(java.io.IOException e){throw new java.io.FileNotFoundException();}}
 public java.io.FileDescriptor getFileDescriptor(){try{return file.getFD();}catch(java.io.IOException e){throw new AssertionError(e);}}
 public void close()throws java.io.IOException{file.close();}
}''',
    'android/database/Cursor.java': 'package android.database;public interface Cursor extends java.io.Closeable {boolean moveToFirst();String getString(int column);long getLong(int column);void close();}',
    'android/database/MatrixCursor.java': '''package android.database;
public class MatrixCursor implements Cursor {private Object[] row;public MatrixCursor(String[] cols,int count){}
 public void addRow(Object[] value){row=value;}public boolean moveToFirst(){return row!=null;}
 public String getString(int column){return (String)row[column];}public long getLong(int column){return ((Number)row[column]).longValue();}public void close(){}}
''',
    'android/webkit/MimeTypeMap.java': 'package android.webkit;public class MimeTypeMap {public static MimeTypeMap getSingleton(){return new MimeTypeMap();}public String getMimeTypeFromExtension(String e){return e.equals("jpg")?"image/jpeg":null;}}',
}
with tempfile.TemporaryDirectory(prefix='nice-forward-provider-') as temporary:
    work = Path(temporary)
    sdk = work / 'sdk'
    sdk.mkdir()
    source = root / 'runtime/src/main/java/com/nice/mm/runtime/host/forward'
    subprocess.run(['javac', '--release', '17', '-cp', str(android), '-d', str(sdk),
                    str(source / 'ForwardShareFiles.java'), str(source / 'ForwardShareProvider.java')], check=True)
    paths = []
    for name, text in fixtures.items():
        path = work / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths.extend((root / 'scripts/fixtures/forward-provider').glob('*.java'))
    subprocess.run(['javac', '--release', '17', '-cp', str(work) + ':' + str(sdk) + ':' + str(android),
                    '-d', str(work), *map(str, paths)], check=True)
    subprocess.run(['java', '-cp', str(work) + ':' + str(sdk), 'com.nice.mm.runtime.ForwardShareProviderChecks'], check=True, timeout=30)
print('PASS Provider SDK + JVM access checks; Android identity/grant propagation remains pending device acceptance')
