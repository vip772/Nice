"""Production transfer account parsing/cache and bounded AtomicFile storage; explicit Android/host/context doubles."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
libs = Path('/tmp/pl-kotlin-libs')
fixtures = {
'android/content/Context.java': '''package android.content;public class Context {final java.io.File root;public Context(java.io.File dir){root=dir;}public java.io.File getFilesDir(){return root;}}''',
'android/util/AtomicFile.java': '''package android.util;import java.io.*;import java.nio.file.*;
public class AtomicFile {final File file;public static boolean fail;public AtomicFile(File f){file=f;}
 public InputStream openRead()throws IOException{if(!file.exists()&&new File(file+".bak").exists())Files.move(Path.of(file+".bak"),file.toPath());return new FileInputStream(file);}
 public FileOutputStream startWrite()throws IOException{if(fail)throw new IOException("write failure fixture");return new FileOutputStream(file+".new");}
 public void finishWrite(FileOutputStream output)throws IOException{output.close();Files.move(Path.of(file+".new"),file.toPath(),StandardCopyOption.REPLACE_EXISTING);}
 public void failWrite(FileOutputStream output)throws IOException{output.close();Files.deleteIfExists(Path.of(file+".new"));}
 public void delete(){for(String suffix:new String[]{"",".bak",".new"})new File(file+suffix).delete();}}''',
'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;public class HostEnvironment {public static boolean main;public static void requireWorker(){if(main)throw new IllegalStateException("worker required");}}''',
'com/nice/mm/core/feature/FeatureContext.java': '''package com.nice.mm.core.feature;import java.lang.reflect.*;import java.util.*;import java.util.concurrent.*;import java.util.function.*;
public class FeatureContext {public boolean active=true;public final List<AutoCloseable> owned=new ArrayList<>();public final Map<Executable,Consumer<FeatureInvocation>> callbacks=new HashMap<>();
 public boolean isActive(){return active;}public void own(AutoCloseable c){owned.add(c);}public void after(Executable method,Consumer<FeatureInvocation> callback){callbacks.put(method,callback);}
 public void report(Throwable failure){throw new AssertionError(failure);}public Future<?> submit(Runnable action){if(active)action.run();return CompletableFuture.completedFuture(null);}}
''',
'com/nice/mm/runtime/host/payment/PaymentDirectory.kt': '''package com.nice.mm.runtime.host.payment
class PaymentDirectory { var current="account-a"; var changed=false; fun account()=current; fun verifyAccount(){check(!changed)} }
''',
'com/nice/mm/runtime/host/payment/WeChatTransferApi.kt': '''package com.nice.mm.runtime.host.payment
class WeChatTransferApi { val accountParser=WeChatTransferApi::class.java.getDeclaredMethod("parse",org.json.JSONObject::class.java); fun parse(item:org.json.JSONObject){} }
''',
'TransferAccountsChecks.kt': '''import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.config.TransferAccountMetadataStore
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.payment.*
import org.json.JSONObject
import org.json.JSONArray
import java.nio.file.Files
import java.nio.file.Path

fun main() {
 val folder=Files.createTempDirectory("transfer-accounts")
 try {
  val host=android.content.Context(folder.toFile())
  val feature=FeatureContext()
  val directory=PaymentDirectory()
  val store=TransferReceiveAccountStore(feature,host,directory,WeChatTransferApi())
  check(store.find("9:7")==null)
  val item=JSONObject().put("recv_channel_type",9).put("recv_channel_name","零钱通").put("recv_channel_avail_state",1)
    .put("bind_serial","binding").put("sub_recv_channel_info",JSONObject().put("default_sub_recv_channel_id",7)
      .put("sub_recv_channel_list",JSONArray().put(JSONObject().put("id",8).put("name","子账户"))))
  val parsed=store.captureResponse(JSONObject().put("channels",JSONArray().put(item)))
  check(parsed.size==2&&store.find("preset:lqt")!!.subChannelId==7L)
  check(store.find("9:8")!!.bindSerial=="binding")
  check(TransferReceiveAccountStore.list(host,"account-a")==parsed)
  check(TransferReceiveAccountStore.list(host,"account-b").isEmpty())
  check(TransferReceiveAccountStore.find(parsed.map{it.copy(available=false)},"preset:lqt")==null)
  val before=TransferAccountMetadataStore.read(host,"account-a")
  android.util.AtomicFile.fail=true
  try{store.captureResponse(JSONObject().put("channels",JSONArray().put(item.put("recv_channel_name","经营账户"))));error("write accepted")}
  catch(expected:java.io.IOException){}finally{android.util.AtomicFile.fail=false}
  check(TransferAccountMetadataStore.read(host,"account-a")==before&&store.find("preset:lqt")!=null)
  var deep=JSONObject()
  repeat(34){deep=JSONObject().put("nested",deep)}
  try{store.captureResponse(deep);error("deep response accepted")}catch(expected:IllegalArgumentException){}
  directory.changed=true
  try{store.captureResponse(item);error("changed account accepted")}catch(expected:IllegalStateException){}
  directory.changed=false
  store.close()
  check(store.find("9:7")==null)
  val metadata=folder.resolve("nice-transfer-accounts")
  for(i in 0 until 12){Files.writeString(metadata.resolve("%064x.json.bak".format(i)),"[]");Files.writeString(metadata.resolve("%064x.json.new".format(i)),"[]")}
  TransferAccountMetadataStore.write(host,"account-a","[]")
  val identities=Files.list(metadata).use{stream->stream.map{it.fileName.toString().replace(Regex("\\\\.(bak|new)$"),"")}.distinct().count()}
  check(identities<=8)
  val stable=TransferAccountMetadataStore.read(host,"account-a")
  try{TransferAccountMetadataStore.write(host,"account-a","x".repeat(262145));error("oversize accepted")}catch(expected:java.io.IOException){}
  check(TransferAccountMetadataStore.read(host,"account-a")==stable)
  HostEnvironment.main=true
  try{TransferAccountMetadataStore.read(host,"account-a");error("main read accepted")}catch(expected:IllegalStateException){}finally{HostEnvironment.main=false}
  println("PASS production account parser/cache/store: default/sub-account mapping, preset and availability selection, account isolation, atomic write failure retains previous data, depth rejection, account-change guard, close clears cache, eight-account bound including interrupted bak/new companions, size and worker guards; explicit Android/host/context doubles, not bank/account acceptance")
 } finally {Files.walk(folder).use{stream->stream.sorted(Comparator.reverseOrder()).forEach{Files.delete(it)}}}
}
'''
}
with tempfile.TemporaryDirectory(prefix='nice-transfer-accounts-') as temporary:
    work = Path(temporary)
    paths = []
    for name, text in fixtures.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    java = [path for path in paths if path.suffix == '.java']
    java += [root / 'core/src/main/java/com/nice/mm/core/feature/FeatureInvocation.java',
             root / 'runtime/src/main/java/com/nice/mm/runtime/config/TransferAccountMetadataStore.java']
    cp = ':'.join(map(str, [work, libs / 'kotlin-stdlib-2.4.0.jar', Path('/tmp/join-json-20240303.jar')]))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', temporary, *map(str, java)], check=True)
    kotlin = [path for path in paths if path.suffix == '.kt']
    kotlin.append(root / 'runtime/src/main/java/com/nice/mm/runtime/host/payment/TransferReceiveAccountStore.kt')
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', temporary, *map(str, kotlin)], check=True)
    subprocess.run(['java', '-cp', cp, 'TransferAccountsChecksKt'], check=True, timeout=30)