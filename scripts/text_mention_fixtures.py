"""Exact 3180 outbound text/reply descriptors with explicit JVM native bodies."""


def native_types():
    return {
        'com/tencent/mm/ui/chatting/component/om.java': '''package com.tencent.mm.ui.chatting.component;
public class om extends a {public void Q(int request,int result,android.content.Intent intent){}}
''',
        'com/tencent/mm/ui/chatting/component/pm.java': '''package com.tencent.mm.ui.chatting.component;
public class pm implements Runnable {
    public final String i,m,n; public final int o; public final boolean d; public final om u;
    public final java.util.Map<String,String> p;
    public pm(om composer,boolean local,String name,com.tencent.mm.storage.y3 contact,String suffix,boolean trace,
              String current,String room,String body,int flags,java.util.Map<String,String> source,
              String quote,String biz,tn3.f4 ticket,android.content.Context context){i=current;m=room;n=body;o=flags;p=source;d=local;u=composer;}
    public void run(){}
}
''',
        'tn3/f4.java': 'package tn3;public class f4 {}',
        'com/tencent/mm/ui/chatting/component/a.java': "package com.tencent.mm.ui.chatting.component;public class a {public gk5.d d=new gk5.d();}",
        'com/tencent/mm/storage/ba.java': "package com.tencent.mm.storage;public class ba {public com.tencent.mm.storage.e9 a;}",
        'com/tencent/mm/pluginsdk/ui/chat/n5.java': "package com.tencent.mm.pluginsdk.ui.chat;public interface n5 {String c();}",
    }


def extend(fixtures):
    fixtures = dict(fixtures)
    key = 'com/nice/mm/runtime/host/HostDirectory.java'
    anchor = 'public java.util.List<String> members(String talker){return memberIds;}'
    assert anchor in fixtures[key]
    fixtures[key] = fixtures[key].replace(anchor, anchor + """
 public static volatile Runnable textRead;
 public static volatile Object textDatabase;
 public java.util.List<String> members(Object db,String room){
   if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper() || db!=databaseIdentity() || !room.endsWith("@chatroom"))
      throw new AssertionError("Specified roster must use the captured database on a worker");
   Runnable action=textRead; if(action!=null)action.run(); return memberIds;
 }
 public String[] specifiedMemberAvatars(Object db,java.util.List<String> ids,Runnable checkpoint){
   checkpoint.run(); if(db!=databaseIdentity())throw new AssertionError("Wrong avatar account");
   return ids.stream().map(id->"https://example.invalid/avatar/"+id).toArray(String[]::new);
 }
""").replace('databaseIdentity(){return wrapper;}',
             'databaseIdentity(){return textDatabase==null?wrapper:textDatabase;}').replace('db!=wrapper', 'db!=databaseIdentity()')
    key = 'gp0/j1.java'
    fixtures[key] = fixtures[key].replace('public static final Store store=', 'public static volatile Store store=')
    key = 'com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java'
    fixtures[key] = fixtures[key].replace('public long quote;', """
 public final android.widget.LinearLayout L=new android.widget.LinearLayout(getContext()); public n5 e4;
 public boolean V0(String text,Integer flags,java.util.HashMap<?,?> source){throw new AssertionError("Use native reply fixture");}
 public long quote;""")
    key = 'com/tencent/mm/ui/chatting/viewitems/ps.java'
    if key not in fixtures:
        fixtures[key] = 'package com.tencent.mm.ui.chatting.viewitems;public class ps {public com.tencent.mm.storage.e9 c(){return null;}}'
    key = 'android/content/ContentResolver.java'
    fixtures[key] = fixtures[key].replace(' public android.os.Bundle call(', ''' public static java.util.function.Function<android.os.Bundle,android.os.Bundle> specifiedWrite;
 public android.os.Bundle call(''').replace('  if(method.equals("transfer-record"))', '''  if(method.equals("specified-mentions-update") && specifiedWrite!=null)return specifiedWrite.apply(data);
  if(method.equals("transfer-record"))''')
    key = 'android/widget/Toast.java'
    fixtures[key] = fixtures[key].replace('public void show(){}', 'public static int shown;public void show(){shown++;}')
    key = 'dx0/r.java'
    fixtures[key] = 'package dx0;public class r {public String xml;public static boolean reject; public static r v(String xml){if(reject)return null;r app=new r();app.xml=xml;return app;}}'
    key = 'com/tencent/mm/pluginsdk/model/app/k0.java'
    fixtures[key] = fixtures[key].replace('public static int xmlSent;', '''public static int xmlSent;
 public interface TextSender {android.util.Pair<Integer,Long> send(dx0.r app,String talker,String source);}
 public static TextSender textSender;''').replace('xmlSent++;return new android.util.Pair(0,1L);',
        'xmlSent++;return textSender==null?new android.util.Pair(0,1L):textSender.send(app,c,i);')
    key = 'android/graphics/Paint.java'
    fixtures[key] = fixtures[key].replace('public Paint(int f){}', '''public Paint(int f){}
 public enum Align {CENTER}public void setTextAlign(Align value){}public void setAlpha(int value){}
 public void setColorFilter(ColorFilter value){}public void setTextSize(float value){}
 public float ascent(){return -1;} public float descent(){return 1;}''')
    return fixtures
