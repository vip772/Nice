package com.tencent.mm.modelsimple;
import com.tencent.mm.storage.e9;
import com.nice.mm.runtime.RuntimeHookChecks;
public class d1 {
 public long e = 42; public String f = "test@chatroom";
 public e9 message; public int completed, wording;
 public void J(String a, String b, e9 message, String d) { wording++; message.field_type = 10000; }
 public void onGYNetEnd(int a, int errType, int errCode, String text, com.tencent.mm.network.y0 request, byte[] bytes) {
  try {
   RuntimeHookChecks.nativeFixture(d1.class.getMethod("J", String.class,String.class,e9.class,String.class), this,
    new Object[]{"", "", message, ""});
   RuntimeHookChecks.nativeFixture(b41.aa.class.getMethod("f", e9.class,boolean.class), null, new Object[]{message,false});
   RuntimeHookChecks.nativeFixture(e9.class.getMethod("setType", int.class), message, new Object[]{10000});
   RuntimeHookChecks.nativeFixture(com.tencent.mm.storage.f9.class.getMethod("Qc",long.class,e9.class,boolean.class),
    new com.tencent.mm.storage.f9(), new Object[]{e,message,false});
   var event = new com.tencent.mm.autogen.events.RevokeNativeMsgEvent();
   RuntimeHookChecks.nativeFixture(event.getClass().getMethod("e"), event, new Object[]{});
   completed++;
  } catch (Throwable failure) { throw new IllegalStateException(failure); }
 }
}