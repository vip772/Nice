"""Reviewed 3180 reflection signatures; method bodies and metadata below are JVM doubles."""

SOURCES = {
    'com/tencent/mm/api/IEmojiInfo.java': '''package com.tencent.mm.api;
public interface IEmojiInfo {String getMd5();String getName();}
''',
    'com/tencent/mm/pluginsdk/ui/chat/g7.java': '''package com.tencent.mm.pluginsdk.ui.chat;public interface g7 {}''',
    'com/tencent/mm/pluginsdk/ui/chat/hg.java': '''package com.tencent.mm.pluginsdk.ui.chat;
public interface hg extends g7 {void a(boolean visible,int mode);void b(com.tencent.mm.api.IEmojiInfo info);void c();}
''',
    'com/tencent/mm/pluginsdk/ui/k0.java': '''package com.tencent.mm.pluginsdk.ui;
public interface k0 {void a(String value);void b();void c(boolean enabled);void d();}
''',
    'com/tencent/mm/api/SmileyPanel.java': '''package com.tencent.mm.api;
public class SmileyPanel extends com.tencent.mm.pluginsdk.ui.ChatFooterPanel {public SmileyPanel(android.content.Context context){super(context);}}
''',
    'androidx/fragment/app/FragmentActivity.java': '''package androidx.fragment.app;
public class FragmentActivity extends android.app.Activity {}
''',
    'com/tencent/mm/view/SmileyPanelImpl.java': '''package com.tencent.mm.view;
public class SmileyPanelImpl extends com.tencent.mm.api.SmileyPanel {
 public static int constructions,implicitObservers;public static SmileyPanelImpl latest;
 public final android.content.Context nativeContext;public final boolean darkMode;
 public com.tencent.mm.pluginsdk.ui.chat.hg callback;public com.tencent.mm.pluginsdk.ui.k0 text;
 public final Manager f=new Manager();public boolean h;
 public boolean smiley,custom,favorites,store,search,send,close,expandable;
 public String talker;public int resumes,destroyCalls,destroyed,failDestroyCount;public Runnable onHide,onDestroy;
 public static final class Manager {public android.app.Dialog F;}
 public SmileyPanelImpl(android.content.Context context,boolean dark){super(context);nativeContext=context;darkMode=dark;constructions++;latest=this;if(context instanceof androidx.fragment.app.FragmentActivity)implicitObservers++;}
 public void setCallback(com.tencent.mm.pluginsdk.ui.chat.g7 value){callback=(com.tencent.mm.pluginsdk.ui.chat.hg)value;}
 public void setOnTextOperationListener(com.tencent.mm.pluginsdk.ui.k0 value){text=value;}
 public void setTalkerName(String value){talker=value;}
 public void setShowSmiley(boolean value){smiley=value;}
 public void p(boolean first,boolean second){custom=first;favorites=second;}
 public void setShowStore(boolean value){store=value;}public void setShowSearch(boolean value){search=value;}
 public void setShowSend(boolean value){send=value;}public void setShowClose(boolean value){close=value;}
 public void setSmileyPanelExpandable(boolean value){expandable=value;}
 public void i(){resumes++;}
 @Override public void setVisibility(int value){super.setVisibility(value);if(value==GONE&&onHide!=null)onHide.run();}
 public void a(){destroyCalls++;if(h)return;h=true;if(onDestroy!=null)onDestroy.run();if(failDestroyCount>0){failDestroyCount--;throw new IllegalStateException("native emoji destroy fixture");}destroyed++;}
 public void select(com.tencent.mm.api.IEmojiInfo info){if(callback!=null)callback.b(info);}
}
''',
    'com/tencent/mm/storage/emotion/EmojiInfo.java': '''package com.tencent.mm.storage.emotion;
public class EmojiInfo implements com.tencent.mm.api.IEmojiInfo {
 public String field_md5,field_name;public Object fixturePayload;public com.tencent.mm.api.IEmojiInfo copiedFrom;
 public EmojiInfo(String md5){field_md5=md5;field_name="sticker";}
 public EmojiInfo(com.tencent.mm.api.IEmojiInfo info){field_md5=info.getMd5();field_name=info.getName();copiedFrom=info;}
 public String getMd5(){return field_md5;}public String getName(){return field_name;}
}
''',
    'com/tencent/mm/storage/e9.java': '''package com.tencent.mm.storage;public class e9 {}''',
    'com/tencent/mm/storage/f9.java': '''package com.tencent.mm.storage;public class f9 {}''',
    'lp0/a.java': '''package lp0;public interface a {}''',
    'tn3/c4.java': '''package tn3;public interface c4 extends lp0.a {}''',
    'com/tencent/mm/plugin/messenger/foundation/h2.java': '''package com.tencent.mm.plugin.messenger.foundation;
public class h2 implements tn3.c4 {public com.tencent.mm.storage.f9 lj(){return new com.tencent.mm.storage.f9();}}
''',
    'p95/d.java': '''package p95;public interface d {}''',
    'com/tencent/mm/feature/emoji/b0.java': '''package com.tencent.mm.feature.emoji;
public class b0 {public b72.h fj(){return new b72.h();}}
''',
    'b72/h.java': '''package b72;public class h {
 public void Y(String talker,com.tencent.mm.storage.emotion.EmojiInfo info,com.tencent.mm.storage.e9 message,p95.d callback,int flags){
  if(message!=null||callback!=null||flags!=0)throw new AssertionError("Unexpected native emoji send arguments");
  friendemoji.HostState.send(talker,info);
 }
}
''',
    'friendemoji/HostState.java': '''package friendemoji;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import com.tencent.mm.storage.emotion.EmojiInfo;
/** In-memory read-only SQL boundary; not a WCDB/SQLite implementation. */
public final class HostState {
 public record Row(String table,long id,String talker,int type,int isSend,String content,String path){}
 public static final List<Row> rows=new CopyOnWriteArrayList<>();
 public static String partition="message_emoji_friend";public static int attempts,queries,opened,closed;
 public static String lastRecipient,lastQueryTalker;public static long lastBaseline;public static EmojiInfo lastInfo;
 public static boolean failNative,failVerificationOnce;public static BiConsumer<String,EmojiInfo> onSend;
 public static void reset(){rows.clear();partition="message_emoji_friend";attempts=queries=opened=closed=0;lastRecipient=lastQueryTalker=null;lastBaseline=-1;lastInfo=null;failNative=failVerificationOnce=false;onSend=null;}
 public static long nextId(){return rows.stream().mapToLong(Row::id).max().orElse(0)+1;}
 public static void insert(String talker,EmojiInfo info){rows.add(new Row(partition,nextId(),talker,47,1,"self:1:0:"+info.getMd5()+":0:0", ""));}
 public static void send(String talker,EmojiInfo info){
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Emoji send must run on worker");
  attempts++;lastRecipient=talker;lastInfo=info;if(failNative)throw new IllegalStateException("native emoji refusal fixture");
  if(onSend!=null)onSend.accept(talker,info);else insert(talker,info);
 }
 public static boolean handles(String sql){return sql.startsWith("SELECT COALESCE(MAX(msgId),0) FROM ")||sql.startsWith("SELECT msgId,substr(content,1,1025)");}
 public static android.database.Cursor query(String sql,String[] args){
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Emoji query must run on worker");
  var matcher=java.util.regex.Pattern.compile("FROM \\\"([A-Za-z0-9_]+)\\\"").matcher(sql);
  if(!matcher.find())throw new AssertionError("Expected validated native partition: "+sql);
  String table=matcher.group(1);queries++;List<Object[]> values=new ArrayList<>();
  if(sql.startsWith("SELECT COALESCE(MAX(msgId),0)")){
   if(args.length!=0)throw new AssertionError("Baseline arguments");
   values.add(new Object[]{rows.stream().filter(row->row.table().equals(table)).mapToLong(Row::id).max().orElse(0)});
  }else{
   if(failVerificationOnce){failVerificationOnce=false;throw new IllegalStateException("emoji verification fixture");}
   if(!sql.contains("WHERE msgId>? AND talker=? AND (type&65535)=47 AND isSend=1 ORDER BY msgId LIMIT 9")||args.length!=2)throw new AssertionError("Unreviewed emoji predicate: "+sql);
   lastBaseline=Long.parseLong(args[0]);lastQueryTalker=args[1];
   rows.stream().filter(row->row.table().equals(table)&&row.id()>lastBaseline&&row.talker().equals(args[1])&&(row.type()&65535)==47&&row.isSend()==1)
    .sorted(Comparator.comparingLong(Row::id)).limit(9)
    .forEach(row->values.add(new Object[]{row.id(),clip(row.content(),1025),clip(row.path(),129)}));
  }
  opened++;gp0.j1.Db.opens.incrementAndGet();return new android.database.Cursor(){int index=-1;boolean done;
   public boolean moveToFirst(){index=0;return !values.isEmpty();}public boolean moveToNext(){return ++index<values.size();}
   public boolean isNull(int column){return values.get(index)[column]==null;}public String getString(int column){return (String)values.get(index)[column];}
   public byte[] getBlob(int column){return (byte[])values.get(index)[column];}public int getInt(int column){return ((Number)values.get(index)[column]).intValue();}
   public long getLong(int column){return ((Number)values.get(index)[column]).longValue();}
   public void close(){if(!done){done=true;closed++;gp0.j1.Db.closes.incrementAndGet();}}
  };
 }
 private static String clip(String value,int limit){return value==null?null:value.substring(0,Math.min(value.length(),limit));}
}
''',
}
