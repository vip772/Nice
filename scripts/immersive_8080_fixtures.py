"""Additional 8080 declarations for the immersive display graph, not host method bodies."""


def add_display_host(sources):
    from check_home_profiles import platform

    def append(name, members):
        key = name + '.java'
        sources[key] = sources[key].rstrip()[:-1] + members + '}'

    # Use the same launcher and side drawer JVM boundary as the homepage suite, including
    # inherited focus, i/t/e and attach/detach counters. Keep a single build's chat pair.
    home = platform()
    for key in ('com/tencent/mm/ui/component/UIComponentActivity', 'com/tencent/mm/ui/LauncherUI',
                'com/tencent/mm/ui/HomeUI', 'com/tencent/mm/ui/MainTabUI',
                'com/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer',
                'android/text/TextPaint', 'android/view/View', 'android/content/res/Resources',
                'android/widget/RelativeLayout', 'android/graphics/Typeface', 'android/view/ViewOutlineProvider',
                'com/nice/mm/runtime/host/sidepanel/HomeSidePanelDrawer'):
        sources[key + '.java'] = home[key + '.java']
    append('com/tencent/mm/ui/HomeUI', '''public MainTabUI getMainTabUI(){return t;}
 public void t(int color){} public void z(boolean changed){}''')
    append('com/tencent/mm/ui/MainTabUI', 'public void a(int index){e=index;}')
    panel = 'com/tencent/mm/plugin/taskbar/ui/TaskBarContainer.java'
    sources[panel] = sources[panel].replace('0x7f0a047a', '0x7f0a046e').replace('0x7f0a1620', '0x7f0a163a')

    # Message details uses the inherited dispatch and this exact chat binder. Keep its
    # contracts distinct from the homepage ip5.o binder with the same signature.
    sources['androidx/recyclerview/widget/k3.java'] = '''package androidx.recyclerview.widget;
public class k3 { public android.view.View itemView; }'''
    sources['androidx/recyclerview/widget/f2.java'] = 'package androidx.recyclerview.widget; public abstract class f2 {}'
    append('androidx/recyclerview/widget/RecyclerView', 'public f2 getAdapter(){return null;}')
    sources['ip5/v.java'] = 'package ip5; public class v extends androidx.recyclerview.widget.f2 {}'
    sources['qw5/r0.java'] = 'package qw5; public class r0 extends androidx.recyclerview.widget.k3 {}'
    sources['qw5/s0.java'] = '''package qw5; public class s0 extends r0 {
 public androidx.recyclerview.widget.f2 f; public androidx.recyclerview.widget.RecyclerView m; }'''
    sources['qw5/c.java'] = 'package qw5; public interface c {}'
    sources['qm5/d.java'] = 'package qm5; public class d implements qw5.c {public xn5.a d;}'
    sources['xn5/a.java'] = 'package xn5; public class a {public com.tencent.mm.storage.f9 b;}'
    for package, owner in [('ip5', 'o'), ('nm5', 'g')]:
        sources[f'{package}/{owner}.java'] = f'''package {package}; public class {owner} {{
 public void h(qw5.s0 holder, qw5.c item, int a, int b, boolean c, java.util.List<?> payload) {{}} }}'''
    append('com/tencent/mm/ui/chatting/adapter/k', 'public void C0(qw5.s0 holder, int position){}')
    append('com/tencent/mm/view/recyclerview/WxRecyclerAdapter',
           'public void D0(qw5.s0 holder,int position,java.util.List<?> payload){}')
    append('com/tencent/mm/storage/f9', '''public long field_msgId,field_msgSvrId,field_createTime;
 public int field_type,field_isSend; public String field_content,field_talker;''')
    # Constructor-only dependencies of the details bridge. No sender is invoked in this suite.
    sources['w41/z1.java'] = 'package w41; public class z1 {public static String u(){return "fixture";}}'
    sources['gd5/nr0.java'] = 'package gd5; public class nr0 {public int I;}'
    sources['com/tencent/mm/modelbase/n1.java'] = 'package com.tencent.mm.modelbase; public class n1 {}'
    sources['com/tencent/mm/modelbase/s1.java'] = '''package com.tencent.mm.modelbase;
public class s1 {public boolean h(n1 request,int priority){throw new AssertionError();}}'''
    sources['zp0/j1.java'] = '''package zp0; public class j1 {
 public static com.tencent.mm.modelbase.s1 e(){throw new AssertionError();} }'''
    sources['q61/s0.java'] = '''package q61; public class s0 extends com.tencent.mm.modelbase.n1 {
 public s0(String a,String b,int c,int d,long e,String f){throw new AssertionError();}
 public s0(String a,String b,int c,int d,Object e,String f){throw new AssertionError();} }'''
    sources['xx0/r.java'] = 'package xx0; public class r {public static r v(String x){throw new AssertionError();}}'
    append('com/tencent/mm/pluginsdk/model/app/k0', '''public static android.util.Pair O(xx0.r app,
 String a,String b,String c,String d,byte[] data,String e,String f,String g,
 com.tencent.mm.plugin.msg.MsgIdTalker id,boolean flag,String h,String i){throw new AssertionError();}''')
