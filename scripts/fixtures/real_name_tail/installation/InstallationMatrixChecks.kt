package com.nice.mm.runtime

import android.app.Application
import android.text.style.ClickableSpan
import android.os.ManualMainQueue
import android.widget.TextView
import com.nice.mm.core.feature.GroupNicknameWidthSettings as W
import com.nice.mm.core.feature.GroupRealNameTailSettings as T
import com.nice.mm.core.feature.MemberTitleSettings as M
import com.nice.mm.core.feature.ProfileExtensionSettings as P
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.HostDomains

internal val binder = com.tencent.mm.ui.chatting.viewitems.b0::class.java.getDeclaredMethod("p",com.tencent.mm.ui.chatting.viewitems.h0::class.java,gk5.d::class.java,com.tencent.mm.storage.e9::class.java,String::class.java)
internal val refresh = com.tencent.mm.ui.chatting.component.q2::class.java.getDeclaredMethod("w0")
internal val before = com.tencent.mm.plugin.remittance.model.i::class.java.getDeclaredMethod("H",Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,String::class.java,com.tencent.mm.network.y0::class.java,ByteArray::class.java)
internal val addMessage = com.tencent.mm.plugin.messenger.foundation.a2::class.java.getDeclaredMethod("b",com.tencent.mm.modelbase.p0::class.java,pc5.p35::class.java,tn3.e5::class.java)
private var fixtureSequence=0
private val filesRoot=System.getProperty("nice.realtail.files")
internal fun scenario(name:String, action:(Application,RealTailInstallationHarness)->Unit) {
 NativeData.reset();System.setProperty("nice.realtail.files","$filesRoot/${++fixtureSequence}-$name")
 val app=Application()
 RealTailInstallationHarness(app).use { h ->
  h.registerCapability(HostDomains.DIRECTORY){HostDirectory(app.classLoader,RealTailInstallationHarness.PROFILE)}
  action(app,h)
 }
}
internal class Row(val member:String="wxid_fixture_member") {
 val activity=android.app.Activity()
 val view=TextView().apply{context=activity}
 val holder=com.tencent.mm.ui.chatting.viewitems.h0(view)
 val chat=gk5.d()
 val message=com.tencent.mm.storage.e9()
 val nativeMarker=Any()
 fun nativeText():CharSequence=android.text.SpannableStringBuilder("Native nickname").also{it.setSpan(nativeMarker,0,6,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)}
}
internal fun spans(row:Row,name:String):List<Any> = (row.view.text as? android.text.Spanned)?.getSpans(0,row.view.text.length,Any::class.java)?.filter{it.javaClass.simpleName==name}.orEmpty()
internal fun clicks(row:Row):List<ClickableSpan> = (row.view.text as? android.text.Spanned)?.getSpans(0,row.view.text.length,ClickableSpan::class.java)?.toList().orEmpty()
internal fun hasNativeMarker(row:Row)= (row.view.text as? android.text.Spanned)?.getSpans(0,row.view.text.length,Any::class.java)?.any{it===row.nativeMarker}==true
internal fun bind(h:RealTailInstallationHarness,row:Row,member:String=row.member) {
 val result=Any()
 val call=h.nativeApi.call(binder,com.tencent.mm.ui.chatting.viewitems.b0(),arrayOf(row.holder,row.chat,row.message,member)){receiver,args->
  expect(receiver is com.tencent.mm.ui.chatting.viewitems.b0 && args[0]===row.holder && args[1]===row.chat && args[2]===row.message && args[3]==member,"Native bind receiver/argument identity")
  row.view.text=row.nativeText();row.view.visibility=if(row.chat.component.e)android.view.View.VISIBLE else android.view.View.GONE;result
 }
 expect(call.invoke()===result && call.nativeCalls==1,"Shared binder native execution/result identity")
 settle(h)
}
internal fun respond(h:RealTailInstallationHarness,scene:com.tencent.mm.plugin.remittance.model.i,masked:String="*三") {
 scene.r.f=masked
 val nativeResult=Any()
 val call=h.nativeApi.call(before,scene,arrayOf(0,0,0,"",null,byteArrayOf())){receiver,args->
  expect(receiver===scene && args[0]==0 && args[1]==0,"Beforetransfer native receiver/arguments")
  nativeResult
 }
 expect(call.invoke()===nativeResult && call.nativeCalls==1,"Beforetransfer native execution/result identity")
 settle(h)
}
internal fun nextScene(h:RealTailInstallationHarness,previous:Int):com.tencent.mm.plugin.remittance.model.i {
 val deadline=ManualMainQueue.now()+2_000L
 repeat(24) {
  settle(h)
  if(com.tencent.mm.modelbase.r1.sent.size>previous)return com.tencent.mm.modelbase.r1.sent.last() as com.tencent.mm.plugin.remittance.model.i
  val due=ManualMainQueue.nextDue()
  expect(due<=deadline,"Visible scheduling requires a bounded due callback: ${h.errors}")
  ManualMainQueue.advanceBy((due-ManualMainQueue.now()).coerceAtLeast(0))
 }
 error("Visible request not started")
}
internal fun populate(h:RealTailInstallationHarness,row:Row) {
 val previous=com.tencent.mm.modelbase.r1.sent.size
 bind(h,row)
 respond(h,nextScene(h,previous))
 expect(spans(row,"RealNameTailSpan").size==3 && row.view.text.contains("三"),"Actual service query/store renders tail: ${row.view.text}, ${h.errors}")
}
internal fun assertTailReleased(h:RealTailInstallationHarness) {
 h.assertRuntimeReleased(T.ID)
 val type=Class.forName("com.nice.mm.runtime.host.realtail.RealNameTailResources")
 for(name in listOf("MAIN","CLEANUP_MAIN"))expect(RealTailInstallationHarness.budget(null,type,name).used(T.ID)==0L,"Separate tail $name released")
 expect(tailTasks()==0 && tailOwner()==null,"Separate tail worker/owner released")
}
internal fun assertChatOwners(h:RealTailInstallationHarness,binderOwners:List<String>,refreshOwners:List<String> = binderOwners) {
 val subscriptions=h.sharedSubscriptions("chatNameBindings")
 expect(subscriptions.keys==setOf(binder,refresh),"Two shared chat physical targets")
 expect(subscriptions[binder]==binderOwners && subscriptions[refresh]==refreshOwners,"Feature subscriptions/order separate from native Hook count: $subscriptions")
}

internal fun addMessageSourceFallback(h:RealTailInstallationHarness) {
 val stored=com.tencent.mm.storage.e9().apply{field_talker="room@chatroom";field_content="<body without sender>";field_msgId=41L;field_isSend=0}
 val result=com.tencent.mm.modelbase.q0().apply{a=stored}
 com.tencent.mm.plugin.messenger.foundation.a2.result=result
 val wrapper=com.tencent.mm.modelbase.p0().apply{
  a.e.d="room@chatroom";a.f.d="room@chatroom";a.h.d="wxid_fixture_pbsource:\n<msg><fromusername><![CDATA[wxid_fixture_pbsource]]></fromusername></msg>"
 }
 val before=com.tencent.mm.modelbase.r1.sent.size
 val call=h.nativeApi.call(addMessage,null,arrayOf(wrapper,pc5.p35(),null)){receiver,args->
  expect(receiver==null && args[0]===wrapper && args[1] is pc5.p35 && args[2]==null,"AddMsg native receiver/argument identity")
  result
 }
 expect(call.invoke()===result && call.nativeCalls==1,"AddMsg success callback native execution/result identity")
 val scene=nextScene(h,before)
 expect(scene.member=="wxid_fixture_pbsource","PB prefix wins over stored e9 content: ${scene.member}")
 respond(h,scene,"*东")
 val xmlStored=com.tencent.mm.storage.e9().apply{field_talker="room@chatroom";field_content="";field_msgId=42L;field_isSend=0}
 val xmlResult=com.tencent.mm.modelbase.q0().apply{a=xmlStored}
 com.tencent.mm.plugin.messenger.foundation.a2.result=xmlResult
 val xmlWrapper=com.tencent.mm.modelbase.p0().apply{
  a.e.d="room@chatroom";a.f.d="room@chatroom";a.h.d="<msg><fromusername><![CDATA[wxid_fixture_xml]]></fromusername></msg>"
 }
 val xmlBefore=com.tencent.mm.modelbase.r1.sent.size
 val xmlCall=h.nativeApi.call(addMessage,null,arrayOf(xmlWrapper,pc5.p35(),null)){receiver,args->
  expect(receiver==null && args[0]===xmlWrapper && args[1] is pc5.p35 && args[2]==null,"XML AddMsg native receiver/argument identity")
  xmlResult
 }
 expect(xmlCall.invoke()===xmlResult && xmlCall.nativeCalls==1,"XML AddMsg success callback native execution/result identity")
 val xmlScene=nextScene(h,xmlBefore)
 expect(xmlScene.member=="wxid_fixture_xml","XML sender fallback survives empty stored e9 content: ${xmlScene.member}")
 respond(h,xmlScene,"*西")
}
internal fun profileTailMatrix() {
 for(tailFirst in listOf(false,true))repeat(10){round->scenario("profile-tail-${tailFirst}-$round"){app,h->
  val tailKey=T.ENABLED.id();val profileKey=P.REAL_NAME.id()
  val first=if(tailFirst)tailKey else profileKey
  val second=if(tailFirst)profileKey else tailKey
  configured(h,mapOf(first to true))
  expect(h.registry.states()[if(tailFirst)T.ID else P.ID]=="ENABLED","First real installer enabled: ${h.errors}")
  val firstCount=if(tailFirst)5 else 2
  expect(h.nativeApi.targets().size==firstCount,"Single consumer physical target count: ${h.nativeApi.targets()}")
  val firstOwners=h.sharedSubscriptions("beforeTransferQueries")[before]
  expect(firstOwners==listOf(if(tailFirst)T.ID else P.ID),"First beforetransfer subscription: $firstOwners")
  if(!tailFirst && round==0){
   h.nativeApi.failInstallTarget=addMessage
   h.apply(mapOf(second to true));settle(h)
   expect(h.registry.states()[T.ID]=="FAILED" && h.registry.states()[P.ID]=="ENABLED","Injected tail partial install failure is isolated")
   expect(h.nativeApi.targets().size==2 && h.sharedSubscriptions("beforeTransferQueries")[before]==listOf(P.ID),"Failed tail rollback preserves profile's physical target and subscription")
   val pendingTail=h.runtimeUsage(T.ID)
   expect((pendingTail["cacheBytes"] ?: 0L)>0L && (pendingTail["handles"] ?: 0L)>0L,"Failed tail cleanup retains unresolved resource debt")
   expect(app.callbacks.isEmpty(),"Failed tail install releases only its lifecycle callback")
   h.nativeApi.clearFailures();h.errors.clear()
   var recovered=false
   repeat(5){
    if(h.registry.states()[T.ID]=="ENABLED"){recovered=true;return@repeat}
    configured(h,mapOf(second to true))
   }
   expect(recovered || h.registry.states()[T.ID]=="ENABLED","Tail installation retries after deferred cleanup")
  }else configured(h,mapOf(second to true))
  expect(h.registry.states()[T.ID]=="ENABLED" && h.registry.states()[P.ID]=="ENABLED","Both actual installers enabled: ${h.errors}")
  expect(h.nativeApi.targets().size==6 && h.nativeApi.targets().contains(before),"Actual installers share one beforetransfer physical Hook and retain the independent Pat Hook")
  expect(h.sharedSubscriptions("beforeTransferQueries")[before]==listOf(T.ID,P.ID),"Independent callback subscription order follows reviewed adapter ordering")
  expect(h.errors.isEmpty(),"No installer failure while both owners coexist: ${h.errors}")
  if(round==0){
   val query=h.ownedResource(P.ID,Class.forName("com.nice.mm.runtime.host.profile.ProfileRealNameQuery"))
   val method=query.javaClass.getDeclaredMethod("query",String::class.java,String::class.java,kotlin.jvm.functions.Function1::class.java).apply{isAccessible=true}
   val profileResult=arrayOf("")
   val accepted=method.invoke(query,"wxid_fixture_profile_member","room@chatroom",{value:String->profileResult[0]=value}) as Boolean
   expect(accepted,"Actual profile query accepts own request")
   val profileScene=com.tencent.mm.modelbase.r1.sent.last() as com.tencent.mm.plugin.remittance.model.i
   expect(profileScene.member=="wxid_fixture_profile_member","Profile scene keeps its member identity")
   respond(h,profileScene,"*东")
   expect(profileResult[0]=="*东","Shared Hook delivers profile-owned response to profile request only")
   val row=Row();populate(h,row)
   val previous=com.tencent.mm.modelbase.r1.sent.size
   val owner=h.ownedResource(T.ID,Class.forName("com.nice.mm.runtime.host.realtail.GroupRealNameTailServices"))
   val scheduler=RealTailInstallationHarness.field(owner,owner.javaClass,"scheduler") as com.nice.mm.core.realtail.GroupRealNameTailScheduler
   expect(scheduler.onMessage("room@chatroom","wxid_fixture_tail_independent"),"Tail scheduler accepts an independent member request")
    val tailScene=nextScene(h,previous)
    expect(tailScene.member=="wxid_fixture_tail_independent","Tail scene keeps its independent member identity")
    val concurrent = arrayOf("")
    val sameMember = method.invoke(query,tailScene.member,"room@chatroom",{value:String->concurrent[0]=value}) as Boolean
    val sibling = com.tencent.mm.modelbase.r1.sent.last() as com.tencent.mm.plugin.remittance.model.i
    val store=RealTailInstallationHarness.field(owner,owner.javaClass,"store") as com.nice.mm.core.realtail.GroupRealNameTailStore
    expect(sameMember && sibling !== tailScene && sibling.member == tailScene.member,"Two owners retain distinct same-member scenes")
    respond(h,com.tencent.mm.plugin.remittance.model.i(tailScene.member,tailScene.group),"*外")
    expect(concurrent[0].isEmpty() && store.cachedTail(tailScene.member).isEmpty(),"An unrelated same-member scene satisfies neither owner")
    if (tailFirst) {
     respond(h,sibling,"*南")
     expect(concurrent[0]=="*南" && store.cachedTail(tailScene.member).isEmpty(),"Profile scene cannot satisfy the tail request")
    }
    respond(h,tailScene,"*西")
    if (!tailFirst) {
     expect(concurrent[0].isEmpty(),"Tail scene cannot satisfy the profile request")
     respond(h,sibling,"*南")
    }
    expect(concurrent[0]=="*南","Only the matching profile scene completed the profile request")
    val cached=store.cachedTail("wxid_fixture_tail_independent")
   expect(cached=="*西" && profileResult[0]=="*东","Shared Hook independently delivers tail response")
  }
  val closeTailFirst=round%2==0
  if(closeTailFirst){
   disabled(h,tailKey);assertTailReleased(h)
   expect(h.nativeApi.targets().size==2 && h.nativeApi.targets().contains(before),"Tail close retains profile header and shared query Hooks")
   expect(h.sharedSubscriptions("beforeTransferQueries")[before]==listOf(P.ID),"Tail close removes only its beforetransfer subscription")
   h.assertRuntimeReleased(T.ID)
   configured(h,mapOf(tailKey to true))
   expect(h.nativeApi.targets().size==6 && h.sharedSubscriptions("beforeTransferQueries")[before]==listOf(T.ID,P.ID),"Tail reinstall rejoins profile owner alongside independent Pat Hook")
  }else{
   disabled(h,profileKey);assertProfileReleased(h)
   expect(h.nativeApi.targets().size==5 && h.nativeApi.targets().contains(before),"Profile close retains tail's five physical Hooks including independent Pat")
   expect(h.sharedSubscriptions("beforeTransferQueries")[before]==listOf(T.ID),"Profile close removes only its beforetransfer subscription")
   expect((h.runtimeUsage(T.ID)["cacheBytes"] ?: 0L)>0L,"Profile close retains tail owner resources")
   configured(h,mapOf(profileKey to true))
   expect(h.nativeApi.targets().size==6 && h.sharedSubscriptions("beforeTransferQueries")[before]==listOf(T.ID,P.ID),"Profile reinstall rejoins tail owner and its independent Pat Hook")
  }
  disabled(h,tailKey,profileKey)
  h.assertRuntimeReleased(T.ID);assertTailReleased(h);assertProfileReleased(h)
  expect(h.nativeApi.targets().isEmpty() && app.callbacks.isEmpty() && ManualMainQueue.pendingCount()==0,"Both real consumers release all shared Hooks and callbacks")
  expect(h.errors.isEmpty(),"No profile/tail co-existence errors: ${h.errors}")
 }}
 println("PASS actual profile/tail installers: 20 enable-order rounds, independent response identities, both close/reinstall orders and clean release")
}
internal fun assertProfileReleased(h:RealTailInstallationHarness) {
 h.assertRuntimeReleased(P.ID)
 val type=Class.forName("com.nice.mm.runtime.host.profile.ProfileResources")
 for(name in listOf("MAIN_BUDGET","CLEANUP_BUDGET","WORK_BYTES"))expect(RealTailInstallationHarness.budget(null,type,name).used(P.ID)==0L,"Profile $name released")
}
internal fun titleTailMatrix() {
 for(tailFirst in listOf(false,true))repeat(20){round->scenario("chat-${tailFirst}-$round"){app,h->
  val first=if(tailFirst)T.ENABLED.id() else M.ENABLED.id()
  val second=if(tailFirst)M.ENABLED.id() else T.ENABLED.id()
  val widthFirst=round%2==0
   if(widthFirst)configured(h,mapOf(W.ENABLED.id() to true))
   configured(h,mapOf(first to true));configured(h,mapOf(second to true))
   if(!widthFirst)configured(h,mapOf(W.ENABLED.id() to true))
  expect(h.registry.states()[M.ID]=="ENABLED" && h.registry.states()[T.ID]=="ENABLED" && h.registry.states()[W.ID]=="ENABLED","All actual chat-name installers enabled: ${h.errors}")
  expect(h.nativeApi.targets().size==14,"Title/tail share only the two exact physical targets plus independent Pat")
  assertChatOwners(h,listOf(W.ID,T.ID,M.ID),listOf(T.ID,M.ID))
   if(!tailFirst && round==0) addMessageSourceFallback(h)
  expect(app.callbacks.size==2,"Independent title/tail lifecycle listeners")
  val row=Row();populate(h,row)
  expect(spans(row,"MemberTitleBadgeSpan").size==1 && clicks(row).size==1,"Title badge and editor click survive tail composition")
  expect(hasNativeMarker(row),"Native span identity remains in composed row")
   expect(row.view.maxWidth==Int.MAX_VALUE,"Group nickname width is lifted after native/title/tail binding")
  val oldHook=h.nativeApi.capture(binder)
  val oldCallbacks=ManualMainQueue.capture()
  if(round%2==0) {
   val title=spans(row,"MemberTitleBadgeSpan").single()
   val previousText=row.view.text as android.text.Spanned
   val titleStart=previousText.getSpanStart(title);val titleEnd=previousText.getSpanEnd(title)
   val titleText=previousText.subSequence(titleStart,titleEnd).toString()
   disabled(h,T.ENABLED.id());assertTailReleased(h)
   expect(h.nativeApi.targets().size==11,"Closing tail retains title's eleven physical targets")
   assertChatOwners(h,listOf(W.ID,M.ID),listOf(M.ID))
   val survivingTitle=spans(row,"MemberTitleBadgeSpan").single();val survivingClick=clicks(row).single()
   val survivingText=row.view.text as android.text.Spanned
   expect(spans(row,"RealNameTailSpan").isEmpty() && survivingText.getSpanStart(survivingTitle)==titleStart && survivingText.getSpanEnd(survivingTitle)==titleEnd && survivingText.subSequence(titleStart,titleEnd).toString()==titleText,"Tail close retains title text and badge range")
   expect(survivingText.getSpanStart(survivingClick)==titleStart && survivingText.getSpanEnd(survivingClick)==titleEnd && row.view.movementMethod===android.text.method.LinkMovementMethod.getInstance() && hasNativeMarker(row),"Tail close retains title click range, movement and native span identity")
   configured(h,mapOf(T.ENABLED.id() to true));bind(h,row)
   expect(spans(row,"RealNameTailSpan").size==3,"Tail reinstall restores persisted own value")
  } else {
   val tail=spans(row,"RealNameTailSpan")
   disabled(h,M.ENABLED.id());h.assertRuntimeReleased(M.ID)
   expect(h.nativeApi.targets().size==5,"Closing title retains tail's five physical Hooks")
   assertChatOwners(h,listOf(W.ID,T.ID),listOf(T.ID))
   expect(spans(row,"MemberTitleBadgeSpan").isEmpty() && clicks(row).isEmpty() && spans(row,"RealNameTailSpan").size==tail.size && spans(row,"RealNameTailSpan").zip(tail).all{it.first===it.second},"Title close retains exact tail contribution")
   configured(h,mapOf(M.ENABLED.id() to true));bind(h,row)
   expect(spans(row,"MemberTitleBadgeSpan").size==1 && spans(row,"RealNameTailSpan").size==3,"Title reinstall composes with survivor")
  }
  row.chat.component.e=false
  val hidden=h.nativeApi.call(refresh,row.chat.component,emptyArray()){_,_->row.view.visibility=android.view.View.GONE;null}
  hidden.invoke();settle(h)
  expect(hidden.nativeCalls==1 && row.view.visibility==android.view.View.GONE,"Both owners preserve native nickname OFF gate")
  row.chat.component.e=true
  h.nativeApi.call(refresh,row.chat.component,emptyArray()){_,_->row.view.visibility=android.view.View.VISIBLE;null}.invoke();settle(h)
  expect(spans(row,"MemberTitleBadgeSpan").size==1 && spans(row,"RealNameTailSpan").size==3,"Nickname ON restores both owners")
   if(round%4==0){
    val composed=row.view.text.toString()
    disabled(h,W.ENABLED.id());h.assertRuntimeReleased(W.ID)
    assertChatOwners(h,listOf(T.ID,M.ID))
    expect(row.view.maxWidth==240 && row.view.text.toString()==composed && spans(row,"MemberTitleBadgeSpan").size==1 && spans(row,"RealNameTailSpan").size==3,"Width close restores only its view property and keeps both decorators")
    configured(h,mapOf(W.ENABLED.id() to true));bind(h,row)
    expect(row.view.maxWidth==Int.MAX_VALUE && spans(row,"MemberTitleBadgeSpan").size==1 && spans(row,"RealNameTailSpan").size==3,"Width reinstallation rejoins existing decorators")
   }
  app.callbacks.toList().forEach{it.onActivityDestroyed(row.activity)};settle(h)
  expect(row.view.text.toString()=="Native nickname" && row.view.movementMethod==null,"Activity destruction releases both surface owners")
  bind(h,row)
  val nativeFailure=IllegalStateException("native binder sentinel")
  val failed=h.nativeApi.call(binder,com.tencent.mm.ui.chatting.viewitems.b0(),arrayOf(row.holder,row.chat,row.message,row.member)){_,_->throw nativeFailure}
  var observed:Throwable?=null;try{failed.invoke()}catch(failure:Throwable){observed=failure}
  expect(observed===nativeFailure && failed.nativeCalls==1 && failed.nativeFailure===nativeFailure,"Native exception identity/once through both interceptors")
  expect(row.view.text.toString()=="Native nickname" && hasNativeMarker(row)
      && spans(row,"MemberTitleBadgeSpan").isEmpty() && spans(row,"RealNameTailSpan").isEmpty(),
      "Failed native rebind retires both old identities without reapplying a decorator")
  bind(h,row)
  disabled(h,W.ENABLED.id(),M.ENABLED.id(),T.ENABLED.id());h.assertRuntimeReleased(W.ID);h.assertRuntimeReleased(M.ID);assertTailReleased(h)
  expect(h.nativeApi.targets().isEmpty() && app.callbacks.isEmpty() && ManualMainQueue.pendingCount()==0,"Both owners have no Hook/lifecycle/main debt")
  expect(row.view.text.toString()=="Native nickname" && hasNativeMarker(row) && row.view.movementMethod==null && row.view.maxWidth==240,"Last owner restores native text/span and movement")
  configured(h,mapOf(W.ENABLED.id() to true,T.ENABLED.id() to true,M.ENABLED.id() to true))
   assertChatOwners(h,listOf(W.ID,T.ID,M.ID),listOf(T.ID,M.ID))
  val late=Row("wxid_fixture_late")
  val call=h.nativeApi.call(binder,com.tencent.mm.ui.chatting.viewitems.b0(),arrayOf(late.holder,late.chat,late.message,late.member)){_,_->late.view.text=late.nativeText();null}
  call.invokeCaptured(oldHook);oldCallbacks.forEach{it.run()};settle(h)
  expect(call.nativeCalls==1 && spans(late,"MemberTitleBadgeSpan").isEmpty() && spans(late,"RealNameTailSpan").isEmpty() && late.view.maxWidth==240,"Retired physical callback/main tasks cannot mutate reopened width/title/tail generation")
   bind(h,late)
   expect(late.view.maxWidth==Int.MAX_VALUE,"The reopened width generation still accepts current native bindings")
  disabled(h,W.ENABLED.id(),T.ENABLED.id(),M.ENABLED.id());h.assertRuntimeReleased(W.ID);h.assertRuntimeReleased(M.ID);assertTailReleased(h)
   expect(late.view.maxWidth==240 && h.nativeApi.targets().isEmpty(),"Reopened width/title/tail generations restore and release independently")
  expect(h.errors.isEmpty(),"No swallowed width/title/tail failures: ${h.errors}")
 }}
 println("PASS width/title/tail actual installers: 20 rounds in each title/tail enable order, width installed first/last, independent shutdowns/reinstallation, native identity, lifecycle and late callbacks")
}
