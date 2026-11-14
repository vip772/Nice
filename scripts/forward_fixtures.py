"""Reviewed forward declarations with explicit JVM Android/native test bodies."""
from pathlib import Path

def extend(fixtures):
    result = dict(fixtures)
    result['kj5/i4.java'] = (Path(__file__).parent / 'fixtures/forward/kj5/i4.java').read_text()
    result['android/app/Dialog.java'] = 'package android.app;public class Dialog implements android.content.DialogInterface {public void cancel(){}public void dismiss(){}}'
    result['android/app/AlertDialog.java'] = result['android/app/AlertDialog.java'].replace('implements android.content.DialogInterface', 'extends Dialog')
    methods = [
        ('com/tencent/mm/ui/chatting/viewitems/o0', 'a', 'kj5.i4 menu,android.view.View view,android.view.ContextMenu.ContextMenuInfo info'),
        ('com/tencent/mm/ui/chatting/viewitems/r0', 'onMMMenuItemSelected', 'android.view.MenuItem item,int index'),
        ('com/tencent/mm/ui/chatting/component/m5', 'onCreateMMMenu', 'kj5.i4 menu'),
        ('com/tencent/mm/ui/chatting/component/n5', 'onMMMenuItemSelected', 'android.view.MenuItem item,int index'),
        ('com/tencent/mm/ui/chatting/component/b5', 'v0', ''),
        ('com/tencent/mm/plugin/sns/ui/listener/h1', 'onCreateContextMenu', 'android.view.ContextMenu menu,android.view.View view,android.view.ContextMenu.ContextMenuInfo info'),
    ]
    methods += [(owner, 'onMMMenuItemSelected', 'android.view.MenuItem item,int index') for owner in ['com/tencent/mm/plugin/sns/ui/listener/c', 'gk4/c', 'gk4/d', 'gk4/n0']]
    methods += [('com/tencent/mm/plugin/fav/ui/'+name, 'a', 'kj5.i4 menu,android.view.View view,android.view.ContextMenu.ContextMenuInfo info') for name in ['gc','ea']]
    methods += [('com/tencent/mm/plugin/fav/ui/'+name, 'onCreateContextMenu', 'android.view.ContextMenu menu,android.view.View view,android.view.ContextMenu.ContextMenuInfo info') for name in ['v1','w4']]
    methods += [('com/tencent/mm/plugin/fav/ui/'+name, 'onMMMenuItemSelected', 'android.view.MenuItem item,int index') for name in ['hc','ia','a2','a5']]
    for owner, name, args in methods:
        package, simple = owner.rsplit('/',1)
        result[owner+'.java'] = 'package '+package.replace('/','.')+';public class '+simple+' {public void '+name+'('+args+') {}}'
    result['com/tencent/mm/plugin/sns/ui/listener/c.java'] = result['com/tencent/mm/plugin/sns/ui/listener/c.java'].replace('public class c {', 'public class c {public android.view.View e;public com.tencent.mm.protocal.protobuf.TimeLineObject g;public void e(android.view.View view,String id,com.tencent.mm.protocal.protobuf.TimeLineObject timeline){e=view;g=timeline;}')
    result['com/tencent/mm/protocal/protobuf/TimeLineObject.java'] = 'package com.tencent.mm.protocal.protobuf;public class TimeLineObject {public String Id,ContentDesc;public pc5.da0 ContentObj;}'
    result['pc5/da0.java'] = 'package pc5;public class da0 {public int e;public java.util.LinkedList<jp4> h=new java.util.LinkedList<>();}'
    result['com/tencent/mm/ui/chatting/component/l5.java'] = 'package com.tencent.mm.ui.chatting.component;public class l5 {public b5 d;public l5(b5 value){d=value;}}'
    result['com/tencent/mm/ui/chatting/component/n5.java'] = result['com/tencent/mm/ui/chatting/component/n5.java'].replace('public class n5 {', 'public class n5 {public java.util.List d;public l5 g;')
    result['com/tencent/mm/ui/chatting/component/b5.java'] = result['com/tencent/mm/ui/chatting/component/b5.java'].replace('public class b5 {', 'public class b5 {public static int exits;public static boolean fail;').replace('public void v0() {}', 'public void v0() {if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper())throw new AssertionError("Exit requires UI");if(fail)throw new IllegalStateException("Exit fixture");exits++;}')
    result['com/tencent/mm/storage/e9.java'] = result['com/tencent/mm/storage/e9.java'].replace('public class e9 {', 'public class e9 {public static final java.util.concurrent.atomic.AtomicInteger snapshotReads=new java.util.concurrent.atomic.AtomicInteger(),mainSnapshotReads=new java.util.concurrent.atomic.AtomicInteger();public String getContent(){snapshotReads.incrementAndGet();if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())mainSnapshotReads.incrementAndGet();return field_content;}')
    # Real 3180 hierarchy: onDestroy is inherited, never declared on MsgRetransmitUI.
    result['com/tencent/mm/ui/MMBaseActivity.java'] = 'package com.tencent.mm.ui;public class MMBaseActivity extends android.app.Activity {public void onDestroy(){}}'
    result['com/tencent/mm/ui/transmit/MsgRetransmitUI.java'] = result['com/tencent/mm/ui/transmit/MsgRetransmitUI.java'].replace('extends android.app.Activity', 'extends com.tencent.mm.ui.MMBaseActivity')
    result['l51/l0.java'] = result['l51/l0.java'].replace('public String C2', 'public b0 x3(String talker,long id){return null;}public String C2')
    result.update({
        'l51/b0.java': 'package l51;public class b0 {}',
        'hm3/k.java': 'package hm3;public class k {}',
        'mq5/y0.java': 'package mq5;public class y0 {public static hm3.k a(com.tencent.mm.storage.e9 message,l51.b0 record){return null;}}',
        'dm3/y.java': 'package dm3;public class y {public int e,n,o,p,u,r;public String h,m;public byte[] y;}',
        'dm3/z.java': 'package dm3;public class z {public y Z0(String path,String contacts,int count,int mode){return new y();}}',
        'dm3/k0.java': 'package dm3;public class k0 {public static z cj(){return new z();}}',
        'dm3/g0.java': '''package dm3;public class g0 extends com.tencent.mm.modelbase.m1 {
            public final y info;public g0(y value,boolean flag,int mode){info=value;}
            public void onGYNetEnd(int a,int b,int c,String text,com.tencent.mm.network.y0 net,byte[] data) {}}''',
        'com/tencent/mm/network/y0.java': 'package com.tencent.mm.network;public class y0 {}',
        'pc5/kk0.java': result['pc5/kk0.java'].replace('public class kk0 {', 'public class kk0 {public String d,m;public int e,f,h,q;public p16 g;public byte[] toByteArray(){return new byte[]{1};}'),
        'pc5/p16.java': 'package pc5;public class p16 {}',
        'b41/h9.java': 'package b41;public class h9 {public static com.tencent.mm.modelbase.r1 e(){return new com.tencent.mm.modelbase.r1();}}',
        'pc5/jp4.java': 'package pc5;public class jp4 {}',
        'mh4/s0.java': 'package mh4;public class s0 {}',
        'mh4/z0.java': 'package mh4;public class z0 {public static String J(pc5.jp4 media){return "";}}',
        'com/tencent/mm/storage/r7.java': 'package com.tencent.mm.storage;public class r7 {}',
        'com/tencent/mm/plugin/sns/model/p4.java': '''package com.tencent.mm.plugin.sns.model;public class p4 {
            public static String ej(){return "";}public static n0 Gj(){return new n0();}public static t7 Tj(){return new t7();}
            public static com.tencent.mm.plugin.sns.storage.f2 Jj(){return new com.tencent.mm.plugin.sns.storage.f2();}}''',
        'com/tencent/mm/plugin/sns/model/n0.java': 'package com.tencent.mm.plugin.sns.model;public class n0 {public boolean d(pc5.jp4 m,int t,mh4.s0 o,com.tencent.mm.storage.r7 r){return false;}}',
        'com/tencent/mm/plugin/sns/model/t7.java': 'package com.tencent.mm.plugin.sns.model;public class t7 {public boolean m(pc5.jp4 a,int b,String c,boolean d,boolean e,int f,String g){return false;}}',
        'com/tencent/mm/plugin/sns/model/j6.java': 'package com.tencent.mm.plugin.sns.model;public class j6 {public static String d(String root,String id){return "";}}',
        'com/tencent/mm/plugin/sns/model/j7.java': 'package com.tencent.mm.plugin.sns.model;public class j7 {public static String p(pc5.jp4 m){return "";}public static String q(pc5.jp4 m){return "";}public static String o(String s,pc5.jp4 m){return "";}}',
        'com/tencent/mm/plugin/sns/storage/f2.java': 'package com.tencent.mm.plugin.sns.storage;public class f2 {public SnsInfo L1(long id){return null;}}',
        'com/tencent/mm/plugin/sns/storage/SnsInfo.java': 'package com.tencent.mm.plugin.sns.storage;public class SnsInfo {}',
        'pc5/lj6.java': 'package pc5;public class lj6 {public java.util.List<Long> d=java.util.List.of();}',
        'jk4/p.java': 'package jk4;public class p {public pc5.lj6 k1(){return new pc5.lj6();}}',
        'fk4/u0.java': 'package fk4;public class u0 {public Object invokeSuspend(Object value){return value;}}',
    })
    result['android/os/Bundle.java'] = result['android/os/Bundle.java'].replace('public void putBinder', '''public void putBooleanArray(String key,boolean[] value){extra.put(key,value);}public boolean[] getBooleanArray(String key){return (boolean[])extra.get(key);}
        public void putIntegerArrayList(String key,java.util.ArrayList<Integer> value){extra.put(key,value);}public java.util.ArrayList<Integer> getIntegerArrayList(String key){return (java.util.ArrayList<Integer>)extra.get(key);}public void putBinder''')
    result['android/content/Intent.java'] = result['android/content/Intent.java'].replace('public Intent putStringArrayListExtra', 'public java.util.ArrayList<String> getStringArrayListExtra(String key){return (java.util.ArrayList<String>)values.get(key);}public Intent putStringArrayListExtra')
    result['android/view/View.java'] = result['android/view/View.java'].replace('public void setLongClickable(boolean value){}',
        'private boolean longClickable;public boolean isLongClickable(){return longClickable;}public void setLongClickable(boolean value){longClickable=value;}')
    result['android/content/res/Resources.java'] = result['android/content/res/Resources.java'].replace('return 0;', 'return name.equals("icons_filled_share")?shareIcon:0;').replace('public class Resources {', 'public class Resources {public static int shareIcon;')
    result['android/os/Handler.java'] = result['android/os/Handler.java'].replace('new java.util.HashSet<>()','java.util.concurrent.ConcurrentHashMap.newKeySet()')
    result['com/tencent/mm/modelbase/r1.java'] = result['com/tencent/mm/modelbase/r1.java'].replace(
        'public boolean g(m1 request){sent.add(request);return true;}', '''public static boolean throwAfterAccept;
        public boolean g(m1 request){if(failing)return false;sent.add(request);if(throwAfterAccept)throw new IllegalStateException("native entered");return true;}''')
    result['wb0/b.java'] = result['wb0/b.java'].replace('public String tj',
        'public static String voicePath="";public static boolean voicePathFails;public String Dj(com.tencent.mm.storage.e9 message,String name,boolean write){if(write)throw new AssertionError("Read only");if(voicePathFails)throw new IllegalStateException("Path fixture");return voicePath;}public String tj')
    result['ph5/n0.java'] = result['ph5/n0.java'].replace('if(type==qv.h1.class)', 'if(type==rn3.u0.class)return new wb0.b();if(type==qv.h1.class)')
    result['v61/o.java'] = result['v61/o.java'].replace('cdn=false;', 'if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper())throw new IllegalStateException("Native timer requires Looper");cdn=false;').replace('cdn=true;', 'if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper())throw new IllegalStateException("Native timer requires Looper");cdn=true;')
    return result
