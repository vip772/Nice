"""Compile the current group runtime slice and run both analysis installers offline."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess

import check_forward as forward

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
FIX = ROOT / 'scripts/fixtures/conversationanalysis'


def production(work, sdk):
    meta = json.loads((sdk / 'validation.json').read_text())
    if meta['result'] != 'PASS' or meta['compiler_result']['returncode'] or meta['changed_inputs']:
        raise ValueError('Expected a verified SDK dependency build')
    baseline = Path(meta['classes_dir'])
    output = work / 'current'
    output.mkdir()
    cp = os.pathsep.join(map(str, [output, baseline, *meta['dependencies']]))
    java = list((ROOT / 'core/src/main/java').rglob('*.java')) + [RUNTIME / name for name in (
        'SharedChatBindings.java', 'SharedChatNameBindings.java', 'SharedForwardTargets.java',
        'host/versions/HostCapabilityManifest.java', 'host/HostDirectory.java', 'host/HostDomains.java',
        'host/HostEnvironment.java', 'platform/MessageStorage.java', 'host/payment/PaymentImageSender.java',
        'host/membertitle/MemberTitleRoles.java', 'host/conversationanalysis/ConversationAnalysisRuntimeConfig.java')]
    kt = [RUNTIME / 'host/chatname/ChatNameSurface.kt']
    for name in ('membertitle', 'realtail', 'conversationanalysis'):
        for folder in ('features', 'host'):
            kt.extend((RUNTIME / folder / name).glob('*.kt'))
    libs = os.pathsep.join(map(str, forward.libs.glob('*.jar')))
    subprocess.run(['java', '-Xmx512m', '-cp', libs, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-Xfriend-paths=' + str(baseline),
                    '-classpath', cp, '-d', output, *kt, *java], check=True, timeout=240)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', output, *java], check=True, timeout=150)
    print(f'PASS {len(java)} Java, {len(kt)} Kotlin rebuilt with SDK dependencies from {sdk}', flush=True)
    return cp


def host(modern):
    files = {name: body for name, body in forward.fixtures.items()
             if name.startswith('android/') and not name.startswith('android/database/sqlite/')}
    files.update({
        'kj5/i4.java': forward.fixtures['kj5/i4.java'],
        'com/tencent/mm/ui/chatting/viewitems/o0.java': forward.fixtures['com/tencent/mm/ui/chatting/viewitems/o0.java'],
        'com/tencent/mm/ui/chatting/viewitems/r0.java': forward.fixtures['com/tencent/mm/ui/chatting/viewitems/r0.java'],
        'com/tencent/mm/ui/chatting/viewitems/ps.java': '''package com.tencent.mm.ui.chatting.viewitems;
            public class ps {public final com.tencent.mm.storage.e9 message = new com.tencent.mm.storage.e9();
                public com.tencent.mm.storage.e9 c(){return message;}}''',
        'com/tencent/mm/storage/e9.java': '''package com.tencent.mm.storage;
            class Base {public String field_talker;}
            public class e9 extends Base {public void set(String target){field_talker=target;}}''',
        'com/tencent/mm/storage/f9.java': '''package com.tencent.mm.storage;
            public class f9 {public static String table="message";
                public String Za(String room){if(!room.endsWith("@chatroom"))throw new AssertionError();return table;}}''',
        'tn3/c4.java': 'package tn3; public interface c4 extends lp0.a {}',
        'lp0/a.java': 'package lp0; public interface a {}',
        'gp0/j1.java': '''package gp0; public class j1 {public static lp0.a v(Class<?> type){
            if(type!=tn3.c4.class)throw new AssertionError();return new com.tencent.mm.plugin.messenger.foundation.h2();}}''',
        'com/tencent/mm/plugin/messenger/foundation/h2.java': '''package com.tencent.mm.plugin.messenger.foundation;
            public class h2 implements tn3.c4 {public com.tencent.mm.storage.f9 lj(){return new com.tencent.mm.storage.f9();}}''',
        'rn3/a1.java': 'package rn3; public interface a1 {}',
        'b41/k7.java': 'package b41; public class k7 {}',
        'ph5/n0.java': '''package ph5; public class n0 {public static Object c(Class<?> type){
            if(type!=rn3.a1.class)throw new AssertionError();return new qs5.v5();}}''',
        'qs5/v5.java': '''package qs5;public class v5 implements rn3.a1 {public static int calls;
            public void ij(android.content.Context context,String id,String path,int mode,String a,String b,b41.k7 options){
                if(!id.equals("to-fixture") || mode!=0 || options!=null)throw new AssertionError();calls++;}}''',
        'com/nice/mm/runtime/host/HostDirectory.java': (FIX / 'HostDirectory.java').read_text(),
        'com/nice/mm/runtime/AnalysisProfileChecks.java': (FIX / 'AnalysisProfileChecks.java').read_text(),
    })
    if not modern:
        return files
    # The old partition owner and new message type both have the simple name f9.
    tokens = {'kj5': 'ak5', 'i4': 'h4', 'ps': 'ws', 'e9': 'f9', 'f9': 'g9', 'Za': 'mb',
              'tn3': 'gp3', 'lp0': 'eq0', 'gp0': 'zp0', 'lj': 'Oj', 'rn3': 'ep3', 'a1': 'c1',
              'ph5': 'fi5', 'qs5': 'lt5', 'v5': 'd5', 'ij': 'Mj', 'b41': 'w41', 'k7': 'l7'}
    pattern = re.compile(r'\b(' + '|'.join(tokens) + r')\b')
    def translate(text):
        return pattern.sub(lambda m: tokens[m[0]], text)
    return {translate(name): translate(body) if not name.startswith('android/') else body for name, body in files.items()}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True)
    parser.add_argument('--work', type=Path, required=True)
    parser.add_argument('--candidate', action='store_true', help='3220 only, add the one pending capability for preflight')
    options = parser.parse_args()
    options.work.mkdir(parents=True, exist_ok=False)
    production_cp = production(options.work, options.sdk)
    for modern in (False, True):
        target = options.work / ('3220' if modern else '3180')
        target.mkdir()
        paths = []
        for name, body in host(modern).items():
            path = target / 'src' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body)
            paths.append(path)
        cp = str(target) + os.pathsep + production_cp
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', target, *paths], check=True, timeout=90)
        subprocess.run(['java', '-ea', f'-Dnice.install.files={target}', f'-Dnice.install.source={__file__}',
                        '-cp', cp, 'com.nice.mm.runtime.AnalysisProfileChecks', str(modern).lower(),
                        str(modern and options.candidate).lower()], check=True, timeout=60)


if __name__ == '__main__':
    main()
