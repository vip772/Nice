"""Explicit Android/3180 declaration doubles for the production pinned-group installer.
Only the directory read boundary is substituted; no Nice installer/owner is replaced.
"""
from pathlib import Path
import ast
from custom_balance_fixtures import fixtures as balance
from balance_coexistence_fixtures import extend as base_extend
from profile_extension_fixtures import extend as profile
from message_details_fixtures import extend as details
from swipe_quote_fixtures import extend as swipe
from forward_fixtures import extend as forward
from game_emoji_fixtures import extend as game
from quick_terminate_fixtures import extend as terminate
from home_extension_fixtures import extend as home

def extend(root, modern=False):
    def prefix(name, stop):
        p = root / 'scripts' / name
        nodes = []
        for n in ast.parse(p.read_text()).body:
            if isinstance(n, ast.With):
                break
            if isinstance(n, ast.Assign) and any(isinstance(t, ast.Name) and t.id == stop for t in n.targets):
                break
            nodes.append(n)
        d = {'__file__': str(p)}
        exec(compile(ast.Module(nodes, type_ignores=[]), str(p), 'exec'), d)
        return d

    ns = prefix('check_payment_installation_budget.py', 'java')
    f = ns['fixtures']
    f.update(balance())
    f = home(terminate(game(forward(swipe(details(profile(base_extend(f, root))))))))
    f['android/os/Looper.java'] = 'package android.os;public final class Looper {private static final Looper MAIN=new Looper();public static boolean fixtureMainThread;public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return fixtureMainThread?MAIN:null;}public static void onMain(Runnable r){r.run();}}'
    f['com/tencent/mm/plugin/taskbar/ui/TaskBarBottomView.java'] = (root / 'runtime/src/test/java/com/tencent/mm/plugin/taskbar/ui/TaskBarBottomView.java').read_text()
    f['com/tencent/mm/plugin/taskbar/ui/TaskBarContainer.java'] = '''package com.tencent.mm.plugin.taskbar.ui;public class TaskBarContainer extends android.widget.RelativeLayout implements s {public android.view.View o,p;public TaskBarBottomView y;public TaskBarContainer(android.content.Context c){super(c);android.widget.RelativeLayout root=new android.widget.RelativeLayout(c);android.widget.FrameLayout host=new android.widget.FrameLayout(c);host.setId(0x7f0a047a);android.widget.FrameLayout wrap=new android.widget.FrameLayout(c);android.widget.RelativeLayout title=new android.widget.RelativeLayout(c);title.setId(0x7f0a1620);wrap.addView(title);y=new TaskBarBottomView(c);wrap.addView(y);host.addView(wrap);root.addView(host);addView(root);o=wrap;p=title;}public void q(int size){}}'''
    for name, api in {
        'android/content/Context.java': 'public android.content.res.Resources.Theme getTheme(){return null;}',
        'android/content/res/Resources.java': ('public static class Theme {} '
            'public static class NotFoundException extends RuntimeException {} '
            'public int getColor(int id,Theme theme){return 0;}'),
        'android/content/Intent.java': ('public Intent putExtra(String key,int[] value){return this;} '
            'public int[] getIntArrayExtra(String key){return null;}'),
    }.items():
        text = f[name]; split = text.rfind('}')
        f[name] = text[:split] + api + text[split:]
    f['com/nice/mm/runtime/host/monet/MonetUiTheme.java'] = (root / 'runtime/src/main/java/com/nice/mm/runtime/host/monet/MonetUiTheme.java').read_text()
    f['com/nice/mm/runtime/host/HostDirectory.java'] = '''package com.nice.mm.runtime.host;public class HostDirectory implements AutoCloseable {public static final Wrapper wrapper=new Wrapper();public static final com.tencent.wcdb.compat.SQLiteDatabase db=new com.tencent.wcdb.compat.SQLiteDatabase();public static boolean ready=true,accountReady=true,writeReady=true;public String account(){return accountReady?"fixture-account":"";}public Object databaseIdentity(){if(!ready)throw new com.nice.mm.core.host.HostNotReadyException();return wrapper;}public Object writeDatabaseIdentity(){return writeReady?db:null;}public void close(){}public static class Wrapper {public android.database.Cursor B(String sql,String[] args){return null;}}}'''
    f['android/content/pm/PackageManager.java'] = 'package android.content.pm;public class PackageManager {public PackageInfo getPackageInfo(String name,int flags){return new PackageInfo();}}'
    f['android/content/pm/PackageInfo.java'] = 'package android.content.pm;public class PackageInfo {public String versionName="8.0.78";public int versionCode=3180;public long getLongVersionCode(){return 3180;}}'
    f['android/widget/ListView.java'] = f['android/widget/ListView.java'].replace('public int headers,sets;', 'public void setSelection(int value){}public int headers,sets;')
    f['android/view/ViewGroup.java'] = f['android/view/ViewGroup.java'].replace('public class ViewGroup extends', 'public class ViewGroup extends')
    if 'dispatchTouchEvent(' not in f['android/view/ViewGroup.java']:
        t = f['android/view/ViewGroup.java']
        f['android/view/ViewGroup.java'] = t[:t.rfind('}')] + 'public boolean dispatchTouchEvent(android.view.MotionEvent e){return true;}' + t[t.rfind('}'):]
    f['com/tencent/mm/ui/conversation/ConversationListView.java'] = '''package com.tencent.mm.ui.conversation;public class ConversationListView extends android.widget.ListView {public com.tencent.mm.plugin.taskbar.ui.s i; public ConversationListView(android.content.Context c){super(c);}public void onAttachedToWindow(){}public float g(int a,int b,boolean c){return 1;}public void C(){}public void o(){}public void q(int a,int b){}public void onScroll(android.widget.AbsListView l,int a,int b,int c){}public boolean dispatchTouchEvent(android.view.MotionEvent e){return true;}}'''
    f['androidx/recyclerview/widget/f2.java'] = 'package androidx.recyclerview.widget;public class f2 {}'
    f['com/tencent/mm/ui/conversation/recycler/ConversationRecyclerView.java'] = '''package com.tencent.mm.ui.conversation.recycler;public class ConversationRecyclerView extends android.view.ViewGroup {public com.tencent.mm.plugin.taskbar.ui.s Y2; public ConversationRecyclerView(android.content.Context c){super(c);}public void onAttachedToWindow(){}public void setAdapter(androidx.recyclerview.widget.f2 a){}public float j1(int a,int b,boolean c){return 1;}public void y1(){}public void setSelectionWithOffset(int p){}public void o(){}public void q(int a,int b){}public void u1(){}public boolean dispatchTouchEvent(android.view.MotionEvent e){return true;}}'''
    f['com/tencent/mm/ui/conversation/MainUI.java'] = 'package com.tencent.mm.ui.conversation;public class MainUI {public void onResume(){}public void F0(int a,int b){}}'
    for name in ('m0', 'n0'):
        f['jo5/' + name + '.java'] = 'package jo5;public class ' + name + ' {}'
    f['jo5/z.java'] = 'package jo5;public class z {public com.tencent.mm.storage.k4 d;}'
    f['jo5/e.java'] = 'package jo5;public class e {public n0 g(m0 value){return new n0();}public boolean l(z row){return true;}}'
    f['jo5/y.java'] = 'package jo5;public class y extends e {}'
    f['po5/l.java'] = 'package po5;public class l extends jo5.e {}'
    f['com/tencent/mm/storage/k4.java'] = 'package com.tencent.mm.storage;public class k4 {public String field_username,field_parentRef;public int field_unReadCount;}'
    for name in ('com/tencent/wcdb/database/SQLiteDatabase.java', 'com/tencent/wcdb/compat/SQLiteDatabase.java', 'android/database/sqlite/SQLiteDatabase.java'):
        t = f[name]
        f[name] = t[:t.rfind('}')] + 'public android.database.Cursor rawQuery(String sql,String[] args){return null;}' + t[t.rfind('}'):]
    f['com/nice/mm/runtime/CustomBalanceRuntimeChecks.java'] = 'package com.nice.mm.runtime;public class CustomBalanceRuntimeChecks {public static Object dispatch(java.lang.reflect.Method m,Object owner,Object...args){throw new AssertionError("Unrelated wallet fixture must not execute");}}'
    install_list_contracts(f, modern)
    return f


def install_list_contracts(f, modern):
    task = 'com/tencent/mm/plugin/taskbar/ui/'
    conversation = 'com/tencent/mm/ui/conversation/'
    f[task + 'r.java'] = 'package com.tencent.mm.plugin.taskbar.ui; public interface r {}'
    f[task + 'b0.java'] = 'package com.tencent.mm.plugin.taskbar.ui; public class b0 implements r {public int n;}'
    regular = conversation + 'ConversationListView.java'
    recycler = conversation + 'recycler/ConversationRecyclerView.java'
    f[regular] = f[regular].replace('ui.s i;', 'ui.s i; public int s; public boolean x; public com.tencent.mm.plugin.taskbar.ui.r m;')
    fields = ('Z2', 'w2', 'e3', 'a3') if modern else ('Y2', 'v2', 'd3', 'Z2')
    f[recycler] = f[recycler].replace('ui.s Y2;', 'ui.s %s; public int %s; public boolean %s; public com.tencent.mm.plugin.taskbar.ui.r %s;' % fields)
    if not modern:
        return
    for key in (regular, recycler):
        f[key] = f[key].replace('void o()', 'void m()').replace('void q(int a,int b)', 'void p(int a,int b)')
    f[recycler] = f[recycler].replace('void y1()', 'void x1()').replace('void u1()', 'void t1()')
    f[task + 'TaskBarContainer.java'] = (f[task + 'TaskBarContainer.java'].replace('void q(int', 'void s(int')
                                         .replace('0x7f0a047a', '0x7f0a046e').replace('0x7f0a1620', '0x7f0a163a'))
    f[task + 'TaskBarBottomView.java'] = f[task + 'TaskBarBottomView.java'].replace('0x7f0a0478', '0x7f0a046c')
    f['cp5/a1.java'] = 'package cp5; public class a1 {public void U2(){}}'
    f['ip5/v.java'] = 'package ip5; public class v {public void U2(){}}'
    f['cp5/n0.java'] = 'package cp5; public class n0 {}'
    f['cp5/o0.java'] = 'package cp5; public class o0 {}'
    f['cp5/a0.java'] = 'package cp5; public class a0 {public com.tencent.mm.storage.l4 d;}'
    f['cp5/e.java'] = 'package cp5; public class e {public o0 g(n0 value){return new o0();}public boolean l(a0 row){return true;}}'
    f['cp5/z.java'] = 'package cp5; public class z extends e {}'
    f['ip5/l.java'] = 'package ip5; public class l extends cp5.e {}'
    f['com/tencent/mm/storage/l4.java'] = 'package com.tencent.mm.storage; public class l4 {public String field_username,field_parentRef;public int field_unReadCount;}'
    for key in ('jo5/m0.java', 'jo5/n0.java', 'jo5/e.java', 'jo5/y.java', 'jo5/z.java', 'po5/l.java'):
        del f[key]
