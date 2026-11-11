"""Production media input publication using explicit Android/provider doubles and real files."""
from pathlib import Path
import tempfile, subprocess
root=Path(__file__).resolve().parents[1]
fixtures={
'android/content/Context.java':'''package android.content; public class Context {public final java.io.File dir;public final ContentResolver resolver=new ContentResolver();public Context(java.io.File f){dir=f;}public Context getApplicationContext(){return this;}public java.io.File getFilesDir(){return dir;}public ContentResolver getContentResolver(){return resolver;}}''',
'android/content/ContentResolver.java':'''package android.content;public class ContentResolver {public byte[] bytes;public int opens;public java.io.InputStream openInputStream(Object uri){opens++;return new java.io.ByteArrayInputStream(bytes);}}''',
'com/nice/mm/core/feature/FeatureContext.java':'''package com.nice.mm.core.feature;public class FeatureContext {public String feature="auto_redpacket";public String id(){return feature;}public boolean active=true;public boolean isActive(){return active;}public void report(Throwable t){throw new AssertionError(t);}}''',
'com/nice/mm/runtime/config/PaymentMediaStore.java':'''package com.nice.mm.runtime.config;public class PaymentMediaStore {public static final String PREFIX="nice-media:";public static Object uriForReference(String r){return r;}}''',
'com/nice/mm/runtime/host/HostEnvironment.java':'''package com.nice.mm.runtime.host;public class HostEnvironment {public static void requireWorker(){}}''',
'MediaChecks.java':'''import java.nio.file.*;import java.util.*;import java.security.*;import com.nice.mm.runtime.host.payment.PaymentMediaFiles;public class MediaChecks {
static void check(boolean b){if(!b)throw new AssertionError();}
public static void main(String[] args)throws Exception {
 Path root=Files.createTempDirectory("media-files");
 try {
 var context=new android.content.Context(root.toFile());var owner=new com.nice.mm.core.feature.FeatureContext();var media=new PaymentMediaFiles(owner,context);
 context.resolver.bytes=new byte[]{1,2,3,4};String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(context.resolver.bytes));
 String ref="nice-media:"+hash+".png";String path=media.resolve(ref);
 check(Arrays.equals(Files.readAllBytes(Path.of(path)),context.resolver.bytes));check(context.resolver.opens==1);
 check(media.resolve(ref).equals(path)&&context.resolver.opens==1);
 try{media.resolve("nice-media:"+"a".repeat(64)+".png");throw new AssertionError();}catch(java.io.IOException expected){}
 try(var files=Files.list(root.resolve("nice-payment-inputs"))){check(files.count()==1);}
 Files.write(Path.of(path),new byte[]{4,3,2,1});
 try{media.resolve(ref);throw new AssertionError();}catch(java.io.IOException expected){}
 check(context.resolver.opens==2);Files.write(Path.of(path),context.resolver.bytes);
 owner.active=false;try{media.resolve(ref);throw new AssertionError();}catch(java.io.IOException expected){}
 check(Files.isRegularFile(Path.of(path)));owner.active=true;
 check(media.resolve("/legacy/file").equals("/legacy/file"));
 for(int i=0;i<63;i++)Files.write(root.resolve("nice-payment-inputs").resolve(String.format("%064x.bin",i)),new byte[]{1});
 try{media.resolve("nice-media:"+"b".repeat(64)+".png");throw new AssertionError();}catch(java.io.IOException expected){}
 check(context.resolver.opens==2);
 var transferOwner=new com.nice.mm.core.feature.FeatureContext();transferOwner.feature="auto_transfer";
 var transfer=new PaymentMediaFiles(transferOwner,context);String transferPath=transfer.resolve(ref);
 check(!path.equals(transferPath)&&Path.of(transferPath).getParent().getFileName().toString().equals("nice-transfer-inputs"));
 check(context.resolver.opens==3&&Files.isRegularFile(Path.of(path)));
 transferOwner.active=false;try{transfer.resolve(ref);throw new AssertionError();}catch(java.io.IOException expected){}
 check(Files.isRegularFile(Path.of(path))&&Files.isRegularFile(Path.of(transferPath)));
 System.out.println("PASS production media publication: digest verification, reuse/no extra provider IO, corruption rollback, close rejection/persistent native input, legacy path, 64-file refusal, independent transfer input directory and close isolation; explicit platform/provider doubles");
 }finally{try(var walk=Files.walk(root)){for(Path file:walk.sorted(Comparator.reverseOrder()).toList())Files.delete(file);}}
}}
'''}
with tempfile.TemporaryDirectory(prefix='nice-media-check-') as tmp:
 p=Path(tmp);sources=[]
 for name,content in fixtures.items():
  file=p/name;file.parent.mkdir(parents=True,exist_ok=True);file.write_text(content);sources.append(file)
 sources.append(root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentMediaFiles.java')
 subprocess.run(['javac','--release','17','-d',tmp,*map(str,sources)],check=True)
 subprocess.run(['java','-cp',tmp,'MediaChecks'],check=True)