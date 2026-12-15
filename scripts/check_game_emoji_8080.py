"""Current core/game installer and exact 8080 dispatch, explicit UI/native host doubles."""
from pathlib import Path
import subprocess
import tempfile
from check_game_emoji_adapter import FIXTURES

ROOT = Path(__file__).resolve().parents[1]
fixtures = dict(FIXTURES)
fixtures['com/tencent/mm/storage/f9.java'] = 'package com.tencent.mm.storage; public class f9 {}'
fixtures['ga5/d.java'] = 'package ga5; public interface d {}'
fixtures['fi5/m.java'] = 'package fi5; public interface m {}'
fixtures['fi5/n0.java'] = '''package fi5; public class n0 { public static m c(Class<?> type) throws Exception {
 return (m)type.getConstructor().newInstance(); } }'''
fixtures['com/tencent/mm/storage/z3.java'] = '''package com.tencent.mm.storage; public class z3 {
 public static boolean H3(String talker){return talker.equals("special");} }'''
fixtures['com/tencent/mm/feature/emoji/b0.java'] = fixtures['com/tencent/mm/feature/emoji/b0.java'].replace(
    'public class b0 {', '''public class b0 implements fi5.m {
 public static int legacy; public static Object[] last; public static boolean fail;
 public void Vj(String t,com.tencent.mm.storage.emotion.EmojiInfo e,com.tencent.mm.storage.f9 m,
 com.tencent.mm.plugin.msg.MsgIdTalker id,ga5.d q,int f){legacy++;last=new Object[]{t,e,m,id,q,f};
 if(fail)throw new IllegalStateException("legacy failure");}''')
fixtures['j60/e.java'] = '''package j60; public class e implements fi5.m { public static int sends;
 public static Object[] last; public void Fj(String t,com.tencent.mm.storage.emotion.EmojiInfo e,
 com.tencent.mm.storage.f9 m,com.tencent.mm.plugin.msg.MsgIdTalker id){sends++;last=new Object[]{t,e,m,id};} }'''
fixtures['i82/h.java'] = '''package i82; public class h {
 public static boolean accept,fail; public static int attempts,taskSends; public static Object[] last;
 public static java.util.function.BiFunction<Object,Object[],Object> hook;
 public boolean Y(String t,com.tencent.mm.storage.emotion.EmojiInfo e,com.tencent.mm.storage.f9 m,
 com.tencent.mm.plugin.msg.MsgIdTalker id,ga5.d q,int f){Object[] a={t,e,m,id,q,f};
 return hook==null?original(a):(Boolean)hook.apply(this,a);}
 public static boolean original(Object[] a){attempts++;last=a;if(fail)throw new IllegalStateException("task failure");
 if(accept)taskSends++;return accept;}
 public void outer(Object[] a)throws Exception{if(Y((String)a[0],(com.tencent.mm.storage.emotion.EmojiInfo)a[1],
 (com.tencent.mm.storage.f9)a[2],(com.tencent.mm.plugin.msg.MsgIdTalker)a[3],(ga5.d)a[4],(Integer)a[5]))return;
 if(com.tencent.mm.storage.z3.H3((String)a[0]))new j60.e().Fj((String)a[0],(com.tencent.mm.storage.emotion.EmojiInfo)a[1],
 (com.tencent.mm.storage.f9)a[2],(com.tencent.mm.plugin.msg.MsgIdTalker)a[3]);else new com.tencent.mm.feature.emoji.b0().Vj(
 (String)a[0],(com.tencent.mm.storage.emotion.EmojiInfo)a[1],(com.tencent.mm.storage.f9)a[2],
 (com.tencent.mm.plugin.msg.MsgIdTalker)a[3],(ga5.d)a[4],(Integer)a[5]);} }'''
fixtures['com/nice/mm/runtime/host/gameemoji/GameEmojiUi.java'] = '''package com.nice.mm.runtime.host.gameemoji;
 public class GameEmojiUi { public static boolean ready=true,shown=true; public static java.util.function.IntConsumer selected;
 public static Runnable cancelled,fallback; public static GameEmojiUi open(com.nice.mm.core.feature.FeatureContext c,
 android.app.Application a){return new GameEmojiUi();} public boolean available(){return ready;}
 public boolean show(int t,java.util.function.IntConsumer s,Runnable c,Runnable f){selected=s;cancelled=c;fallback=f;return shown;} }'''

with tempfile.TemporaryDirectory(prefix='nice-game8080-') as temporary:
    work = Path(temporary)
    sources = list((ROOT / 'core/src/main/java').rglob('*.java'))
    runtime = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
    sources += [runtime / p for p in ('SharedGameEmojiTargets.java', 'host/gameemoji/GameEmojiHost.java',
        'host/gameemoji/GameEmojiReplay.java', 'host/versions/v8078/GameEmojiAdapter.java',
        'host/versions/v8080/GameEmojiDispatch.java', 'host/versions/HostCapabilityManifest.java',
        'features/gameemoji/GameEmojiFeature.java')]
    sources += [ROOT / 'scripts/fixtures/host-adaptation/GameEmoji8080Checks.java']
    for name, text in fixtures.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    subprocess.run(['javac', '--release', '17', '-d', str(work), *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', str(work), 'com.nice.mm.runtime.GameEmoji8080Checks'], check=True, timeout=30)
