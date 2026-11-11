"""Declaration-only host/Android fixtures for full transfer installation; production classes stay real."""
from pathlib import Path
import ast


def fixtures(root: Path):
    def literal(script, variable='fixtures'):
        tree = ast.parse((root / 'scripts' / script).read_text())
        return next(ast.literal_eval(node.value) for node in tree.body if isinstance(node, ast.Assign)
                    and any(isinstance(target, ast.Name) and target.id == variable for target in node.targets))

    result = {name: text for name, text in literal('check_payment_favorite_runtime.py', 'f').items()
              if name.startswith(('tc2/', 'pc5/', 'com/tencent/'))}
    result.update({name: text for name, text in literal('check_payment_video_runtime.py').items()
                   if name.startswith(('qs5/', 's61/'))})
    # check_transfer_api extends another suite's fixture map; use explicit declarations here.
    result.update({
        'android/os/Build.java': 'package android.os;public class Build {public static class VERSION {public static final int SDK_INT=36;}}',
        'android/content/pm/PackageInfo.java': 'package android.content.pm;public class PackageInfo {public long lastUpdateTime;public int versionCode=3180;public long getLongVersionCode(){return versionCode;}}',
        'android/content/pm/ApplicationInfo.java': 'package android.content.pm;public class ApplicationInfo {public String sourceDir=System.getProperty("nice.install.source");public String[] splitSourceDirs;}',
        'android/content/pm/PackageManager.java': 'package android.content.pm;public class PackageManager {public PackageInfo getPackageInfo(String name,int flags){return new PackageInfo();}}',
        'android/content/Context.java': '''package android.content;public class Context {
 public Context getApplicationContext(){return this;}
 public java.io.File getFilesDir(){return new java.io.File(System.getProperty("nice.install.files"));}
 public java.io.File getCacheDir(){return getFilesDir();}
 public String getPackageName(){return "com.tencent.mm";}
 public ClassLoader getClassLoader(){return getClass().getClassLoader();}
 public android.content.pm.PackageManager getPackageManager(){return new android.content.pm.PackageManager();}
 public android.content.pm.ApplicationInfo getApplicationInfo(){return new android.content.pm.ApplicationInfo();}
}''',
        'android/app/Application.java': 'package android.app;public class Application extends android.content.Context {public static String getProcessName(){return "com.tencent.mm";}}',
        'android/os/Handler.java': '''package android.os;public final class Handler {
 public static int pendingTimers;private final java.util.Set<Runnable> pending=new java.util.HashSet<>();public Handler(){}public Handler(Looper looper){}
 public boolean post(Runnable action){Looper.onMain(action);return true;}
 public boolean postDelayed(Runnable action,long delay){if(pending.add(action))pendingTimers++;return true;}
 public void removeCallbacks(Runnable action){if(pending.remove(action))pendingTimers--;}
 public void removeCallbacksAndMessages(Object token){pendingTimers-=pending.size();pending.clear();}
}''',
        'com/tencent/mm/plugin/remittance/model/a1.java': 'package com.tencent.mm.plugin.remittance.model;public class a1 {}',
        'com/tencent/mm/plugin/remittance/model/h1.java': '''package com.tencent.mm.plugin.remittance.model;
public class h1 extends com.tencent.mm.modelbase.m1 {
 public h1(int scene,String tx,String id,int time,String room,String attach){throw new AssertionError("No query during installation");}
 public static a1 I(org.json.JSONObject response){throw new AssertionError("No host account parse during installation");}
 public void onGYNetEnd(int error,String message,org.json.JSONObject response){}
}''',
        'com/tencent/mm/plugin/remittance/model/n0.java': '''package com.tencent.mm.plugin.remittance.model;
public class n0 extends com.tencent.mm.modelbase.m1 {
 public final Object[] arguments;
 public n0(String tx,String id,int fee,String op,String user,int time,String continuation,String room,int account,String bind,java.util.Map subtitles,long subId,String display,String attach){
  if(!Boolean.getBoolean("nice.transfer.message.flow"))throw new AssertionError("No operation during installation");
  arguments=new Object[]{tx,id,fee,op,user,time,continuation,room,account,bind,subtitles,subId,display,attach};
 }
 public void setProcessName(String name){}
}''',
        'v51/r0.java': '''package v51;public class r0 extends com.tencent.mm.modelbase.m1 {
 public r0(String talker,String text,int type,int flags,long id,String source){throw new AssertionError("No text request during installation");}
 public r0(String talker,String text,int type,int flags,Object users,String source){throw new AssertionError("No mention request during installation");}
}''',
        'com/tencent/mm/storage/e9.java': 'package com.tencent.mm.storage;public class e9 {}',
        'com/tencent/mm/storage/f9.java': 'package com.tencent.mm.storage;public class f9 {public long Bb(e9 message,boolean notify){return 1;}}',
        'dx0/r.java': 'package dx0;public class r {public static r v(String xml){throw new AssertionError();}}',
        'com/tencent/mm/plugin/msg/MsgIdTalker.java': 'package com.tencent.mm.plugin.msg;public class MsgIdTalker {public MsgIdTalker(long id,String talker){throw new AssertionError();}}',
        'com/tencent/mm/pluginsdk/model/app/k0.java': '''package com.tencent.mm.pluginsdk.model.app;public class k0 {
 public static android.util.Pair M(dx0.r app,String a,String b,String c,String d,byte[] data,String e,String f,String g,com.tencent.mm.plugin.msg.MsgIdTalker id,boolean flag,String h,String i){throw new AssertionError();}
 public static String k(){throw new AssertionError();}public static String f(String a,String b,String c){throw new AssertionError();}
 public static int D(com.tencent.mm.opensdk.modelmsg.WXMediaMessage message,String a,String b,String c,int d,String e){throw new AssertionError();}
}''',
        'rn3/a1.java': 'package rn3;public interface a1 {}',
        'ph5/n0.java': 'package ph5;public class n0 {public static Object c(Class type){throw new AssertionError("No host service lookup during installation");}}',
        'b41/k7.java': 'package b41;public interface k7 {}',
        'qs5/v5.java': 'package qs5;public class v5 implements rn3.a1 {public void ij(android.content.Context context,String a,String b,int flags,String c,String d,b41.k7 callback){throw new AssertionError();}}',
        'v61/d1.java': 'package v61;public class d1 {public static String h(String a,String b){throw new AssertionError();}public static void u(String a,int b,int c,com.tencent.mm.storage.e9 d,String e){throw new AssertionError();}public static void b(String path){throw new AssertionError();}}',
        'qv/h1.java': 'package qv;public interface h1 {}',
        'ou5/x.java': 'package ou5;public class x {public static final x j=new x();}',
        'pv/p0.java': 'package pv;public class p0 {public String ej(ou5.x key,String name,boolean create){throw new AssertionError();}}',
        'v61/o.java': 'package v61;public class o extends com.tencent.mm.modelbase.m1 {public o(String path,int type){throw new AssertionError();}public o(String path,boolean flag){throw new AssertionError();}}',
        'com/tencent/mm/feature/emoji/b0.java': 'package com.tencent.mm.feature.emoji;public class b0 {public b72.h fj(){throw new AssertionError();}}',
        'com/tencent/mm/storage/emotion/EmojiInfo.java': '''package com.tencent.mm.storage.emotion;public class EmojiInfo {
 public String field_md5,field_groupId,field_name,field_content;public int field_catalog,field_type,field_size,field_start,field_state,field_reserved4,field_temp;
 public EmojiInfo(String path){throw new AssertionError();}
}''',
        'b72/h.java': 'package b72;public class h {public com.tencent.mm.storage.emotion.EmojiInfo N(String md5){throw new AssertionError();}public String v(){throw new AssertionError();}public void Y(String talker,com.tencent.mm.storage.emotion.EmojiInfo info,com.tencent.mm.storage.e9 message,p95.d callback,int flags){throw new AssertionError();}}',
        'p95/d.java': 'package p95;public interface d {}',
        'com/tencent/mm/plugin/emoji/model/EmojiLogic.java': 'package com.tencent.mm.plugin.emoji.model;public class EmojiLogic {public static String p(String a,String b,String c){throw new AssertionError();}}',
        'com/tencent/mm/opensdk/modelmsg/WXMediaMessage.java': 'package com.tencent.mm.opensdk.modelmsg;public class WXMediaMessage {public Object mediaObject;public String title,description;public byte[] thumbData;}',
        'com/tencent/mm/opensdk/modelmsg/WXFileObject.java': 'package com.tencent.mm.opensdk.modelmsg;public class WXFileObject {public WXFileObject(String path){throw new AssertionError();}}',
        'com/tencent/mm/opensdk/modelmsg/WXMiniProgramObject.java': 'package com.tencent.mm.opensdk.modelmsg;public class WXMiniProgramObject {public String userName,path,webpageUrl;public int miniprogramType;}',
    })
    result['android/util/AtomicFile.java'] = literal('check_transfer_accounts.py')['android/util/AtomicFile.java']
    assert not any(name.startswith('com/nice/') for name in result), 'Production substitutes forbidden'
    return result
