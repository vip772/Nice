"""Dual-profile mention installer tests. All rows, UI, host services and sends are JVM doubles."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess

import check_forward
from game_emoji_fixtures import extend as games
from text_mention_fixtures import extend as text
from mention_render_fixtures import render_doubles

ROOT = Path(__file__).resolve().parents[1]
P = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
TEST = ROOT / 'runtime/src/test/java/com/nice/mm/runtime'
FIX = ROOT / 'scripts/fixtures'


def production(work, sdk):
    meta = json.loads((sdk / 'validation.json').read_text())
    if meta['result'] != 'PASS' or meta['compiler_result']['returncode'] or meta['changed_inputs']:
        raise ValueError('Expected successful SDK dependency build')
    current = work / 'production'
    current.mkdir()
    deps = [current, meta['classes_dir'], *meta['dependencies']]
    java = [*(ROOT / 'core/src/main/java').rglob('*.java'), *P.glob('Shared*.java'),
            *(P / 'features/mention').glob('*.java'), *(P / 'host/gameemoji').glob('*.java')]
    java += [P / name for name in ('RuntimeServices.java', 'host/versions/HostCapabilityManifest.java',
        'platform/MessageStorage.java', 'platform/LocalSystemMessages.java', 'platform/FeatureUi.java',
        'platform/AvatarBadge.java', 'config/SpecifiedMentionConfig.java', 'features/gameemoji/GameEmojiFeature.java',
        'host/versions/v8080/GameEmojiDispatch.java', 'host/versions/v8078/GameEmojiAdapter.java')]
    subprocess.run(['javac','--release','17','-cp',os.pathsep.join(map(str,deps)),'-d',current,*java],check=True)
    print(f'PASS current {len(java)} Java inputs including installers, core, runtime and shared managers',flush=True)
    return deps


def new_abi(value):
    # Apply only to synthetic host classes and test drivers. Production bytecode is identical for both VMs.
    names = {'e9':'f9','f9':'g9','gp0':'zp0','lp0':'eq0','tn3':'gp3','dx0':'xx0','vu1':'aw1',
             'y3':'z3','pm':'an','om':'zm','gk5':'wk5','e4':'A3','n5':'f5','V0':'Q0','ba':'ca',
             'kj5':'ak5','i4':'h4','ps':'ws','vv5':'qw5','E0':'C0','lj':'Oj','Za':'mb','yb':'Zb',
             'c72':'j82','pc5':'gd5','kk0':'el0','xw3':'zx3','p95':'ga5'}
    return re.sub(r'\b('+'|'.join(names)+r')\b', lambda match: names[match.group()], value)


def modernize(f):
    # Keep unrelated 3180 wallet types available to their bundled assertion helpers.
    for path in ('gp0/j1.java','gp0/RecallDatabase.java','gp0/y.java','lp0/a.java','tn3/c4.java','tn3/f4.java',
                 'com/tencent/mm/plugin/messenger/foundation/h2.java','com/tencent/mm/storage/f9.java',
                 'com/tencent/mm/storage/ba.java','com/tencent/mm/ui/chatting/component/om.java',
                 'com/tencent/mm/ui/chatting/component/pm.java','com/tencent/mm/ui/chatting/component/a.java',
                 'com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java','com/tencent/mm/pluginsdk/ui/chat/n5.java',
                 'com/tencent/mm/ui/chatting/viewitems/ps.java','com/tencent/mm/ui/chatting/viewitems/o0.java',
                 'com/tencent/mm/ui/chatting/viewitems/b0.java','com/tencent/mm/ui/chatting/adapter/k.java',
                 'com/tencent/mm/pluginsdk/model/app/k0.java','dx0/r.java','vu1/d1.java','kj5/i4.java','gk5/d.java',
                 'c72/y.java','pc5/kk0.java','vv5/s0.java','xw3/l.java','xw3/n.java','p95/d.java'):
        f[new_abi(path)] = new_abi(f[path])
    # Only the old helper references e9. The 3220 row itself does not inherit any 3180 storage methods.
    f['com/tencent/mm/storage/f9.java'] = new_abi(f['com/tencent/mm/storage/e9.java'])
    f['gp0/j1.java']=f['gp0/j1.java'].replace('return new com.tencent.mm.plugin.messenger.foundation.h2();',
                                            'throw new AssertionError("legacy storage requested");')
    f['gd5/el0.java']='package gd5;public class el0 {public String p;public int op(int code,Object[] values){return 0;}}'
    f['di0/c.java']='''package di0;public abstract class c {
        public static final void a(String room,String body,int type,int flags,java.util.Map<?,?> source,
                                   String ref,String xml) {} }'''
    key = 'com/tencent/mm/storage/g9.java'
    f[key] = f[key].replace('Bb(f9 message,boolean notify)', 'a(f9 message,boolean notify,boolean second)')
    key = 'com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java'
    f[key] = f[key].replace('LinearLayout L=', 'LinearLayout N=').replace('ga5.i info','p95.i info')
    key = 'com/tencent/mm/pluginsdk/model/app/k0.java'
    f[key] = f[key].replace('boolean U(', 'boolean W(').replace('Pair M(', 'Pair O(')
    f['w41/ba.java']='package w41;public class ba {public static long o(String t,long stamp){return stamp;}}'
    f['com/tencent/mm/storage/z3.java']='package com.tencent.mm.storage;public class z3 {public static boolean H3(String t){return false;}}'
    f['fi5/m.java']='package fi5;public interface m {}'
    f['fi5/n0.java']='package fi5;public class n0 {public static m c(Class<?> type)throws Exception{return (m)type.getConstructor().newInstance();}}'
    f['j60/e.java']='''package j60;public class e implements fi5.m {public void Fj(String t,com.tencent.mm.storage.emotion.EmojiInfo emoji,
        com.tencent.mm.storage.f9 row,com.tencent.mm.plugin.msg.MsgIdTalker id){throw new AssertionError("not a special recipient");}}'''
    key = 'com/tencent/mm/feature/emoji/b0.java'
    f[key] = f[key].replace('class b0 {','''class b0 implements fi5.m {
        public void Vj(String t,com.tencent.mm.storage.emotion.EmojiInfo emoji,com.tencent.mm.storage.f9 row,
          com.tencent.mm.plugin.msg.MsgIdTalker id,ga5.d callback,int flags){original(new Object[]{t,emoji,row,id,callback,flags});}''')
    f['i82/h.java']='''package i82;public class h {
        public static boolean accept;
        public boolean Y(String t,com.tencent.mm.storage.emotion.EmojiInfo e,com.tencent.mm.storage.f9 m,
                   com.tencent.mm.plugin.msg.MsgIdTalker id,ga5.d q,int f){
            return com.nice.mm.runtime.GameEmojiChecks.route(this,new Object[]{t,e,m,id,q,f});}}'''
    return f


def driver(name, modern):
    value = (FIX / name).read_text().replace('registry.apply(values, 3180)', 'registry.apply(values, MentionProfileChecks.env)')
    # Unmodified after observers call proceed() with no replacement arguments.
    value = value.replace('original.apply((Object[])values[values.length - 1])',
                          'original.apply(values==null||values.length==0?args:(Object[])values[values.length - 1])')
    if name.endswith('GameEmojiChecks.java'):
        anchor='return (long)b0.sends;\n                });'
        assert value.count(anchor)==1
        value=value.replace(anchor,anchor+'''
                MentionProfileChecks.emojiRequest(row.field_talker,b0.sends,inserted.get(inserted.size()-1));
                MentionProfileChecks.emojiRequest(row.field_talker,b0.sends,List.of());''')
    if not modern:
        return value
    value = new_abi(value)
    value = re.sub(r'"Bb", (?:com\.tencent\.mm\.storage\.)?f9\.class, boolean\.class',
                   '"a", com.tencent.mm.storage.f9.class, boolean.class, boolean.class',value)
    value = re.sub(r'new Object\[\]\{row,\s*true\}', 'new Object[]{row,true,false}', value)
    if name.endswith('SpecifiedMentionInstallationChecks.java'):
        # k0.O stores Type57 as a quote row via Zb -> a(row, false, true).
        value = value.replace('message.xml, APP, source',
                              'message.xml, message.xml.contains("<type>57</type>") ? QUOTE : APP, source')
        value = value.replace('new Object[]{row,true,false}', 'new Object[]{row,false,true}')
    value = value.replace('footer.L.', 'footer.N.')
    if name.endswith('GameEmojiChecks.java'):
        value = value.replace('return b0.class.getMethod("sj"', 'return i82.h.class.getMethod("Y"')
        value = value.replace('try { invoke(sender(), receiver, args, values -> { b0.original(values); return null; }); }', '''
            if (!route(new i82.h(),args)) b0.original(args);
        }
        public static boolean route(Object receiver,Object[] args) {
            try { return (boolean)invoke(sender(),receiver,args,a->{
                if(i82.h.accept)b0.original(a);return i82.h.accept;}); }''')
    return value


def run(work,deps,modern,candidate):
    folder=work/('3220' if modern else '3180')
    fixtures=text(games(check_forward.fixtures))
    render_doubles(fixtures)
    # The native constructor's request path is scene.d.a.a.e, with exactly one emoji item.
    key='c72/y.java'
    fixtures[key]=fixtures[key].replace('class y {','''class y {
        public final Request d=new Request();
        public static class Request { public final Body a=new Body(); }
        public static class Body { public final ListNode a=new ListNode(); }
        public static class ListNode { public final java.util.LinkedList<pc5.kk0> e=new java.util.LinkedList<>(); }''')
    if modern:
        modernize(fixtures)
    for name in ('gameemoji/GameEmojiChecks.java','text-mention/SpecifiedMentionInstallationChecks.java'):
        fixtures[Path(name).name]=driver(name,modern)
    paths=[TEST/'PaymentInstallationBudgetChecks.java',TEST/'TransferInstallationBudgetChecks.java',
           TEST/'features/mention/MentionNoticeChecks.java',
           FIX/'balance/CustomBalanceRuntimeChecks.java',FIX/'text-mention/MentionProfileChecks.java']
    for name,source in fixtures.items():
        path=folder/'src'/name
        path.parent.mkdir(parents=True,exist_ok=True)
        path.write_text(source)
        paths.append(path)
    xml=next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    cp=os.pathsep.join(map(str,[folder,xml,os.environ.get('NICE_TEST_JSON_JAR','/tmp/join-json-20240303.jar'),*deps]))
    subprocess.run(['javac','--release','17','-cp',cp,'-d',folder,*paths],check=True)
    subprocess.run(['java','-ea','-Dnice.install.files='+str(folder/'host-files'),'-Dnice.profile.files='+str(folder/'profile-files'),
                    '-cp',cp,'com.nice.mm.runtime.MentionProfileChecks',folder.name,'candidate' if modern and candidate else 'manifest'],
                   check=True,timeout=150)


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk',type=Path,required=True)
    parser.add_argument('--work',type=Path,required=True)
    parser.add_argument('--candidate',action='store_true',help='Add only MENTION_EXTENSION to the 3220 fixture environment')
    args=parser.parse_args()
    args.work.mkdir(parents=True,exist_ok=False)
    dependencies=production(args.work,args.sdk)
    for profile in (False,True):
        run(args.work,dependencies,profile,args.candidate)
