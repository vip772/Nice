"""Reuse the explicit home-card Android draw doubles, then add only the verified 3180 feed contract."""
from pathlib import Path
from types import SimpleNamespace
import ast
import importlib.util
from floating_install_fixtures import extend
ROOT = Path(__file__).resolve().parents[1]
def fixtures():
    source = ROOT / 'scripts/check_home_capsule.py'
    nodes, collecting = [], False
    for node in ast.parse(source.read_text()).body:
        if isinstance(node, ast.Assign) and any(isinstance(t, ast.Name) and t.id == 'source' for t in node.targets):
            collecting = True
        if isinstance(node, ast.Assign) and any(isinstance(t, ast.Name) and t.id == 'work' for t in node.targets):
            break
        if collecting:
            nodes.append(node)
    # The feed adapters below start from the 3180 doubles and translate their own 3220 ABI.
    scope = {'ROOT': ROOT, 'ast': ast, 'extend': extend, 'args': SimpleNamespace(profile='8078')}
    exec(compile(ast.Module(nodes, type_ignores=[]), str(source), 'exec'), scope)
    result = scope['fixtures']
    result.update({
        'im/t6.java': 'package im; public class t6 {private String field_userName; public t6(String name){field_userName=name;}}',
        'jk4/p.java': 'package jk4; public class p extends im.t6 {public p(String name){super(name);}}',
        'vv5/c.java': 'package vv5; public interface c {}',
        'lk4/b.java': 'package lk4; public final class b implements vv5.c {public final jk4.p d; public b(String name){d=new jk4.p(name);}}',
        'androidx/recyclerview/widget/f2.java': 'package androidx.recyclerview.widget; public class f2 {}',
        'androidx/recyclerview/widget/k3.java': 'package androidx.recyclerview.widget; public class k3 {public final android.view.View itemView; public int position=-1; public k3(android.view.View v){itemView=v;}public final int getAdapterPosition(){return position;}}',
        'vv5/s0.java': 'package vv5; public class s0 extends androidx.recyclerview.widget.k3 {public Object i;public androidx.recyclerview.widget.RecyclerView m;public s0(android.view.View v){super(v);}}',
        'androidx/recyclerview/widget/RecyclerView.java': '''package androidx.recyclerview.widget;
public class RecyclerView extends android.view.ViewGroup {
 public f2 adapter;public final java.util.IdentityHashMap<android.view.View,k3> holders=new java.util.IdentityHashMap<>();
 public RecyclerView(android.content.Context c){super(c);}public f2 getAdapter(){return adapter;}
 public k3 x0(android.view.View row){return holders.get(row);}}''',
        'com/tencent/mm/view/recyclerview/WxRecyclerAdapter.java': '''package com.tencent.mm.view.recyclerview;
public class WxRecyclerAdapter extends androidx.recyclerview.widget.f2 {
 private java.util.ArrayList<vv5.c> data=new java.util.ArrayList<>();
 public void onViewRecycled(androidx.recyclerview.widget.k3 holder){}
 public int headers;public final int m0(){return headers;}public final java.util.List<vv5.c> getData(){return data;}
 public void items(java.util.Collection<? extends vv5.c> values){data.clear();data.addAll(values);}}''',
        'zs3/s1.java': 'package zs3; public final class s1 {}',
        'com/tencent/mm/plugin/sns/ui/improve/component/h2.java': '''package com.tencent.mm.plugin.sns.ui.improve.component;
public final class h2 extends com.tencent.mm.view.recyclerview.WxRecyclerAdapter {public int commits;public void q(zs3.s1 change){commits++;}}''',
        'com/tencent/mm/plugin/sns/ui/improve/view/ImproveRecyclerView.java': '''package com.tencent.mm.plugin.sns.ui.improve.view;
public class ImproveRecyclerView extends androidx.recyclerview.widget.RecyclerView {public ImproveRecyclerView(android.content.Context c){super(c);}
 public void onViewAdded(android.view.View child){}}''',
        'com/tencent/mm/plugin/sns/ui/improve/ImproveSnsTimelineUI.java': 'package com.tencent.mm.plugin.sns.ui.improve; public class ImproveSnsTimelineUI extends android.app.Activity {}',
        'com/tencent/mm/plugin/sns/ui/improve/component/ImproveMainUIC.java': '''package com.tencent.mm.plugin.sns.ui.improve.component;
public final class ImproveMainUIC {public h2 adapter=new h2();public final h2 L7(){return adapter;}}''',
        'com/tencent/mm/plugin/sns/ui/improve/component/y0.java': '''package com.tencent.mm.plugin.sns.ui.improve.component;
public final class y0 {public final ImproveMainUIC e;public y0(ImproveMainUIC owner){e=owner;}
 public void h(vv5.s0 holder,vv5.c item,int position,int type,boolean payload,java.util.List list){}
 public void l(vv5.s0 holder){} }''',
    })
    # Keep the existing production SNS install contract, and use the reviewed
    # card Android drawing boundary. Only declarations shared by both paths
    # are combined below; no production reader, writer or installer is replaced.
    spec = importlib.util.spec_from_file_location('sns_install_contract',
            ROOT / 'scripts/fixtures/sns/install_fixtures.py')
    native = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(native)
    sns = native.extend(ROOT)
    combined = {**sns, **result}
    for name in ('android/content/ContentValues.java',
                 'android/database/sqlite/SQLiteDatabase.java',
                 'com/tencent/wcdb/database/SQLiteDatabase.java',
                 'com/tencent/wcdb/compat/SQLiteDatabase.java'):
        combined[name] = sns[name]
    # Record draw-call alpha and shaders using the shared Android Paint contract double.
    # This verifies command composition, not native rasterization or device pixels.
    combined['android/graphics/Canvas.java'] = combined['android/graphics/Canvas.java'].replace(
            'public int rounds,exclusions,saves,restores;',
            'public final java.util.List<Integer> drawAlphas=new java.util.ArrayList<>();public final java.util.List<Boolean> drawWithShader=new java.util.ArrayList<>();public int rounds,exclusions,saves,restores;').replace(
            'rounds++;roundRects.add(new float[]{r.left,r.top,r.right,r.bottom,rx,ry});',
            'rounds++;drawAlphas.add(paint.getAlpha());drawWithShader.add(paint.shader!=null);roundRects.add(new float[]{r.left,r.top,r.right,r.bottom,rx,ry});')
    combined['im/t6.java'] = sns['im/t6.java'].replace(
            'public class t6 {', 'public class t6 {public String field_userName;')
    combined['jk4/p.java'] = sns['jk4/p.java']
    combined['lk4/b.java'] = sns['lk4/b.java'].replace(
            'public final class b {', 'public final class b implements vv5.c {').replace(
            ' public b(jk4.p info,boolean fold)',
            ' public b(String author){d=new jk4.p();d.field_userName=author;e=false;}'
            ' public b(jk4.p info,boolean fold)')
    combined['zs3/s1.java'] = sns['zs3/s1.java'].replace(
            'public final class s1 {',
            'public final class s1 {public s1(){this(java.util.List.of(),0,java.util.List.of(),java.util.List.of(l0.e),0,0);}')
    combined['zs3/z1.java'] = sns['zs3/z1.java'].replace(
            'public class z1 {', 'public class z1 extends com.tencent.mm.view.recyclerview.WxRecyclerAdapter {').replace(
            'I.fixtureBind();', 'if(I!=null)I.fixtureBind();')
    combined['com/tencent/mm/plugin/sns/ui/improve/component/h2.java'] = sns[
            'com/tencent/mm/plugin/sns/ui/improve/component/h2.java'].replace(
            'public int fixtureCalls;', 'public int commits;public h2(){super(null);}public int fixtureCalls;')
    # Unused integration probes from the larger SNS fixture must not shadow production classes.
    for name in ('com/nice/mm/runtime/host/monet/MonetUiTheme.java',
                 'com/tencent/mm/plugin/taskbar/ui/TaskBarBottomView.java',
                 'com/tencent/mm/plugin/taskbar/ui/TaskBarContainer.java'):
        combined.pop(name, None)
    combined['am5/d.java'] = combined['am5/d.java'].replace('extends vv5.c', 'implements vv5.c')
    combined['vv5/s0.java'] = combined['vv5/s0.java'].replace(
            'public s0(android.view.View v)', 'public s0(){this(null);}public s0(android.view.View v)')
    combined['com/tencent/mm/view/recyclerview/WxRecyclerAdapter.java'] = combined[
            'com/tencent/mm/view/recyclerview/WxRecyclerAdapter.java'].replace(
            ' public int headers;', ' public Object getItem(int index){return data.get(index);}'
            ' public void F0(vv5.s0 holder,int position,java.util.List<Object> payload){} public int headers;')
    return combined
