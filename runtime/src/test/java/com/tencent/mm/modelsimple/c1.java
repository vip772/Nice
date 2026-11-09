package com.tencent.mm.modelsimple;
public class c1 {
 public com.tencent.mm.storage.e9 d; public int calls;
 public void run() {
  try {
   com.nice.mm.runtime.RuntimeHookChecks.nativeFixture(d.getClass().getMethod("setType",int.class),d,new Object[]{10000});
   com.nice.mm.runtime.RuntimeHookChecks.nativeFixture(com.tencent.mm.storage.f9.class.getMethod("Qc",long.class,com.tencent.mm.storage.e9.class,boolean.class),new com.tencent.mm.storage.f9(),new Object[]{d.field_msgId,d,false});
   calls++;
  } catch(Throwable error) { throw new IllegalStateException(error); }
 }
}
