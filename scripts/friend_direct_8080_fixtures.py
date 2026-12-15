"""3220-only platform shapes for the friend-direct integration tests."""
import ast
from pathlib import Path
import re

VIDEO = Path(__file__).with_name('check_payment_video_8080.py')


def modern(name, text):
    # Single pass: old message f9 (storage) and e9 (row) must stay distinct.
    tokens = dict(gp0='zp0', b41='w41', y1='z1', u1='v1', k7='l7', m1='n1', r1='s1',
                  ph5='fi5', tn3='gp3', lp0='eq0', e9='f9', f9='g9', lj='Oj', Za='mb',
                  v51='q61', r0='s0', qs5='lt5', v5='d5', ij='Mj', rn3='ep3',
                  hg='xf', g7='y6', yc='cd', b72='i82', fj='Ij', p95='ga5',
                  C1='r1', s2='f2', n2='a2', b9='t8', lv5='gw5', o7='M7')
    if name == 'b72/h.java':
        tokens['Y'] = 'Z'
    tokens['a1'] = 'c1' if name in ('rn3/a1.java', 'qs5/v5.java') else 'Z0'
    def convert(value):
        return re.sub(r'\b\w+\b', lambda m: tokens.get(m[0], m[0]), value)
    name, text = convert(name), convert(text)
    for old, new in [('n;->F()I','n;->E()I'), ('int F()', 'int E()'), ('"F"','"E"'),
                     ('ScrollLayout;->b(', 'ScrollLayout;->c('), ('void b(int y,boolean', 'void c(int y,boolean'),
                     ('tree.scroll.b(', 'tree.scroll.c('), ('String l(String room','String m(String room'),
                     ('0x7f0a0f94','0x7f0a0f9b'), ('0x7f0a1c39','0x7f0a1c3e'), ('0x7f0a0f6a','0x7f0a0f71'),
                     ('0x7f0a021c','0x7f0a0217'), ('0x7f0a021a','0x7f0a0215'), ('0x7f0a5ac8','0x7f0a59a1'),
                     ('0x7f0a3ee3','0x7f0a3e8c'), ('0x7f0a6ec8','0x7f0a6d8c'),
                     ('android.app.Dialog F;', 'Object F;public android.app.Dialog G;'), ('.f.F', '.f.G'),
                     ('zp0.j1.Db', 'gg5.k0'), ('import gg5.k0;', ''),
                     ('lt5.d2', 'friendvideo.Events'), ('s61.d3','friendvideo.Events'), ('s61.v2','friendvideo.Events$Row')]:
        text = text.replace(old, new)
    if name.endswith('Checks.java'):
        text = re.sub(r'\bDb\b', 'gg5.k0', text)
        text = re.sub(r'"video([123])"', r'"NSfixture\1"', text)
    return name, text


def platform(fixtures):
    result = dict(modern(k, v) for k, v in fixtures.items() if not k.startswith(('s61/', 'qs5/d2.')))
    kernel = result['zp0/j1.java']
    db, extra = kernel.split('public static class Db {', 1)[1].split(' public static com.tencent.mm.modelbase.s1 e()', 1)
    result['gg5/k0.java'] = 'package gg5; public class k0 {' + db
    result['zp0/b0.java'] = 'package zp0; public class b0 {public gg5.k0 f=new gg5.k0();}'
    result['zp0/j1.java'] = '''package zp0; public class j1 {
        public static volatile boolean ready=true; public static boolean a(){return ready;}
        public static final b0 storage=new b0(); public static b0 x(){return storage;}
        public static f b(){return new f();} public static com.tencent.mm.modelbase.s1 e()''' + extra
    video = next(ast.literal_eval(n.value.args[0]) for n in ast.parse(VIDEO.read_text()).body
                 if isinstance(n, ast.Expr) and isinstance(n.value, ast.Call) and isinstance(n.value.func, ast.Attribute)
                 and n.value.func.attr == 'update')
    result.update({k:v for k,v in video.items() if k not in ('Video8080Checks.java','zp0/j1.java','fi5/n0.java')})
    result['fi5/n0.java'] = result['fi5/n0.java'].replace('var callback=resolved;',
        'if(type==gj0.a2.class)return new fj0.e3();var callback=resolved;')
    result['hr3/b0.java'] = result['hr3/b0.java'].replace('tasks.add((mj0.x0)task);',
        'tasks.add((mj0.x0)task);friendvideo.Events.dispatch((mj0.x0)task);')
    # Exercise the actual new task listener and row lookup. Old video objects are absent.
    result['friendvideo/Events.java'] = '''package friendvideo;
    import java.util.concurrent.*;
    public final class Events {
      public static final java.util.List<mj0.x0> prepared=hr3.b0.tasks;
      public static final java.util.Map<String,Row> records=new ConcurrentHashMap<>();
      public static volatile CountDownLatch entered,release;
      public static volatile boolean noRow,wrongRecipient,fail;
      public static volatile int completed;
      public static final class Row {
        public String a,target;public long n;public String i(){return target;}
      }
      public static void dispatch(mj0.x0 task) {
        if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("Worker required");
        var params=task.params;
        if(!new java.io.File(params.b.a).isFile()||!new java.io.File(params.b.b).isFile())throw new AssertionError("Missing task files");
        var latch=entered; if(latch!=null){entered=null;latch.countDown();try{
          if(!release.await(5,TimeUnit.SECONDS))throw new AssertionError("Gate timeout");
        }catch(InterruptedException e){throw new AssertionError(e);}}
        var row=new Row();row.a=params.b.g;row.n=++completed;row.target=wrongRecipient?"other":params.a;
        if(!noRow){records.put(row.a,row);yx0.j0.rows.put(row.n,new com.tencent.mm.storage.f9(row.a));}
        var id=new com.tencent.mm.plugin.msg.MsgIdTalker(row.n,row.target);
        fj0.e3.event(new hr3.i0(hr3.k0.e,task,fail?1:0,id));
      }
    }'''
    return result
