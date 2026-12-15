"""Android/3180/3220 bodies for actual ChatToolbarRuntime owner regression.

The existing floating platform graph supplies shared Android declarations. No Nice
owner, resource manager, hook adapter, chip helper or native action is substituted.
"""
import ast
from pathlib import Path


def sources(root, modern=False):
    source = root / 'scripts/check_immersive_first_chat.py'
    nodes = []
    for node in ast.parse(source.read_text()).body:
        if isinstance(node, ast.FunctionDef) and node.name == 'sdk_inputs':
            break
        nodes.append(node)
    namespace = {'__file__': str(source)}
    exec(compile(ast.Module(nodes, type_ignores=[]), str(source), 'exec'), namespace)
    from floating_install_fixtures import extend
    result = extend(namespace['fixtures'])

    def add(name, text):
        current = result[name]
        at = current.rfind('}')
        result[name] = current[:at] + text + current[at:]

    add('android/util/DisplayMetrics.java', 'public int heightPixels=1920;')
    add('android/view/View.java', '''
 public static final int OVER_SCROLL_NEVER=2;
 public void setOverScrollMode(int value){}
 public boolean performClick(){if(mListenerInfo.mOnClickListener==null)return false;mListenerInfo.mOnClickListener.onClick(this);return true;}
 @SuppressWarnings("unchecked") public <T extends View>T findViewWithTag(Object target){
  if(java.util.Objects.equals(getTag(),target))return (T)this;
  if(this instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
   T found=group.getChildAt(i).findViewWithTag(target);if(found!=null)return found;
  }return null;
 }
 public void fixtureAttach(boolean value){
  if(attached==value)return;attached=value;
  if(this instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)group.getChildAt(i).fixtureAttach(value);
  for(var listener:java.util.List.copyOf(attaches))if(value)listener.onViewAttachedToWindow(this);else listener.onViewDetachedFromWindow(this);
 }
''')
    result['android/view/ViewGroup.java'] = result['android/view/ViewGroup.java'].replace(
        'children.add(index,value);value.parent(this);',
        'children.add(index,value);value.parent(this);value.fixtureAttach(isAttachedToWindow());').replace(
        'children.remove(value);value.parent(null);',
        'if(children.remove(value)){value.fixtureAttach(false);value.parent(null);}')
    add('android/os/Handler.java', '''
 public static java.util.List<Runnable> allSnapshot(){var all=new java.util.ArrayList<Runnable>(immediate);all.addAll(delayed);return all;}
 public static int immediateCount(){return immediate.size();}
''')
    result['android/widget/ListAdapter.java'] = 'package android.widget;public interface ListAdapter extends Adapter {}'
    result['android/widget/AdapterView.java'] = '''package android.widget;
public class AdapterView<T> extends android.view.ViewGroup {
 public AdapterView(android.content.Context context){super(context);}
 public interface OnItemClickListener {void onItemClick(AdapterView<?> parent,android.view.View item,int position,long id);}
 public interface OnItemLongClickListener {boolean onItemLongClick(AdapterView<?> parent,android.view.View item,int position,long id);}
 private OnItemClickListener click;private OnItemLongClickListener longClick;
 public OnItemClickListener getOnItemClickListener(){return click;}public void setOnItemClickListener(OnItemClickListener value){click=value;}
 public OnItemLongClickListener getOnItemLongClickListener(){return longClick;}public void setOnItemLongClickListener(OnItemLongClickListener value){longClick=value;}
}
'''
    result['android/widget/GridView.java'] = '''package android.widget;
public class GridView extends AdapterView<ListAdapter> {
 public ListAdapter adapter;public int firstVisiblePosition;
 public final java.util.Map<Integer,android.view.View> visible=new java.util.HashMap<>();
 public GridView(android.content.Context context){super(context);}
 public ListAdapter getAdapter(){return adapter;}public void setAdapter(ListAdapter value){adapter=value;}
 public int getFirstVisiblePosition(){return firstVisiblePosition;}
 @Override public int getChildCount(){return visible.size();}
 @Override public android.view.View getChildAt(int index){return visible.get(index);}
}
'''
    result['android/widget/HorizontalScrollView.java'] = '''package android.widget;
public class HorizontalScrollView extends FrameLayout {
 public HorizontalScrollView(android.content.Context context){super(context);}
 public void setHorizontalScrollBarEnabled(boolean value){}public void setFillViewport(boolean value){}
}
'''
    result['android/widget/Button.java'] = 'package android.widget;public class Button extends TextView {public Button(android.content.Context c){super(c);}}'
    result['android/widget/EditText.java'] = 'package android.widget;public class EditText extends TextView {public EditText(android.content.Context c){super(c);}}'
    result['android/os/SystemClock.java'] = '''package android.os;public class SystemClock {
 public static long now=10000;public static long uptimeMillis(){return now;}public static long elapsedRealtime(){return now;}
}'''
    add('android/content/Intent.java', '''
 public static final int FLAG_ACTIVITY_NO_ANIMATION=65536;
 public Intent putExtra(String key,byte[] value){extras.putByteArray(key,value);return this;}
 public byte[] getByteArrayExtra(String key){return extras.getByteArray(key);}
 public Intent putExtra(String key,int[] value){values.put(key,value);return this;}
 public int[] getIntArrayExtra(String key){return (int[])values.get(key);}
''')
    result['android/content/res/Resources.java'] = result['android/content/res/Resources.java'].replace(
        'public class Resources {', '''public class Resources {
 public static class NotFoundException extends RuntimeException {public NotFoundException(){super();}}
 public String getResourceEntryName(int id){throw new NotFoundException();}
''')
    result.update({
        'com/tencent/mm/ui/MMFragment.java': 'package com.tencent.mm.ui;public class MMFragment {}',
        'com/tencent/mm/ui/chatting/ChattingUIFragment.java': '''package com.tencent.mm.ui.chatting;
public class ChattingUIFragment extends com.tencent.mm.ui.MMFragment {
 public android.view.View root;public android.view.View getContentView(){return root;}
 public String talker="fixture-room@chatroom";public String getStringExtra(String key){return key.equals("Chat_User")?talker:null;}
 public void a1(){}public void c1(){}public void L0(){}
}''',
        'com/tencent/mm/ui/LauncherUI.java': '''package com.tencent.mm.ui;
public class LauncherUI extends android.app.Activity {
 public final com.tencent.mm.ui.chatting.ChattingUIFragment fragment=new com.tencent.mm.ui.chatting.ChattingUIFragment();
 public MMFragment getCurrentFragmet(){return fragment;}
}''',
        'com/tencent/mm/ui/chatting/ChattingUI.java': '''package com.tencent.mm.ui.chatting;
public class ChattingUI extends android.app.Activity {
 public final ChattingUIFragment fragment=new ChattingUIFragment();public ChattingUIFragment o7(){return fragment;}
}''',
        'com/tencent/mm/pluginsdk/ui/chat/AppPanel.java': '''package com.tencent.mm.pluginsdk.ui.chat;
public class AppPanel extends android.widget.FrameLayout {
 public int initCalls,measureCalls,lastWidth,lastHeight;
 public AppPanel(android.content.Context context){super(context);}
 public void initAppGrid(){initCalls++;}
 @Override public void onMeasure(int width,int height){measureCalls++;lastWidth=width;lastHeight=height;}
}''',
        'com/tencent/mm/modelbase/m1.java': 'package com.tencent.mm.modelbase;public class m1 {}',
        'com/tencent/mm/modelbase/r1.java': '''package com.tencent.mm.modelbase;public class r1 {
 public static boolean allowSend;public static RuntimeException failAfterSend;
 public static final java.util.List<v51.r0> sent=new java.util.concurrent.CopyOnWriteArrayList<>();
 public boolean h(m1 request,int flags){
  if(!allowSend)throw new AssertionError("No native sends outside reply protocol regression");
  if(flags!=0||!(request instanceof v51.r0))throw new AssertionError("Native text request contract");
  sent.add((v51.r0)request);if(failAfterSend!=null)throw failAfterSend;return true;
 }
}''',
        'gp0/j1.java': '''package gp0;public class j1 {
 public static volatile String account="fixture-account";
 public static final Store storage=new Store();private static final com.tencent.mm.modelbase.r1 queue=new com.tencent.mm.modelbase.r1();
 public static com.tencent.mm.modelbase.r1 e(){return queue;}
 public static Store x(){return storage;}
 public static class Store {public volatile Database f=new Database();}
 public static class Database {
  public android.database.Cursor B(String sql,String[] args){
   if(!sql.equals("SELECT substr(value,1,513) FROM userinfo WHERE id=?")||args.length!=1||!args[0].equals("2"))
    throw new AssertionError("Unreviewed account query: "+sql);
   return (android.database.Cursor)java.lang.reflect.Proxy.newProxyInstance(android.database.Cursor.class.getClassLoader(),
    new Class<?>[]{android.database.Cursor.class},(self,method,values)->switch(method.getName()){
     case "moveToFirst" -> true;case "isNull" -> false;case "getString" -> account;case "close" -> null;
     default -> throw new AssertionError("Unreviewed account cursor method: "+method);
    });
  }
 }
}''',
        'b41/u1.java': '''package b41;public class u1 {
 public static String l(String room,String member){throw new AssertionError("No contact query in toolbar protocol regression");}
}''',
        'v51/r0.java': '''package v51;public class r0 extends com.tencent.mm.modelbase.m1 {
 public final String talker,text;
 public r0(String talker,String text,int type,int flags,long id,String source){
  this.talker=talker;this.text=text;
  if(!com.tencent.mm.modelbase.r1.allowSend||type!=1||flags!=0||id!=0||!source.isEmpty())throw new AssertionError("Native plain text request contract");
 }
 public r0(String talker,String text,int type,int flags,Object users,String source){throw new AssertionError("No mentions in toolbar protocol regression");}
}''',
    })
    if modern:
        ui = 'com/tencent/mm/ui/'
        result[ui + 'FragmentActivitySupport.java'] = '''package com.tencent.mm.ui;
public class FragmentActivitySupport {
 public String talker="fixture-room@chatroom";public String getStringExtra(String key){return key.equals("Chat_User")?talker:null;}
}'''
        result[ui + 'MMFragment.java'] = '''package com.tencent.mm.ui;
public class MMFragment extends FragmentActivitySupport {
 public android.view.View root;public android.view.View getContentView(){return root;}
}'''
        result[ui + 'chatting/ChattingUIFragment.java'] = '''package com.tencent.mm.ui.chatting;
public class ChattingUIFragment extends com.tencent.mm.ui.MMFragment {
 public void Z0(){}public void b1(){}public void K0(){}
}'''
        key = ui + 'chatting/ChattingUI.java'
        result[key] = result[key].replace('o7()', 'M7()')
        chat = 'com/tencent/mm/pluginsdk/ui/chat/'
        add(chat + 'AppPanel.java', '''
 public Runnable onMeasured;
 public static void r(AppPanel panel){panel.initCalls++;}
''')
        result[chat + 'g.java'] = '''package com.tencent.mm.pluginsdk.ui.chat;
public class g {
 private final AppPanel panel;
 public g(AppPanel panel){this.panel=panel;}
 public void a(int width,int height){
  boolean changed=panel.measureCalls==0 || Math.abs(panel.lastHeight-height)>=10;
  panel.onMeasure(width,height);
  if(changed && panel.onMeasured!=null)panel.onMeasured.run();
 }
}'''
        for old, new in [('com/tencent/mm/modelbase/m1.java', 'com/tencent/mm/modelbase/n1.java'),
                         ('com/tencent/mm/modelbase/r1.java', 'com/tencent/mm/modelbase/s1.java'),
                         ('v51/r0.java', 'q61/s0.java')]:
            result[new] = (result.pop(old).replace('v51', 'q61').replace('r0', 's0')
                           .replace('m1', 'n1').replace('r1', 's1'))
        result['w41/v1.java'] = (result.pop('b41/u1.java').replace('b41', 'w41')
                               .replace('u1', 'v1').replace('String l(', 'String m('))
        kernel, database = result.pop('gp0/j1.java').split(' public static class Database {')
        result['zp0/j1.java'] = (kernel.split(' public static class Store')[0].replace('gp0', 'zp0')
                                  .replace('Store', 'b0').replace('modelbase.r1', 'modelbase.s1') + '}')
        result['zp0/b0.java'] = 'package zp0;public class b0 {public volatile gg5.k0 f=new gg5.k0();}'
        result['gg5/k0.java'] = ('package gg5;public class k0 {' + database.rstrip()[:-1]
                                 .replace('-> account;', '-> zp0.j1.account;'))
    return result
