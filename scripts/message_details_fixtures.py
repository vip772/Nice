"""Android/3180 host boundary for the real message-details installers and content bridge.
The production runtime, resource managers, senders and adapters are never replaced.
"""
from pathlib import Path

def extend(fixtures, *, worker_sender=True):
    result = dict(fixtures)
    original_sender = result.get('com/tencent/mm/modelbase/r1.java')
    base = Path(__file__).parent / 'fixtures/message-platform'
    for path in base.rglob('*.java'):
        result[path.relative_to(base).as_posix()] = path.read_text()
    result['android/os/SystemClock.java'] = 'package android.os;public class SystemClock {public static long offset;public static long elapsedRealtime(){return System.nanoTime()/1000000+offset;}public static long uptimeMillis(){return elapsedRealtime();}}'
    result['android/os/Handler.java'] = result['android/os/Handler.java'].replace('public static boolean rejecting;', 'public static void expire(){var batch=new java.util.ArrayList<>(delayed);delayed.removeAll(batch);for(var item:batch)Looper.onMain(item);drain();}public static boolean rejecting;')
    result['android/content/Context.java'] = result['android/content/Context.java'].replace('public class Context {', '''public class Context {
 public static android.content.Intent launched;public void startActivity(android.content.Intent value){launched=value;}
 public android.content.res.Resources getResources(){return new android.content.res.Resources();}
''')
    result['com/tencent/mm/view/recyclerview/WxRecyclerAdapter.java'] = '''package com.tencent.mm.view.recyclerview;
public class WxRecyclerAdapter {public java.util.ArrayList<Object> data=new java.util.ArrayList<>();
 public void F0(vv5.s0 holder,int position,java.util.List<Object> payload){}public Object getItem(int index){return data.get(index);}}'''
    result['com/tencent/mm/ui/chatting/adapter/k.java'] = '''package com.tencent.mm.ui.chatting.adapter;
public class k extends com.tencent.mm.view.recyclerview.WxRecyclerAdapter {
  public int nullAt=-1,throwAt=-1,getItemCalls;
  public void E0(vv5.s0 holder,int position){}
  @Override public Object getItem(int index){getItemCalls++;if(index==nullAt)return null;if(index==throwAt)throw new IllegalStateException("Synthetic getter failure");return super.getItem(index);}
}'''
    result['pc5/rq0.java'] = 'package pc5;public class rq0 {public int I;}'
    result['com/tencent/mm/plugin/record/ui/h0.java'] = '''package com.tencent.mm.plugin.record.ui;
public class h0 extends android.widget.BaseAdapter {public Object item=new pc5.rq0();public Object getItem(int i){return item;}
 public android.view.View getView(int position,android.view.View recycled,android.view.ViewGroup parent){return recycled;}}'''
    result['com/tencent/mm/plugin/record/ui/RecordMsgDetailUI.java'] = 'package com.tencent.mm.plugin.record.ui;public class RecordMsgDetailUI extends android.app.Activity {}'
    result['android/widget/BaseAdapter.java'] = 'package android.widget;public abstract class BaseAdapter {public abstract Object getItem(int position);public void notifyDataSetChanged(){}}'
    result['com/tencent/mm/storage/e9.java'] = result['com/tencent/mm/storage/e9.java'].replace('public class e9 {', 'public class e9 {public long getMsgId(){return field_msgId;}public int getType(){return field_type;}public long getCreateTime(){return field_createTime;}')
    result['com/tencent/mm/ui/chatting/viewitems/h0.java'] = result['com/tencent/mm/ui/chatting/viewitems/h0.java'].replace('public class h0 {', 'public class h0 {public android.widget.TextView timeTV;')
    result['vv5/c.java'] = 'package vv5;public class c {}'
    result['com/tencent/mm/pluginsdk/model/app/k0.java'] = result['com/tencent/mm/pluginsdk/model/app/k0.java'].replace('public class k0 {','public class k0 {public static int xmlSent;').replace('String h,String i){throw new AssertionError();}', 'String h,String i){if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("XML send on main");xmlSent++;return new android.util.Pair(0,1L);}')
    # The sender uses a worker. Profile's network fixture intentionally requires main and
    # belongs to a different test graph; this graph records requests and can hold one in flight.
    result['com/tencent/mm/modelbase/r1.java'] = '''package com.tencent.mm.modelbase;
public class r1 {public static final java.util.List<Object> sent=new java.util.concurrent.CopyOnWriteArrayList<>();
 public static java.util.concurrent.CountDownLatch entered,release;public static boolean failing;
 public boolean h(m1 request,int flags){if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Text send on UI thread");
  if(entered!=null){entered.countDown();try{if(!release.await(3,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("Release send");}catch(InterruptedException error){Thread.currentThread().interrupt();return false;}}
  if(failing)return false;sent.add(request);return true;}
 public void d(m1 request){sent.remove(request);}public boolean g(m1 request){sent.add(request);return true;}}
'''
    result['v51/r0.java'] = '''package v51;public class r0 extends com.tencent.mm.modelbase.m1 {public final String talker,text;
 public r0(String a,String b,int c,int d,long e,String f){talker=a;text=b;}
 public r0(String a,String b,int c,int d,Object e,String f){talker=a;text=b;}}'''
    result['dx0/r.java'] = 'package dx0;public class r {public static r v(String xml){return new r();}}'
    result['android/util/Pair.java'] = 'package android.util;public class Pair<F,S>{public final F first;public final S second;public Pair(F a,S b){first=a;second=b;}}'
    result['com/tencent/mm/plugin/msg/MsgIdTalker.java'] = 'package com.tencent.mm.plugin.msg;public class MsgIdTalker {public MsgIdTalker(long id,String talker){}}'
    if not worker_sender and original_sender is not None:
        result['com/tencent/mm/modelbase/r1.java'] = original_sender
    result['android/widget/RelativeLayout.java'] = result['android/widget/RelativeLayout.java'].replace(
        'private final int[] rules=new int[30];',
        'public boolean alignWithParent;private final int[] rules=new int[30];'
        'public LayoutParams(LayoutParams value){this((android.view.ViewGroup.LayoutParams)value);alignWithParent=value.alignWithParent;}')
    # 3180's verified plain holder, used only for bottom-label recycling tests.
    result['kn5/c3.java'] = 'package kn5; public class c3 extends com.tencent.mm.ui.chatting.viewitems.h0 {}'
    return result
