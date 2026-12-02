package com.nice.mm.runtime

import com.nice.mm.core.feature.GroupRealNameTailSettings as T

/** A cached sender still reapplies the tail when a new incoming message is observed. */
internal fun cachedMessageRefresh() {
 scenario("cached-message-refresh") { _,h ->
  configured(h,mapOf(T.ENABLED.id() to true))
  val row=Row()
  populate(h,row)
  val previous=com.tencent.mm.modelbase.r1.sent.size
  row.view.text=row.nativeText()
  expect(spans(row,"RealNameTailSpan").isEmpty(),"Native replacement removes the previous tail before the message event")
  val stored=com.tencent.mm.storage.e9().apply {
   field_talker="room@chatroom";field_msgId=51L;field_isSend=0
  }
  val result=com.tencent.mm.modelbase.q0().apply { a=stored }
  val wrapper=com.tencent.mm.modelbase.p0().apply {
   a.e.d="room@chatroom";a.f.d="room@chatroom";a.h.d="${row.member}:\n<msg/>"
  }
  val call=h.nativeApi.call(addMessage,null,arrayOf(wrapper,pc5.p35(),null)) { receiver,args ->
   expect(receiver==null && args[0]===wrapper,"Cached-message native payload identity")
   result
  }
  expect(call.invoke()===result && call.nativeCalls==1,"Cached-message native execution/result identity")
  settle(h)
  expect(spans(row,"RealNameTailSpan").size==3 && row.view.text.contains("三"),"Cached incoming sender reapplies its tail to an existing row")
  expect(com.tencent.mm.modelbase.r1.sent.size==previous,"Cached incoming sender does not issue a duplicate real-name query")
  disabled(h,T.ENABLED.id())
  assertTailReleased(h)
  expect(h.errors.isEmpty(),"Cached-message refresh has no hidden failures: ${h.errors}")
 }
 println("PASS cached incoming sender reapplies the real tail without querying again")
}
