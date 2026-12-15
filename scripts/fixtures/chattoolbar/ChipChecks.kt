package com.nice.mm.runtime.host.chattoolbar
import android.view.*
import android.widget.FrameLayout
import com.tencent.mm.pluginsdk.ui.chat.*
fun main(){
 val root=ChattingUILayout();val content=ChattingContent().apply{id=1;height=900;width=1000};val footer=ViewGroup().apply{top=700;height=500;width=1000};val toolbar=View().apply{top=700;width=900;height=55};val chip=View().apply{id=2;left=700;top=765;height=40;width=180}
 val input=View().apply{id=4;top=755;height=60;width=900};val history=View().apply{id=3;left=700;top=780;height=40;width=180;isShown=false}
 root.add(content);root.add(footer);footer.add(input);footer.add(toolbar);content.add(chip);content.add(history)
 // The owning installer, not the coordinator, supplies the profile/active predicate.
 var errors=0;val owner=ChatToolbarNewMessagePosition(footer,toolbar,isActive={
  val host=footer.context.packageManager.info
  host.versionName=="8.0.78" && host.longVersionCode==3180L
 }){errors++}
 owner.attach();owner.attach();check(footer.viewTreeObserver.listeners.size==1)
 fun frame()=footer.viewTreeObserver.frame()
 frame();check(chip.top+chip.translationY+chip.height==692f) // entirely BELOW toolbar, not overlapping
 val first=chip.translationY;val writes=chip.writes
 repeat(5000){frame();check(chip.translationY==first)};check(chip.writes==writes)
 chip.top=735;frame();check(chip.top+chip.translationY+chip.height==692f) // native margin/position rewrite
 toolbar.top=600;frame();check(chip.top+chip.translationY+chip.height==592f)
 footer.resources.displayMetrics.density=2f;frame();check(chip.top+chip.translationY+chip.height==584f)
 chip.top=400;frame();check(chip.translationY==0f) // native already above
 chip.top=765;frame();toolbar.isShown=false;frame();check(chip.top+chip.translationY+chip.height==684f) // input fallback outside footer hit area
 toolbar.isShown=true;frame();check(chip.translationY<0f)
 (chip.layoutParams as FrameLayout.LayoutParams).gravity=Gravity.TOP;frame();check(chip.translationY==0f)
 (chip.layoutParams as FrameLayout.LayoutParams).gravity=Gravity.BOTTOM;frame()
 chip.translationY=7f;owner.close();check(chip.translationY==7f) // native owns unexpected translation
 check(footer.viewTreeObserver.listeners.isEmpty())
 chip.translationY=0f;owner.attach();frame();owner.close();check(chip.translationY==0f)
 owner.close();check(errors==0)
 chip.translationY=0.25f;owner.attach();frame();val fractional=chip.translationY;val fractionalWrites=chip.writes
 repeat(5000){frame();check(chip.translationY==fractional)};check(chip.writes==fractionalWrites);owner.close();check(chip.translationY==0.25f)
 chip.translationY=0f;chip.left=1200;owner.attach();frame();check(chip.translationY<0f);owner.close();chip.left=700
 content.children.remove(chip);chip.parent=null;owner.attach();frame();check(chip.translationY==0f)
 content.add(chip);frame();check(chip.translationY<0f);owner.close();check(chip.translationY==0f)
 // Actual new-message target: top/history stays native; bottom/new-message moves.
 owner.attach();history.isShown=true;(history.layoutParams as FrameLayout.LayoutParams).gravity=Gravity.TOP
 frame();check(history.translationY==0f);(history.layoutParams as FrameLayout.LayoutParams).gravity=Gravity.BOTTOM
 frame();check(history.top+history.translationY+history.height==584f)
 toolbar.isShown=false;frame();check(history.top+history.translationY+history.height==684f)
 footer.top=500;input.top=500;frame();check(history.top+history.translationY+history.height==484f) // keyboard
 footer.isShown=false;frame();check(history.translationY==0f);footer.isShown=true
 owner.close();check(history.translationY==0f);toolbar.isShown=true;footer.top=700;input.top=755
 val fake=ViewGroup().apply{id=1};root.children.remove(content);content.parent=null;root.add(fake)
 owner.attach();check(footer.viewTreeObserver.listeners.isEmpty());owner.close()
 root.children.remove(fake);root.add(content)
 footer.context.packageManager.info.versionName="8.0.77";owner.attach();check(footer.viewTreeObserver.listeners.isEmpty())
 footer.context.packageManager.info.versionName="8.0.78";footer.context.packageManager.info.longVersionCode=3181;owner.attach();check(footer.viewTreeObserver.listeners.isEmpty())

 val modern=ChatToolbarNewMessagePosition(footer,toolbar,modern=true){errors++}
 modern.attach();check(footer.viewTreeObserver.listeners.isEmpty()) // ssr alone must not arm 3220
 input.id=5;toolbar.isShown=false;input.top=640
 repeat(20){
  modern.attach();check(footer.viewTreeObserver.listeners.size==1)
  frame();check(history.top+history.translationY+history.height==624f)
  modern.close();check(history.translationY==0f && footer.viewTreeObserver.listeners.isEmpty())
 }
 check(errors==0)
 println("PASS 20 modern sup input-row attach/restore cycles, old row refused")

 check((chip.layoutParams as FrameLayout.LayoutParams).bottomMargin==24)
 observerRemovalRetries()
 translationRestorationRetries()
 generationGateCycles()
 println("PASS production footer coordinator: bm4/bm2 geometry, top-gravity/native ownership, toolbar-off/keyboard bounds, 10000 stable frames; 20 observer-removal failure/retry cycles, 20 single-chip restore failure/retry cycles, 20 generation-gate cycles with stale callbacks and zero writes; synthetic containers only")
}

private class LifecycleFixture {
 val root=ChattingUILayout()
 val content=ChattingContent().apply{id=1;height=900;width=1000}
 val footer=ViewGroup().apply{top=700;height=500;width=1000}
 val toolbar=View().apply{top=700;height=55;width=900}
 val input=View().apply{id=4;top=755;height=60;width=900}
 val history=View().apply{id=3;top=780;height=40;width=180}
 val quote=View().apply{id=2;top=765;height=40;width=180}
 var active=true
 var errors=0
 val owner=ChatToolbarNewMessagePosition(footer,toolbar,isActive={active}){errors++}
 init {
  root.add(content);root.add(footer);footer.add(input);footer.add(toolbar)
  content.add(history);content.add(quote)
 }
 fun frame()=footer.viewTreeObserver.frame()
 fun writes()=history.writes to quote.writes
}

private fun expectCleanupFailure(owner:ChatToolbarNewMessagePosition,cause:String) {
 val failure=runCatching{owner.close()}.exceptionOrNull()
 check(failure is IllegalStateException){"cleanup failure must be reported"}
 check(failure.cause?.message==cause){"cleanup must retain the actual failed resource"}
}

private fun observerRemovalRetries() {
 val f=LifecycleFixture()
 val observer=f.footer.viewTreeObserver
 repeat(20) {
  f.owner.attach();f.owner.attach();check(observer.listeners.size==1)
  f.frame();check(f.history.translationY<0f&&f.quote.translationY<0f)
  val late=observer.listeners.single()
  observer.failRemove=true
  expectCleanupFailure(f.owner,"fixture remove listener")
  check(observer.listeners.single()===late)
  check(f.history.translationY==0f&&f.quote.translationY==0f)
  val restoredWrites=f.writes()
  f.toolbar.top=600
  f.frame();check(late.onPreDraw());check(f.writes()==restoredWrites)
  expectCleanupFailure(f.owner,"fixture remove listener")
  check(observer.listeners.single()===late&&f.writes()==restoredWrites)
  observer.failRemove=false
  f.owner.close();check(observer.listeners.isEmpty())
  f.owner.close();check(late.onPreDraw());check(f.writes()==restoredWrites)
  f.toolbar.top=700
 }
 check(f.errors==0)
}

private fun translationRestorationRetries() {
 val f=LifecycleFixture()
 val observer=f.footer.viewTreeObserver
 f.history.translationY=0.5f;f.quote.translationY=0.25f
 repeat(20) {
  f.owner.attach();f.frame()
  val late=observer.listeners.single()
  val applied=f.history.translationY
  check(applied<0f&&f.quote.translationY<0f)
  // History is the first owned chip: its failure must not block the following quote restore.
  f.history.failTranslationWrite=true
  expectCleanupFailure(f.owner,"fixture translation write")
  check(observer.listeners.isEmpty())
  check(f.history.translationY==applied&&f.quote.translationY==0.25f)
  val pendingWrites=f.writes()
  check(late.onPreDraw());f.frame();check(f.writes()==pendingWrites)
  expectCleanupFailure(f.owner,"fixture translation write")
  check(f.history.translationY==applied&&f.writes()==pendingWrites)
  f.history.failTranslationWrite=false
  f.owner.close()
  check(f.history.translationY==0.5f&&f.quote.translationY==0.25f)
  val restoredWrites=f.writes()
  f.owner.close();check(late.onPreDraw());check(f.writes()==restoredWrites)
 }
 check(f.errors==0)
}

private fun generationGateCycles() {
 val f=LifecycleFixture()
 val observer=f.footer.viewTreeObserver
 repeat(20) {
  f.active=false
  val initialWrites=f.writes()
  f.owner.attach();check(observer.listeners.isEmpty());check(f.writes()==initialWrites)
  f.active=true;f.owner.attach();check(observer.listeners.size==1)
  val beforeFirstFrame=observer.listeners.single()
  f.active=false;f.frame();check(beforeFirstFrame.onPreDraw())
  check(f.writes()==initialWrites) // Invalidation between attach and first pre-draw owns no translation.
  f.owner.close();check(observer.listeners.isEmpty());check(f.writes()==initialWrites)

  f.active=true;f.owner.attach();f.frame()
  val late=observer.listeners.single()
  check(f.history.translationY<0f&&f.quote.translationY<0f)
  val applied=f.history.translationY to f.quote.translationY
  val appliedWrites=f.writes()
  f.active=false;f.toolbar.top=600
  f.owner.attach();check(observer.listeners.size==1)
  repeat(20){f.frame();check(late.onPreDraw())}
  check(f.writes()==appliedWrites)
  check((f.history.translationY to f.quote.translationY)==applied)
  f.owner.close() // Cleanup remains legal after its generation becomes inactive.
  check(observer.listeners.isEmpty())
  check(f.history.translationY==0f&&f.quote.translationY==0f)
  val restoredWrites=f.writes()
  check(beforeFirstFrame.onPreDraw());check(late.onPreDraw());f.owner.attach()
  check(observer.listeners.isEmpty()&&f.writes()==restoredWrites)
  f.toolbar.top=700
 }
 check(f.errors==0)
}
