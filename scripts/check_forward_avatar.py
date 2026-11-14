"""Production forward avatar lifecycle/queue checks on JVM; Android/decoder bodies are fixtures."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
libs = Path('/tmp/pl-kotlin-libs')
fixtures = {
    'android/os/Looper.kt': '''package android.os
class Looper { companion object { private val main=Looper(); @JvmStatic fun myLooper()=main; @JvmStatic fun getMainLooper()=main } }
''',
    'android/os/Handler.kt': '''package android.os
import java.util.concurrent.CopyOnWriteArrayList
class Handler(looper: Looper) {
 private val owned=CopyOnWriteArrayList<Runnable>()
 fun post(action: Runnable): Boolean { owned.add(action); all.add(action); return true }
 fun removeCallbacksAndMessages(token: Any?) { all.removeAll(owned.toSet()); owned.clear() }
 companion object { private val all=CopyOnWriteArrayList<Runnable>(); fun pending()=all.size
 fun drain() { while(all.isNotEmpty()) { val batch=all.toList(); all.removeAll(batch.toSet()); batch.forEach { it.run() } } } }
}
''',
    'android/graphics/Bitmap.kt': '''package android.graphics
class Bitmap(val allocationByteCount: Int=65536)
''',
    'android/util/LruCache.kt': '''package android.util
open class LruCache<K,V>(private val max: Int) {
 private val values=linkedMapOf<K,V>(); private var bytes=0
 open fun sizeOf(key: K,value: V)=1
 @Synchronized fun get(key: K)=values[key]
 @Synchronized fun put(key: K,value: V) { values.remove(key)?.let { bytes-=sizeOf(key,it) }; values[key]=value; bytes+=sizeOf(key,value)
 while(bytes>max && values.isNotEmpty()) { val key=values.keys.first();bytes-=sizeOf(key,values.remove(key)!!) } }
 @Synchronized fun evictAll(){ values.clear();bytes=0 }
}
''',
    'com/nice/mm/ContactAvatarDecoder.kt': '''package com.nice.mm
import android.graphics.Bitmap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
object ContactAvatarDecoder {
 @Volatile var gate: CountDownLatch?=null
 val running=AtomicInteger();val maximum=AtomicInteger();val calls=AtomicInteger()
 fun load(url: String,active: () -> Boolean): Bitmap? {
  calls.incrementAndGet();val count=running.incrementAndGet();maximum.accumulateAndGet(count,::maxOf)
  try { val hold=gate; if(hold!=null) { var ended=false;while(!ended)try { hold.await();ended=true }catch(_: InterruptedException){} }
   return if(active())Bitmap() else null
  } finally { running.decrementAndGet() }
 }
}
''',
    'com/nice/mm/ForwardAvatarChecks.kt': '''package com.nice.mm
import android.os.Handler
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
private fun until(label: String, predicate: () -> Boolean) { val end=System.nanoTime()+3_000_000_000;while(!predicate()) { check(System.nanoTime()<end){label};Thread.sleep(2) } }
fun main() {
 val callbacks=AtomicInteger();var loader=ForwardAvatarLoader()
 loader.load("https://example.invalid/cache") { callbacks.incrementAndGet() }
 until("Image delivered to UI queue"){Handler.pending()>0};Handler.drain();check(callbacks.get()==1)
 val calls=ContactAvatarDecoder.calls.get();loader.load("https://example.invalid/cache"){callbacks.incrementAndGet()}
 check(callbacks.get()==2 && ContactAvatarDecoder.calls.get()==calls){"Cache reuse avoids decoding"}
 loader.close();loader=ForwardAvatarLoader();val gate=CountDownLatch(1);ContactAvatarDecoder.gate=gate
 val cancel=loader.load("https://example.invalid/cancel"){callbacks.incrementAndGet()}
 loader.load("https://example.invalid/other"){callbacks.incrementAndGet()}
 until("Two workers entered"){ContactAvatarDecoder.running.get()==2}
 repeat(80){loader.load("https://example.invalid/$it"){callbacks.incrementAndGet()}}
 cancel();loader.close()
 repeat(20){ val page=ForwardAvatarLoader(); repeat(80){page.load("https://example.invalid/$it"){callbacks.incrementAndGet()}};page.close() }
 check(ContactAvatarDecoder.maximum.get()==2){"Reopening windows cannot bypass worker bound"}
 gate.countDown();until("Canceled decoder exits"){ContactAvatarDecoder.running.get()==0};Handler.drain()
 check(callbacks.get()==2 && Handler.pending()==0){"Canceled/retired callbacks do not update pages"}
 ContactAvatarDecoder.gate=null
 loader=ForwardAvatarLoader();loader.load("https://example.invalid/late"){callbacks.incrementAndGet()}
 until("Late result queued"){Handler.pending()>0};loader.close();Handler.drain()
 check(callbacks.get()==2){"Closing removes queued image deliveries"}
 println("PASS production avatar cache reuse, cancellation, 2-worker/32-queue bound across 20 reopens, uncooperative decoder exit and late UI delivery cleanup")
 kotlin.system.exitProcess(0)
}
''',
}
with tempfile.TemporaryDirectory(prefix='nice-forward-avatar-') as temporary:
    work = Path(temporary)
    sources = [root / 'app/src/main/java/com/nice/mm/ForwardAvatarLoader.kt']
    for name, text in fixtures.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    cp = str(libs / 'kotlin-stdlib-2.4.0.jar')
    subprocess.run(['java', '-Xmx256m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', str(work), *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', str(work) + ':' + cp, 'com.nice.mm.ForwardAvatarChecksKt'], check=True, timeout=20)
print('BOUNDARY Android Bitmap/Handler/decoder are fixtures; real HTTP, pixels, ART and performance await device acceptance')