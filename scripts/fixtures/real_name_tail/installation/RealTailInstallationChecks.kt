package com.nice.mm.runtime

import android.app.Application
import android.os.Looper
import android.os.ManualMainQueue
import android.widget.TextView
import com.nice.mm.core.feature.GroupRealNameTailSettings as T
import com.nice.mm.core.feature.MemberTitleSettings as M
import com.nice.mm.core.feature.ProfileExtensionSettings as P
import com.nice.mm.core.feature.FeatureEnvironment
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.lifecycle.SharedTasks
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.HostDomains
import java.util.concurrent.locks.LockSupport

private var assertions = 0
internal fun expect(value:Boolean, message:String) {assertions++;check(value){message}}
internal fun field(value:Any?, type:Class<*>, name:String):Any? = RealTailInstallationHarness.field(value,type,name)
internal fun tailOwner():Any? {
 val type=Class.forName("com.nice.mm.runtime.host.realtail.GroupRealNameTailServices")
 return field(null,type,"activeOwner")
}
internal fun tailTasks():Int {
 val type=Class.forName("com.nice.mm.runtime.host.realtail.RealNameTailResources")
 return RealTailInstallationHarness.tasks(field(null,type,"WORKERS") as SharedTasks,T.ID)
}
internal fun settle(h:RealTailInstallationHarness) {
 val until=System.nanoTime()+5_000_000_000L
 var idle=0
 while(System.nanoTime()<until) {
  val delivered=ManualMainQueue.runReady()
  if(delivered==0 && tailTasks()==0 && h.runtimeTasks(M.ID)==0 && h.runtimeTasks(P.ID)==0) {
   if(++idle==3)return
  } else idle=0
  LockSupport.parkNanos(1_000_000L)
 }
 error("Real workers did not settle: errors=${h.errors}, queue=${ManualMainQueue.pendingCount()}")
}
internal fun configured(h:RealTailInstallationHarness, patch:Map<String,Any>) {
 h.apply(patch);settle(h)
}
internal fun disabled(h:RealTailInstallationHarness, vararg keys:String) {
 h.apply(keys.associateWith{false});settle(h)
 // Asynchronous final persistence/UI restoration stays owned until the next actual lifecycle retry.
 repeat(4) {
  if(keys.all { key -> h.registry.states()[key.substringBefore('.')] == "DISABLED" })return
  h.apply(emptyMap<String,Any>());settle(h)
 }
 error("Cleanup incomplete: ${h.registry.states()}, ${h.errors}")
}
internal fun smoke() {
 NativeData.reset()
 val application=Application()
 RealTailInstallationHarness(application).use { h ->
  h.registerCapability(HostDomains.DIRECTORY) { HostDirectory(application.classLoader,RealTailInstallationHarness.PROFILE) }
  val host = RealTailInstallationHarness.HOST
  for (missing in listOf(HostCapability.REAL_NAME_TAIL, HostCapability.DIRECTORY, HostCapability.DEX)) {
   h.apply(mapOf(T.ENABLED.id() to true), FeatureEnvironment(host.profile(), host.capabilities() - missing))
   settle(h)
   expect(h.registry.featureStatuses().getValue(T.ID).missingRequired()==setOf(missing) && h.nativeApi.targets().isEmpty(),
       "Tail refuses without $missing before opening resources")
   h.assertRuntimeReleased(T.ID)
  }
  h.apply(mapOf(T.ENABLED.id() to true), FeatureEnvironment(HostProfile.UNKNOWN, emptySet()))
  settle(h)
  expect(h.registry.states()[T.ID]=="UNSUPPORTED" && h.nativeApi.targets().isEmpty(),"Unknown host stays isolated")
  h.assertRuntimeReleased(T.ID)
  configured(h,mapOf(T.ENABLED.id() to true))
  expect(h.registry.states()[T.ID]=="ENABLED","Tail actual RuntimeFeatures installation: ${h.errors}")
  expect(h.nativeApi.targets().size==5,"Tail expected binder/refresh/AddMsg/beforetransfer/Pat physical Hooks: ${h.nativeApi.targets()}")
  expect(application.callbacks.size==1,"Tail real lifecycle subscription")
  disabled(h,T.ENABLED.id())
  h.assertRuntimeReleased(T.ID)
  expect(tailOwner()==null,"Tail active owner released")
  expect(h.nativeApi.targets().isEmpty(),"Tail physical Hooks removed")
  expect(application.callbacks.isEmpty(),"Tail lifecycle subscription removed")
  expect(h.errors.isEmpty(),"No hidden installation failures: ${h.errors.joinToString("\n") { it.stackTraceToString() }}")
 }
 println("PASS actual RuntimeFeatures + RuntimeServices group-tail installation smoke: $assertions assertions; explicit Android/native boundaries, no ART/pixel acceptance")
}
fun main() {
 println("Tail ${RealTailInstallationHarness.PROFILE} candidate=${java.lang.Boolean.getBoolean("nice.realtail.candidate")}")
 chatNameRecyclingChecks()
 smoke()
 profileSwitchChecks()
 patEventChecks()
  cachedMessageRefresh()
 profileTailMatrix()
 titleTailMatrix()
  nicknameWidthLifecycle()
  nicknameWidthRuntimeChecks()
 println("PASS genuine installation integration: $assertions assertions; Android/API102/native boundaries only; no ART/pixel acceptance")
}
