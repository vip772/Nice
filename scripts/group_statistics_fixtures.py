"""JVM Android/3180 boundaries for statistics; no production query/runtime substitutions."""

def extend(fixtures):
    f=dict(fixtures)
    def add(name,text):
        source=f[name];index=source.rfind('}');f[name]=source[:index]+text+source[index:]
    # Extend the inherited platform declarations, rather than appending duplicate methods.
    source=f['android/content/res/Resources.java']
    old='return name.equals("icons_filled_share")?shareIcon:0;'
    assert old in source, 'Inherited resource-ID boundary changed'
    f['android/content/res/Resources.java']=source.replace(old, '''
 return type.equals("id")?switch(name){case "obn"->1001;case "bki"->1002;case "k52"->1003;default->0;}:name.equals("icons_filled_share")?shareIcon:0;''')
    add('android/widget/TextView.java', '''
 public int measures,textWrites;
 @Override public void measure(int w,int h){measures++;}
 @Override public int getMeasuredHeight(){return 24;}
''')
    source=f['android/widget/TextView.java']
    assert 'public int getCurrentTextColor(){return 0;}' in source
    source=source.replace('public int getCurrentTextColor(){return 0;}',
        'public int getCurrentTextColor(){return colors==null?0:colors.getDefaultColor();}')
    source=source.replace('text = value;', 'text = value==null?"":value;textWrites++;')
    f['android/widget/TextView.java']=source
    f['android/graphics/drawable/GradientDrawable.java']='''package android.graphics.drawable;public class GradientDrawable extends Drawable {private int color;public void setCornerRadius(float r){}public void setColor(int value){color=value;}public android.content.res.ColorStateList getColor(){return android.content.res.ColorStateList.valueOf(color);}}'''
    f['android/text/SpannableString.java']='''package android.text;public class SpannableString implements CharSequence {private final String text;public SpannableString(CharSequence value){text=value.toString();}public int length(){return text.length();}public char charAt(int i){return text.charAt(i);}public CharSequence subSequence(int a,int b){return text.subSequence(a,b);}public String toString(){return text;}public void setSpan(Object s,int a,int b,int flags){}}'''
    f['android/text/Spanned.java']='package android.text;public interface Spanned extends CharSequence {int SPAN_EXCLUSIVE_EXCLUSIVE=33;}'
    f['android/text/style/ImageSpan.java']='package android.text.style;public class ImageSpan {public static final int ALIGN_CENTER=2;public ImageSpan(android.graphics.drawable.Drawable d,int a){}}'
    # Real SDK bytecode invokes this method through the ViewParent interface.
    add('android/view/ViewParent.java', 'ViewParent getParent();')
    # Only the Android cursor boundary is reduced; query/store use their real SDK-compiled bytecode.
    f['android/database/Cursor.java']='''package android.database;public interface Cursor extends java.io.Closeable {
 boolean moveToFirst();boolean moveToNext();boolean isNull(int column);String getString(int column);byte[] getBlob(int column);int getInt(int column);void close();
 default long getLong(int column){return getInt(column);}default int getColumnIndexOrThrow(String name){throw new AssertionError("Unexpected fixture column "+name);}
}'''
    f['com/tencent/mm/ui/MMFragment.java']='''package com.tencent.mm.ui;public class MMFragment {public String room="";public String getStringExtra(String key){return room;}}'''
    f['com/tencent/mm/ui/chatting/ChattingUIFragment.java']='''package com.tencent.mm.ui.chatting;public class ChattingUIFragment extends com.tencent.mm.ui.MMFragment {public void a1(){}public void c1(){}}'''
    f['com/tencent/mm/ui/LauncherUI.java']=f['com/tencent/mm/ui/LauncherUI.java'].replace('public static LauncherUI instance;',
        'public com.tencent.mm.ui.MMFragment fragment;public com.tencent.mm.ui.MMFragment getCurrentFragmet(){return fragment;}public static LauncherUI instance;')
    f['com/tencent/mm/ui/chatting/ChattingUI.java']='''package com.tencent.mm.ui.chatting;public class ChattingUI extends android.app.Activity {public ChattingUIFragment fragment;public ChattingUIFragment o7(){return fragment;}}'''
    f['gp0/j1.java']='''package gp0;public class j1 {public static volatile boolean ready=true;public static boolean a(){return ready;}public static final Storage storage=new Storage();public static Storage x(){return storage;}public static class Storage {public Db f=new Db();}public static class Db {
 public static volatile java.util.concurrent.CountDownLatch entered,release;
 public static final java.util.List<String> trace=new java.util.concurrent.CopyOnWriteArrayList<>();
 public static final java.util.concurrent.atomic.AtomicInteger members=new java.util.concurrent.atomic.AtomicInteger(),contacts=new java.util.concurrent.atomic.AtomicInteger();
 public static final java.util.concurrent.atomic.AtomicInteger calls=new java.util.concurrent.atomic.AtomicInteger(),running=new java.util.concurrent.atomic.AtomicInteger(),peak=new java.util.concurrent.atomic.AtomicInteger();
 public static final java.util.concurrent.atomic.AtomicInteger opens=new java.util.concurrent.atomic.AtomicInteger(),closes=new java.util.concurrent.atomic.AtomicInteger();
 public android.database.Cursor B(String sql,String[] args){
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("SQL on main");
  if(!sql.startsWith("SELECT "))throw new AssertionError("Statistics must be read-only");
  if(sql.contains("FROM chatroom")){members.incrementAndGet();trace.add(args[0]);}
  if(sql.contains("FROM rcontact"))contacts.incrementAndGet();
  calls.incrementAndGet();int now=running.incrementAndGet();peak.accumulateAndGet(now,Math::max);
  try {
   if(sql.contains("FROM chatroom")){var signal=entered;var gate=release;if(signal!=null){entered=null;signal.countDown();if(gate!=null){boolean interrupted=false;for(;;)try{gate.await();break;}catch(InterruptedException error){interrupted=true;}if(interrupted)Thread.currentThread().interrupt();}}}
   java.util.List<Object[]> rows=new java.util.ArrayList<>();
   if(sql.contains("FROM chatroom"))rows.add(new Object[]{b41.y1.account+(args[0].startsWith("two")?";woman;missing":";man;woman;missing")});
   else if(sql.contains("FROM userinfo")&&!sql.contains("FROM rcontact"))rows.add(new Object[]{b41.y1.account});
   else if(sql.contains("FROM rcontact"))for(String id:args){if(id.equals("missing"))continue;int sex=id.equals("woman")?2:1;rows.add(new Object[]{id,new byte[]{123,0,0,0,0,0,0,0,(byte)sex},new byte[]{125},1});}
   opens.incrementAndGet();return new android.database.Cursor(){int index=-1;boolean closed;public boolean moveToFirst(){index=0;return !rows.isEmpty();}public boolean moveToNext(){return ++index<rows.size();}public boolean isNull(int c){return rows.get(index)[c]==null;}public String getString(int c){return String.valueOf(rows.get(index)[c]);}public byte[] getBlob(int c){return (byte[])rows.get(index)[c];}public int getInt(int c){return (Integer)rows.get(index)[c];}public void close(){if(!closed){closed=true;closes.incrementAndGet();}}};
  } finally {running.decrementAndGet();}
 }
}}'''
    f['b41/y1.java']='package b41;public class y1 {public static volatile String account="self";public static String u(){return account;}}'
    f['b41/u1.java']='package b41;public class u1 {public static String l(String room,String id){return id;}}'
    return f
