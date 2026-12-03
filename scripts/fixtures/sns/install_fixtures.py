"""3180 declaration doubles only; production SNS classes, registry and RuntimeServices stay real.
SnsObject's deterministic binary transport is a test boundary, not the native protobuf engine.
"""
from pinned_group_install_fixtures import extend as pinned

def extend(root):
    f = pinned(root)
    # Handler.drain uses this boundary. The inherited no-op onMain left
    # myLooper() null inside a dispatched callback; preserve the thread marker
    # and the native send-thread assertion rather than weaken that assertion.
    looper = f['android/os/Looper.java']
    before = 'public static void onMain(Runnable r){r.run();}'
    assert before in looper
    f['android/os/Looper.java'] = looper.replace(before,
        'public static void onMain(Runnable r){boolean previous=fixtureMainThread;'
        'fixtureMainThread=true;try{r.run();}finally{fixtureMainThread=previous;}}')
    f['android/content/ContentValues.java'] = '''package android.content;
public class ContentValues extends java.util.HashMap<String,Object> {
 public ContentValues(){}public ContentValues(int capacity){super(capacity);}public ContentValues(ContentValues other){super(other);}
 public void put(String k,String v){super.put(k,v);}public void put(String k,Integer v){super.put(k,v);}
 public void put(String k,Long v){super.put(k,v);}public void put(String k,Boolean v){super.put(k,v);}
 public void put(String k,byte[] v){super.put(k,v);}public void putNull(String k){super.put(k,null);}
 public boolean containsKey(String k){return super.containsKey(k);}public Object get(String k){return super.get(k);}
 public void remove(String k){super.remove(k);}public void putAll(ContentValues v){super.putAll(v);}
 public String getAsString(String k){Object v=get(k);return v==null?null:v.toString();}
 public Integer getAsInteger(String k){Object v=get(k);return v==null?null:Integer.valueOf(v.toString());}
 public Long getAsLong(String k){Object v=get(k);return v==null?null:Long.valueOf(v.toString());}
 public byte[] getAsByteArray(String k){return (byte[])get(k);}public java.util.Set<java.util.Map.Entry<String,Object>> valueSet(){return entrySet();}
}'''
    for owner in ('android/database/sqlite', 'com/tencent/wcdb/database', 'com/tencent/wcdb/compat'):
        name = owner + '/SQLiteDatabase.java'
        t = f[name].replace('public android.database.Cursor rawQuery(String sql,String[] args){return null;}', '')
        platform = owner.startswith('android/')
        cancel = 'com.tencent.wcdb.support.CancellationSignal' if owner == 'com/tencent/wcdb/database' else 'android.os.CancellationSignal'
        array = 'String[]' if platform else 'Object[]'
        queries = 'public interface CursorFactory {}'
        queries += 'public android.database.Cursor rawQuery(String sql,'+array+' args){return null;}'
        queries += 'public android.database.Cursor rawQuery(String sql,'+array+' args,'+cancel+' cancel){return null;}'
        if not owner.endswith('/compat'):
            queries += 'public android.database.Cursor rawQueryWithFactory(CursorFactory factory,String sql,'+array+' args,String table){return null;}'
            queries += 'public android.database.Cursor rawQueryWithFactory(CursorFactory factory,String sql,'+array+' args,String table,'+cancel+' cancel){return null;}'
        # Decoys intentionally present: the admission tests must reject the wrong array descriptor.
        wrong = 'Object[]' if platform else 'String[]'
        queries += 'public android.database.Cursor rawQuery(String sql,'+wrong+' args){return null;}'
        f[name] = t[:t.rfind('}')] + queries + t[t.rfind('}'):]
    for name in ('android/os/CancellationSignal', 'com/tencent/wcdb/support/CancellationSignal', 'com/tencent/mm/sdk/platformtools/q3'):
        package, simple = name.rsplit('/', 1)
        f[name+'.java'] = 'package '+package.replace('/', '.')+';public class '+simple+' {}'
    f['pc5/af6.java'] = 'package pc5;public class af6 {public int h,p;}'
    f['pc5/bf6.java'] = 'package pc5;public class bf6 {public af6 f;}'
    f['pc5/uf6.java'] = 'package pc5;public class uf6 {public String d,h;public int g,i,m,s;public long r;}'
    f['com/tencent/mm/protocal/protobuf/SnsObject.java'] = '''package com.tencent.mm.protocal.protobuf;
public class SnsObject {
 public long Id;public String Username="fixture-author";public int CommentCount,CommentUserListCount,DeleteFlag,NoChange;
 public java.util.LinkedList<pc5.uf6> CommentUserList=new java.util.LinkedList<>();
 public SnsObject parseFrom(byte[] bytes)throws java.io.IOException {
  var in=new java.io.DataInputStream(new java.io.ByteArrayInputStream(bytes));
  Id=in.readLong();Username=in.readUTF();CommentCount=in.readInt();CommentUserListCount=in.readInt();DeleteFlag=in.readInt();NoChange=in.readInt();
  int n=in.readInt();if(n<0||n>1024)throw new java.io.IOException("fixture size");CommentUserList.clear();
  for(int j=0;j<n;j++){var c=new pc5.uf6();c.d=in.readUTF();c.h=in.readUTF();c.g=in.readInt();c.i=in.readInt();c.m=in.readInt();c.r=in.readLong();c.s=in.readInt();CommentUserList.add(c);}return this;
 }
 public byte[] toByteArray()throws java.io.IOException {
  var bytes=new java.io.ByteArrayOutputStream();var out=new java.io.DataOutputStream(bytes);
  out.writeLong(Id);out.writeUTF(Username);out.writeInt(CommentCount);out.writeInt(CommentUserListCount);out.writeInt(DeleteFlag);out.writeInt(NoChange);out.writeInt(CommentUserList.size());
  for(var c:CommentUserList){out.writeUTF(c.d);out.writeUTF(c.h);out.writeInt(c.g);out.writeInt(c.i);out.writeInt(c.m);out.writeLong(c.r);out.writeInt(c.s);}return bytes.toByteArray();
 }
}'''
    f['com/tencent/mm/protocal/protobuf/TimeLineObject.java'] = '''package com.tencent.mm.protocal.protobuf;
public class TimeLineObject {public byte[] bytes;public TimeLineObject parseFrom(byte[] b){bytes=b.clone();return this;}public byte[] toByteArray(){return bytes.clone();}}'''
    # convertTo is inherited from im.ua; dirty fields default true in the native constructor.
    f['im/ua.java'] = '''package im;
public class ua {
 public volatile byte[] field_attrBuf,field_content;public volatile int field_type=1,field_sourceType=1;public long field_snsId;
 public boolean __hadSettype=true,__hadSetsourceType=true,__hadSetcontent=true;
 public android.content.ContentValues convertTo(){var v=new android.content.ContentValues();v.put("snsId",field_snsId);if(__hadSetsourceType)v.put("sourceType",field_sourceType);if(__hadSettype)v.put("type",field_type);if(__hadSetcontent)v.put("content",field_content);return v;}
}'''
    f['com/tencent/mm/plugin/sns/storage/SnsInfo.java'] = '''package com.tencent.mm.plugin.sns.storage;
public class SnsInfo extends im.ua {
 public boolean ad;public boolean isAd(){return ad;}
 public int setterCalls,timelineCalls;public void removeSourceFlag(int mask){field_sourceType &= ~mask;}public void setAttrBuf(byte[] value){setterCalls++;field_attrBuf=value;}
 public com.tencent.mm.protocal.protobuf.TimeLineObject getTimeLine(){return new com.tencent.mm.protocal.protobuf.TimeLineObject().parseFrom(field_content);}
 public void setTimeLine(com.tencent.mm.protocal.protobuf.TimeLineObject timeline){timelineCalls++;field_content=timeline.toByteArray();}
}'''
    f['com/tencent/mm/plugin/sns/model/f3.java'] = '''package com.tencent.mm.plugin.sns.model;
public class f3 {
 public boolean L(pc5.bf6 bundle,pc5.af6 action,long id,long other,String user,com.tencent.mm.sdk.platformtools.q3 q){return true;}
 public boolean R(pc5.bf6 bundle,pc5.af6 action,long id,long other,String user,com.tencent.mm.sdk.platformtools.q3 q){return true;}
}'''
    f['com/tencent/mm/plugin/sns/model/r2.java'] = '''package com.tencent.mm.plugin.sns.model;
public class r2 {public int f;public long g;public pc5.uf6 i;public void onGYNetEnd(int a,int b,int c,String d,com.tencent.mm.network.y0 e,byte[] data){}}'''
    f['com/tencent/mm/plugin/sns/ui/improve/component/data/ImproveDataUIC.java'] = '''package com.tencent.mm.plugin.sns.ui.improve.component.data;
public class ImproveDataUIC {public static java.util.ArrayList<Long> u=new java.util.ArrayList<>();}'''
    f['com/tencent/mm/plugin/sns/storage/f2.java'] = '''package com.tencent.mm.plugin.sns.storage;
public class f2 {
public final java.util.Map<Long,SnsInfo> rows=new java.util.concurrent.ConcurrentHashMap<>();
  public final java.util.concurrent.atomic.AtomicInteger writes=new java.util.concurrent.atomic.AtomicInteger(),notifications=new java.util.concurrent.atomic.AtomicInteger(),y4Calls=new java.util.concurrent.atomic.AtomicInteger();
  public final p2 d=new p2(this);public boolean detachedReads;public final java.util.Map<Long,jk4.p> visible=new java.util.concurrent.ConcurrentHashMap<>();public volatile String worker;public volatile Runnable beforeRead;
 public SnsInfo L1(long id){worker=Thread.currentThread().getName();if(beforeRead!=null)beforeRead.run();SnsInfo saved=rows.get(id);if(!detachedReads||saved==null)return saved;var fresh=new SnsInfo();fresh.field_snsId=saved.field_snsId;fresh.field_type=saved.field_type;fresh.field_sourceType=saved.field_sourceType;fresh.field_attrBuf=saved.field_attrBuf==null?null:saved.field_attrBuf.clone();byte[] current=d.contents.get(id);fresh.field_content=current==null?null:current.clone();return fresh;}
  public boolean Y4(long id,SnsInfo row){return false;}
 public volatile boolean failLegacy;
 public void doNotify(){notifications.incrementAndGet();if(failLegacy)throw new IllegalStateException("native legacy notification");}
}'''
    f['com/tencent/mm/plugin/sns/storage/p2.java'] = '''package com.tencent.mm.plugin.sns.storage;
public class p2 {
 public final java.util.Map<Long,byte[]> contents=new java.util.concurrent.ConcurrentHashMap<>();
 public final java.util.concurrent.atomic.AtomicInteger attempts=new java.util.concurrent.atomic.AtomicInteger(),completed=new java.util.concurrent.atomic.AtomicInteger();
 public volatile String lastTable,lastWhere;public volatile String[] lastArgs;public volatile android.content.ContentValues lastValues;
 public final java.util.concurrent.atomic.AtomicInteger nativeAttempts=new java.util.concurrent.atomic.AtomicInteger();
 public volatile int nativeResult=1;public volatile RuntimeException nativeFailure;public volatile Runnable afterNativeWrite;
 public volatile android.content.ContentValues lastNativeValues;
 public volatile Runnable beforeCompare,afterWrite;private final f2 owner;public p2(f2 store){owner=store;}
 public static String hex(byte[] bytes){return java.util.HexFormat.of().withUpperCase().formatHex(bytes);}
 public int q(String table,android.content.ContentValues values,String where,String[] args){
  if("snsId=?".equals(where)){
   nativeAttempts.incrementAndGet();lastNativeValues=new android.content.ContentValues(values);
   if(nativeFailure!=null)throw nativeFailure;
   long id=Long.parseLong(args[0]);byte[] bytes=values.getAsByteArray("content");
   if(nativeResult>0&&bytes!=null)contents.put(id,bytes.clone());
   if(afterNativeWrite!=null)afterNativeWrite.run();return nativeResult;
  }
  attempts.incrementAndGet();lastTable=table;lastWhere=where;lastArgs=args.clone();lastValues=new android.content.ContentValues(values);
  try {
   if(!"SnsInfo".equals(table)||!"snsId=? AND hex(content)=?".equals(where)||args.length!=2||values.size()!=1||!values.containsKey("content"))throw new AssertionError("content-only exact CAS descriptor");
   if(beforeCompare!=null)beforeCompare.run();long id=Long.parseLong(args[0]);
   synchronized(contents){byte[] current=contents.get(id);if(current==null||!hex(current).equals(args[1]))return 0;contents.put(id,values.getAsByteArray("content").clone());}
   owner.writes.incrementAndGet();if(afterWrite!=null)afterWrite.run();return 1;
  }finally{completed.incrementAndGet();}
 }
}'''
    # Native 3180 p4.Jj -> gp0.m.c throws exactly b41.c until account initialization.
    f['b41/c.java'] = 'package b41;public final class c extends RuntimeException {}'
    kernel = f['gp0/j1.java']
    f['gp0/j1.java'] = kernel[:kernel.rfind('}')] + '''
 public static boolean initialized=true;
 public static boolean a(){return initialized;}
}'''
    f['com/tencent/mm/plugin/sns/model/p4.java'] = '''package com.tencent.mm.plugin.sns.model;
public class p4 {
 public static volatile com.tencent.mm.plugin.sns.storage.f2 store=new com.tencent.mm.plugin.sns.storage.f2();
 public static RuntimeException failure;public static int reads;public static Runnable beforeGet;
 public static com.tencent.mm.plugin.sns.storage.f2 Jj(){reads++;if(beforeGet!=null){Runnable action=beforeGet;beforeGet=null;action.run();}if(!gp0.j1.initialized)throw new b41.c();if(failure!=null)throw failure;return store;}
}'''
    f['hi4/b.java'] = 'package hi4;public class b {public boolean c(){return true;}}'
    f['com/tencent/mm/modelbase/n.java'] = 'package com.tencent.mm.modelbase;public class n {public Object a;}'
    f['com/tencent/mm/modelbase/o.java'] = 'package com.tencent.mm.modelbase;public class o {public n b=new n();}'
    f['pc5/gh6.java'] = 'package pc5;public class gh6 {public com.tencent.mm.protocal.protobuf.SnsObject d;public int e;}'
    f['com/tencent/mm/plugin/sns/model/q2.java'] = 'package com.tencent.mm.plugin.sns.model;public class q2 extends com.tencent.mm.modelbase.m1 {public final long e;public final com.tencent.mm.modelbase.o d=new com.tencent.mm.modelbase.o();public q2(long id,boolean view,boolean increase){e=id;d.b.a=new pc5.gh6();}public boolean I(int type,int code){var data=(pc5.gh6)d.b.a;return !((type!=0||code!=0)&&data.e==0)&&(data.d==null||data.d.Id==0);}public void onGYNetEnd(int a,int b,int c,String text,com.tencent.mm.network.y0 net,byte[] bytes){}}'
    f['com/tencent/mm/plugin/sns/model/w5.java'] = '''package com.tencent.mm.plugin.sns.model;
public class w5 {
 public static String currentUser="fixture-self";
 public static void h(String user,int source,java.util.LinkedList list,String seq){}
 // Model the verified 3180 w5.a behavior used by w5.o: reinsert recent self-authored s>0
 // comments absent from the response, without changing either response count field.
 public static void a(com.tencent.mm.plugin.sns.storage.SnsInfo row,com.tencent.mm.protocal.protobuf.SnsObject incoming)throws Exception {
  if(row==null||row.field_attrBuf==null||incoming==null)return;
  var cached=new com.tencent.mm.protocal.protobuf.SnsObject().parseFrom(row.field_attrBuf);
  var present=new java.util.HashSet<Integer>();
  for(var item:incoming.CommentUserList)present.add(item.m);
  long now=System.currentTimeMillis()/1000L;
  for(var item:cached.CommentUserList)if(currentUser.equals(item.d)&&item.s>0&&now-item.i<=0x15180L&&!present.contains(item.m))incoming.CommentUserList.add(item);
  incoming.CommentUserList.sort(java.util.Comparator.comparingInt(item->item.i));
 }
 public static long o(com.tencent.mm.plugin.sns.storage.SnsInfo row,com.tencent.mm.protocal.protobuf.SnsObject object,String seq,int source)throws Exception {
   // Verified w5.o returns on NoChange before w5.a and setAttrBuf.
   if(object.NoChange==0){a(row,object);row.setAttrBuf(object.toByteArray());}
   return object.Id;
  }
}'''

    f['pc5/ni6.java'] = 'package pc5;public class ni6 {public final java.util.LinkedList<com.tencent.mm.protocal.protobuf.SnsObject> f=new java.util.LinkedList<>();}'
    f['com/tencent/mm/plugin/sns/model/l3.java'] = 'package com.tencent.mm.plugin.sns.model;public class l3 extends com.tencent.mm.modelbase.m1 {public boolean e=true;public pc5.ni6 data=new pc5.ni6();public pc5.ni6 I(){return data;}public void onGYNetEnd(int a,int b,int c,String text,com.tencent.mm.network.y0 net,byte[] bytes){}}'
    f['com/tencent/mm/modelbase/r1.java'] = 'package com.tencent.mm.modelbase;public class r1 {public static final java.util.List<Object> sent=new java.util.concurrent.CopyOnWriteArrayList<>();public static boolean failSend,failCancel;public boolean h(m1 scene,int flags){if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper())throw new AssertionError("SNS send must be main");if(failSend)return false;sent.add(scene);return true;}public void d(m1 scene){if(failCancel)throw new IllegalStateException("cancel fixture");sent.remove(scene);}}'
    f['im/t6.java'] = """package im;
public class t6 {public byte[] field_content;public long field_snsId;public int field_type=1;
 public byte[] q0(){return field_content;}public long s0(){return field_snsId;}public int getType(){return field_type;}}"""
    f['jk4/p.java'] = """package jk4;
public final class p extends im.t6 {
 private com.tencent.mm.protocal.protobuf.TimeLineObject cached;
 public boolean ad;public boolean isAd(){return ad;}
 public final com.tencent.mm.protocal.protobuf.TimeLineObject i1(){if(cached==null)cached=new com.tencent.mm.protocal.protobuf.TimeLineObject().parseFrom(q0());return cached;}
}"""
    f['androidx/lifecycle/c1.java'] = 'package androidx.lifecycle;public class c1 {}'
    f['qf5/k0.java'] = 'package qf5;public interface k0 {}'
    f['sf5/b.java'] = 'package sf5;public interface b {qf5.k0 z5();}'
    f['com/tencent/mm/plugin/sns/storage/p2.java'] = f['com/tencent/mm/plugin/sns/storage/p2.java'].replace('public class p2 {','public class p2 implements qf5.k0 {')
    f['com/tencent/mm/sdk/storage/mvvm/MvvmStorage.java'] = 'package com.tencent.mm.sdk.storage.mvvm;public class MvvmStorage extends androidx.lifecycle.c1 {public final sf5.b g;public MvvmStorage(sf5.b db){g=db;}}'
    f['jp0/k.java'] = """package jp0;
public class k extends androidx.lifecycle.c1 implements sf5.b {
 public static final i h=new i();public qf5.k0 g=com.tencent.mm.plugin.sns.model.p4.store.d;
 public qf5.k0 z5(){return g;}
 public final com.tencent.mm.sdk.storage.mvvm.MvvmStorage G7(Class type){return new lk4.g(this);}
}"""
    f['jp0/i.java'] = 'package jp0;public final class i {public static sf5.b override;public final androidx.lifecycle.c1 a(Class type){return override==null?new lk4.h():(androidx.lifecycle.c1)override;}}'
    f['lk4/h.java'] = 'package lk4;public final class h extends jp0.k {}'
    f['tf5/b.java'] = 'package tf5;public class b {public static final b d=new b();}'
    f['lk4/g.java'] = """package lk4;
public final class g extends com.tencent.mm.sdk.storage.mvvm.MvvmStorage {
 public static volatile int posted;public static boolean fail;public g(sf5.b db){super(db);}
 public final boolean Z7(long id,tf5.b event){
  if(fail)throw new IllegalStateException("native MVVM event");
  var store=com.tencent.mm.plugin.sns.model.p4.store;
  byte[] bytes=store.d.contents.get(id);if(bytes==null)return false;
  var fresh=new jk4.p();fresh.field_snsId=id;fresh.field_content=bytes.clone();
  // Native Z7/P7 rereads the current database, then posts to the observer/list pipeline.
  new android.os.Handler(android.os.Looper.getMainLooper()).post(()->store.visible.put(id,fresh));posted++;return true;
 }
}"""
    return f
