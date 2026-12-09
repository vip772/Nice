"""Reviewed forward declarations with explicit JVM Android/native test bodies."""
from pathlib import Path

def extend(fixtures):
    result = dict(fixtures)
    result["android/os/Bundle.java"] = result["android/os/Bundle.java"].replace("public void putBinder", "public void putAll(Bundle other){values.putAll(other.values);extra.putAll(other.extra);}public void putBinder")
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
    result['l51/l0.java'] = result['l51/l0.java'].replace('public String C2', 'public b0 x3(String talker,long id){return mq5.y0.live==null?null:new b0();}public String C2')
    result.update({
        'l51/b0.java': 'package l51;public class b0 {}',
        'hm3/k.java': 'package hm3;public class k {private final String first,second;private int calls;public k(String first,String second){this.first=first;this.second=second;}public String a(){return calls++==0?first:second;}public String b(){return a();}}',
        'mq5/y0.java': 'package mq5;public class y0 {public static hm3.k live;public static hm3.k a(com.tencent.mm.storage.e9 message,l51.b0 record){return live;}}',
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
        'pc5/jp4.java': 'package pc5;public class jp4 {public String d,g,i,o,q;public int e,n;}',
        'mh4/s0.java': 'package mh4;public class s0 {}',
        'mh4/z0.java': 'package mh4;public class z0 {public static String J(pc5.jp4 media){return "big_"+media.d;}}',
        'com/tencent/mm/storage/r7.java': 'package com.tencent.mm.storage;public class r7 {public final String a;private r7(String v){a=v;}public static final r7 c=new r7("timeline");}',
        'com/tencent/mm/plugin/sns/model/p4.java': '''package com.tencent.mm.plugin.sns.model;public class p4 {
            public static String ej(){return "vfs://sns/";}public static n0 Gj(){return new n0();}public static t7 Tj(){return new t7();}
            public static com.tencent.mm.plugin.sns.storage.f2 Jj(){return new com.tencent.mm.plugin.sns.storage.f2();}}''',
        'com/tencent/mm/plugin/sns/model/n0.java': 'package com.tencent.mm.plugin.sns.model;public class n0 {public boolean d(pc5.jp4 m,int t,mh4.s0 o,com.tencent.mm.storage.r7 r){return false;}}',
        'com/tencent/mm/plugin/sns/model/t7.java': 'package com.tencent.mm.plugin.sns.model;public class t7 {public boolean m(pc5.jp4 a,int b,String c,boolean d,boolean e,int f,String g){return false;}}',
        'com/tencent/mm/plugin/sns/model/j6.java': 'package com.tencent.mm.plugin.sns.model;public class j6 {public static String d(String root,String id){return root+id+"/";}}',
        'com/tencent/mm/plugin/sns/model/j7.java': 'package com.tencent.mm.plugin.sns.model;public class j7 {public static String videoPath="vfs://sns-video";public static int localCalls;public static String localId;public static String p(pc5.jp4 m){localCalls++;return videoPath;}public static String q(pc5.jp4 m){return "vfs://sns-thumb";}public static String o(String s,pc5.jp4 m){localId=s;return "";}}',
        'com/tencent/mm/plugin/sns/storage/f2.java': 'package com.tencent.mm.plugin.sns.storage;public class f2 {public static long queried;public SnsInfo L1(long id){queried=id;return new SnsInfo();}}',
        'com/tencent/mm/plugin/sns/storage/SnsInfo.java': 'package com.tencent.mm.plugin.sns.storage;public class SnsInfo {public static String localId="sns_table_9";public String getLocalid(){return localId;}}',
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
    result['ph5/n0.java'] = result['ph5/n0.java'].replace('if(type==rn3.u0.class)', 'if(type==tc2.h6.class)return new com.tencent.mm.plugin.fav.o();if(type==rn3.u0.class)')
    # 3180 favorite menu generations, exact row holder, adapters and recipient pages.
    result['android/widget/AdapterView.java'] = 'package android.widget;public class AdapterView<T> extends android.view.View {public AdapterView(android.content.Context c){super(c);}}'
    result['android/widget/ListView.java'] = 'package android.widget;public class ListView extends AdapterView<Object> {public int headers;public ListView(android.content.Context c){super(c);}public int getHeaderViewsCount(){return headers;}}'
    result['zd2/g.java'] = 'package zd2;public class g {public tc2.m3 a;public g(tc2.m3 item){a=item;}}'
    result['com/tencent/mm/plugin/fav/ui/adapter/c.java'] = 'package com.tencent.mm.plugin.fav.ui.adapter;public class c {public java.util.List<tc2.m3> rows=java.util.List.of();public tc2.m3 i(int index){return index<0||index>=rows.size()?null:rows.get(index);}}'
    result['com/tencent/mm/plugin/fav/ui/la.java'] = 'package com.tencent.mm.plugin.fav.ui;public class la {public com.tencent.mm.plugin.fav.ui.adapter.c n;public android.widget.ListView list;public android.widget.ListView J7(){return list;}}'
    for page, adapter, list_name in [('FavoriteIndexUI','W','h'),('FavSearchUI','n','q'),('FavFilterUI','o','p'),('FavSelectUI','X','h')]:
        result['com/tencent/mm/plugin/fav/ui/'+page+'.java'] = ('package com.tencent.mm.plugin.fav.ui;public class '+page+' extends android.app.Activity {'
            +'public com.tencent.mm.plugin.fav.ui.adapter.c '+adapter+'=new com.tencent.mm.plugin.fav.ui.adapter.c();public android.widget.ListView '+list_name+'=new android.widget.ListView(this);'
            +'public void onItemClick(android.widget.AdapterView parent,android.view.View view,int position,long id) {}}')
    for name in ['o9','j2','p5']:
        result['com/tencent/mm/plugin/fav/ui/'+name+'.java'] = 'package com.tencent.mm.plugin.fav.ui;public class '+name+' {public void onItemClick(android.widget.AdapterView parent,android.view.View view,int position,long id){}}'
    result['de2/m.java'] = 'package de2;public class m {public tc2.m3 b;public void a(kj5.i4 menu,android.view.View view,android.view.ContextMenu.ContextMenuInfo info){}}'
    result['de2/n.java'] = 'package de2;public class n {public void onMMMenuItemSelected(android.view.MenuItem item,int index){}}'
    for name, fields in [('gc','public FavoriteIndexUI c;public int a;'),('ea','public la a;public int b;'),('v1','public FavFilterUI e;public int d;'),('w4','public FavSearchUI e;public int d;')]:
        key='com/tencent/mm/plugin/fav/ui/'+name+'.java'
        result[key] = result[key].replace('public class '+name+' {','public class '+name+' {'+fields)
    result['tc2/h5.java'] = 'package tc2;public interface h5 {java.util.Map<Long,m3> rows=new java.util.concurrent.ConcurrentHashMap<>();tc2.m3 H(long id);}'
    result['com/tencent/mm/plugin/fav/o.java'] = 'package com.tencent.mm.plugin.fav;public class o implements tc2.h6 {public tc2.h5 sj(){return id->tc2.h5.rows.getOrDefault(id,id==1?tc2.m3.item:null);}}'
    result['pc5/rq0.java'] = result['pc5/rq0.java'].replace('public int I;', 'public int I,y=7500;')
    result['tc2/s2.java'] = """package tc2;public class s2 {
 public static volatile int downloads;public static String path="vfs://favorite";
 public static boolean downloadMakesAvailable,failDownload,ignoreInterrupt;
 public static volatile java.util.concurrent.CountDownLatch entered,release;
 public static String y(pc5.rq0 d){return path;}
 public static void F0(m3 m,boolean b){
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Download on UI");
  downloads++;if(entered!=null)entered.countDown();var gate=release;
  if(gate!=null){boolean ready=false;while(!ready)try{gate.await();ready=true;}catch(InterruptedException e){if(!ignoreInterrupt){Thread.currentThread().interrupt();return;}}}
  if(failDownload)throw new IllegalStateException("Download fixture");
  if(downloadMakesAvailable)com.tencent.mm.vfs.z6.exists=true;
 }}"""
    result['android/os/ParcelFileDescriptor.java'] = """package android.os;
public final class ParcelFileDescriptor implements java.io.Closeable,android.os.Parcelable {
 public int describeContents(){return 1;}public void writeToParcel(android.os.Parcel parcel,int flags){}
 public static final int MODE_READ_ONLY=0x10000000;
 public static final java.util.concurrent.atomic.AtomicInteger opened=new java.util.concurrent.atomic.AtomicInteger();
 private java.io.RandomAccessFile file;private ParcelFileDescriptor(java.io.File path)throws java.io.IOException {file=new java.io.RandomAccessFile(path,"r");opened.incrementAndGet();}
 public static ParcelFileDescriptor open(java.io.File path,int mode)throws java.io.IOException {if(mode!=MODE_READ_ONLY)throw new AssertionError("Read only");return new ParcelFileDescriptor(path);}
 public java.io.FileDescriptor getFileDescriptor()throws java.io.IOException {return file.getFD();}
 public void close()throws java.io.IOException {if(file!=null){var prior=file;file=null;opened.decrementAndGet();prior.close();}}
}"""
    result['android/media/MediaMetadataRetriever.java'] = result['android/media/MediaMetadataRetriever.java'].replace(
        'public String extractMetadata(int key){return null;}', 'public static String duration;public String extractMetadata(int key){return duration;}')
    result['com/tencent/mm/ui/MMActivity.java'] = 'package com.tencent.mm.ui;public class MMActivity extends MMBaseActivity {public boolean optionEnabled;public void enableOptionMenu(boolean enabled){optionEnabled=enabled;}}'
    result['com/tencent/mm/plugin/sns/ui/SnsUploadUI.java'] = """package com.tencent.mm.plugin.sns.ui;
public class SnsUploadUI extends com.tencent.mm.ui.MMActivity {
 public static boolean resetFails;public int resets,navs,commits;public String editedText="edited text",location="chosen location";
 public android.view.View overlay;
 public void F7(android.os.Bundle state){if(resetFails)throw new IllegalStateException("Reset fixture");resets++;}
 public void L7(){navs++;enableOptionMenu(true);}
 public void addContentView(android.view.View view,android.view.ViewGroup.LayoutParams lp){overlay=view;}
} """
    # Java nested name must match the real anonymous class binary name SnsUploadUI$10.
    result['com/tencent/mm/plugin/sns/ui/SnsUploadUI$10.java'] = """package com.tencent.mm.plugin.sns.ui;
public class SnsUploadUI$10 implements android.view.MenuItem.OnMenuItemClickListener {
 public final SnsUploadUI e;public SnsUploadUI$10(SnsUploadUI page){e=page;}
 public boolean onMenuItemClick(android.view.MenuItem item){e.commits++;return false;}}
"""
    result['android/widget/FrameLayout.java'] = 'package android.widget;public class FrameLayout extends android.view.ViewGroup {public FrameLayout(android.content.Context c){super(c);}public static class LayoutParams extends android.view.ViewGroup.LayoutParams {public int gravity;public LayoutParams(int w,int h){super(w,h);}public LayoutParams(int w,int h,int g){super(w,h);gravity=g;}}}'
    result['android/widget/ProgressBar.java'] = 'package android.widget;public class ProgressBar extends android.view.View {public ProgressBar(android.content.Context c){super(c);}}'
    result['android/app/Activity.java'] = result['android/app/Activity.java'].replace('public class Activity', 'public class Activity').replace('{','{public void addContentView(android.view.View v,android.view.ViewGroup.LayoutParams lp){}',1)
    result['android/view/ViewGroup.java'] = result['android/view/ViewGroup.java'].replace('public void removeViewAt(', 'public void removeAllViews(){while(getChildCount()>0)removeView(getChildAt(0));}public void removeViewAt(')
    result['android/system/OsConstants.java'] = 'package android.system;public final class OsConstants {public static final int ENOENT=2,ENOTDIR=20,EACCES=13;}'
    result['android/system/ErrnoException.java'] = 'package android.system;public class ErrnoException extends Exception {public final int errno;public ErrnoException(String functionName,int value){super(functionName+":"+value);errno=value;}}'
    result['com/tencent/mm/vfs/z6.java'] = result['com/tencent/mm/vfs/z6.java'].replace('public static java.io.InputStream E(String p){', 'public static volatile java.util.concurrent.CountDownLatch entered,release;\npublic static final java.util.concurrent.atomic.AtomicInteger activeReads=new java.util.concurrent.atomic.AtomicInteger(),maxReads=new java.util.concurrent.atomic.AtomicInteger();\npublic static volatile String missingPath,notDirectoryPath,accessDeniedPath,ioFailurePath,readFailurePath;\npublic static volatile Throwable lastFailure;\nprivate static java.io.FileNotFoundException missing(String path,int errno){var failure=new java.io.FileNotFoundException(path);failure.initCause(new android.system.ErrnoException("open",errno));lastFailure=failure;return failure;}\npublic static java.io.InputStream E(String p) throws java.io.IOException {\n if(p.equals(missingPath))throw missing(p,android.system.OsConstants.ENOENT);\n if(p.equals(notDirectoryPath))throw missing(p,android.system.OsConstants.ENOTDIR);\n if(p.equals(accessDeniedPath))throw missing(p,android.system.OsConstants.EACCES);\n if(p.equals(ioFailurePath)){var failure=new java.io.IOException("fixture VFS I/O");lastFailure=failure;throw failure;}\n if(p.equals(readFailurePath)){var failure=missing(p,android.system.OsConstants.ENOENT);return new java.io.InputStream(){public int read()throws java.io.IOException{throw failure;}public int read(byte[] b,int o,int n)throws java.io.IOException{throw failure;}};}\n if(p.startsWith("vfs://sns")) {\n  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Media read on UI");\n  int active=activeReads.incrementAndGet();maxReads.accumulateAndGet(active,Math::max);\n  try{if(entered!=null)entered.countDown();var gate=release;while(gate!=null&&gate.getCount()>0)try{gate.await();}catch(InterruptedException ignored){}}\n  finally{activeReads.decrementAndGet();}\n }\n')
    result['android/graphics/BitmapFactory.java'] = 'package android.graphics;public class BitmapFactory {public static class Options {public boolean inJustDecodeBounds;public int outWidth,outHeight;}public static Bitmap decodeFile(String path,Options options){options.outWidth=64;options.outHeight=64;return null;}}'
    # Opt the reviewed native stored-emoji dispatch into mixed-group forwarding checks.
    result['ph5/n0.java'] = result['ph5/n0.java'].replace('if(type==rn3.u0.class)',
        'if(type==com.tencent.mm.feature.emoji.b0.class)return new com.tencent.mm.feature.emoji.b0();if(type==rn3.u0.class)')
    result['com/tencent/mm/feature/emoji/b0.java'] = result['com/tencent/mm/feature/emoji/b0.java'].replace(
        'b72.h fj(){throw new AssertionError();}', 'b72.h fj(){return new b72.h();}')
    result['com/tencent/mm/storage/emotion/EmojiInfo.java'] = result['com/tencent/mm/storage/emotion/EmojiInfo.java'].replace(
        'EmojiInfo(String path){throw new AssertionError();}', 'EmojiInfo(String path){}')
    result['b72/h.java'] = """package b72;public class h {
      public static final java.util.List<String> submitted=new java.util.concurrent.CopyOnWriteArrayList<>();
      public com.tencent.mm.storage.emotion.EmojiInfo N(String md5){
        if(!"0123456789abcdef0123456789abcdef".equals(md5))return null;
        var info=new com.tencent.mm.storage.emotion.EmojiInfo("");info.field_md5=md5;info.field_size=16;
        info.field_type=2;info.field_content="";return info;
      }
      public String v(){throw new AssertionError("Unselected emoji file import");}
      public void Y(String talker,com.tencent.mm.storage.emotion.EmojiInfo info,com.tencent.mm.storage.e9 msg,p95.d ready,int flags){
        if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Emoji I/O on main");
        submitted.add(talker+":"+info.field_md5);
      }
    }"""
    return result
