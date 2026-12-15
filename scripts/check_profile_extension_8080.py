"""Current profile production overlay, two exact host JVM boundaries; no APK/device acceptance.

Unrelated installer bodies remain retained SDK dependencies. This suite exercises profile alone;
the ordinary-create observer/new-group-mute interaction has its own companion suite.
"""
from pathlib import Path
import ast
import os
import subprocess
import sys
import shutil
import tempfile
from balance_coexistence_fixtures import extend as balance_extend
from profile_extension_fixtures import extend as profile_extend
from message_details_fixtures import extend as message_extend

ROOT = Path(__file__).resolve().parents[1]
source = ROOT / 'scripts/check_custom_balance.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    nodes.append(node)
ns = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), ns)
base = message_extend(profile_extend(balance_extend(ns['fixtures'], ROOT)), worker_sender=False)
sdk = Path(os.environ.get('NICE_GROUP_SDK', '/tmp/nice-wechat8080-sdk-final/runtime'))
manifest = '--manifest' in sys.argv
for modern in (False, True):
    fixtures = dict(base)
    fixtures['android/util/TypedValue.java'] = fixtures['android/util/TypedValue.java'].replace('public class TypedValue {', 'public class TypedValue {public static final int COMPLEX_UNIT_PX=0;')
    fixtures['android/util/AtomicFile.java'] = fixtures['android/util/AtomicFile.java'].replace(
        'public void failWrite(FileOutputStream output)throws IOException{output.close();Files.deleteIfExists(Path.of(file+".new"));}',
        'public void failWrite(FileOutputStream output){try{output.close();Files.deleteIfExists(Path.of(file+".new"));}catch(IOException failure){throw new IllegalStateException(failure);}}')
    test = (ROOT / 'scripts/fixtures/profile/ProfileExtensionChecks.java').read_text()
    test = test.replace('definition,\n                                    c -> {', 'definition.withRequirements(FeatureRequirements.required("Exact profile fixture",com.nice.mm.core.host.HostCapability.DIRECTORY,com.nice.mm.core.host.HostCapability.PROFILE_EXTENSION)),\n                                    c -> {')
    # Other SDK installers are compile dependencies, never registered by this focused run.
    test = test.replace('definition.id().equals(ID) || OTHERS.contains(definition.id())', 'definition.id().equals(ID)')
    test = test.replace('d.id().equals(ID) || OTHERS.contains(d.id())', 'd.id().equals(ID)')
    test = test.replace('            coexistence();', '').replace('            rollback();', '').replace('            reverseFailures();', '')
    test = test.replace('nativeHooks.size() == 81', 'nativeHooks.size() == 1').replace('nativeHooks.size() == 90', 'nativeHooks.size() == 10')
    if manifest:
        test = test.replace('definition.withRequirements(FeatureRequirements.required("Exact profile fixture",com.nice.mm.core.host.HostCapability.DIRECTORY,com.nice.mm.core.host.HostCapability.PROFILE_EXTENSION))', 'definition')
    if modern:
        mapping = {
            'kh5.z': 'ai5.b0', 'package kh5;': 'package ai5;', 'class z ': 'class b0 ',
            'qy3': 'rz3', 'qn.o': 'tn.p', 'qn.w': 'tn.x', 'package qn;': 'package tn;',
            'x91': 'sa1', 'b41.y1': 'w41.z1', 'class y1 ': 'class z1 ',
            'gp0': 'zp0', 'com.tencent.mm.modelbase.r1': 'com.tencent.mm.modelbase.s1',
            'com.tencent.mm.modelbase.m1': 'com.tencent.mm.modelbase.n1',
            'class r1 ': 'class s1 ', 'class m1 ': 'class n1 ',
            'h(m1 ': 'h(n1 ', 'g(m1 ': 'g(n1 ', 'd(m1 ': 'd(n1 ',
            'storage.y3': 'storage.z3', 'class y3 ': 'class z3 ', 'public y3(': 'public z3(',
        }
        pathmap = {'kh5/z.java': 'ai5/b0.java', 'qy3/': 'rz3/', 'qn/o.java': 'tn/p.java',
                   'qn/w.java': 'tn/x.java', 'x91/': 'sa1/', 'b41/y1.java': 'w41/z1.java',
                   'gp0/': 'zp0/', '/modelbase/r1.java': '/modelbase/s1.java',
                   '/modelbase/m1.java': '/modelbase/n1.java', '/storage/y3.java': '/storage/z3.java'}
        converted = {}
        for name, text in fixtures.items():
            if name == 'qn/o.java':
                text = text.replace('class o ', 'class p ').replace('public o(', 'public p(')
            if name == 'qn/w.java':
                text = text.replace('class w ', 'class x ').replace('public w(', 'public x(')
            if name == 'b41/y1.java':
                text = text.replace('package b41;', 'package w41;')
            for old, new in pathmap.items():
                name = name.replace(old, new)
            for old, new in mapping.items():
                text = text.replace(old, new)
            converted[name] = text
        fixtures = converted
        # The 3220 APK declares the bound z3 -> contact.s -> lm.f2 chain;
        # only lm.f2.a1() returns field_username. Do not carry the 3180 y3.b1()
        # fixture through the package rename, or the wrong production lookup passes.
        fixtures['lm/f2.java'] = '''package lm;
        public class f2 {private final String field_username;
        public f2(String value){field_username=value;}
        public String a1(){return field_username;}}'''
        fixtures['com/tencent/mm/contact/s.java'] = '''package com.tencent.mm.contact;
        public class s extends lm.f2 {public s(String value){super(value);}}'''
        fixtures['com/tencent/mm/storage/z3.java'] = '''package com.tencent.mm.storage;
        public class z3 extends com.tencent.mm.contact.s {public z3(String value){super(value);}}'''
        for old, new in mapping.items():
            test = test.replace(old, new)
        header = 'com/tencent/mm/plugin/profile/ui/NormalProfileHeaderPreference.java'
        fixtures[header] = fixtures[header].replace('void B(', 'void x(')
        pref = 'com/tencent/mm/ui/base/preference/Preference.java'
        for old, new in [('void J(', 'void H('), ('void S(', 'void R('), ('void P(', 'void N(')]:
            fixtures[pref] = fixtures[pref].replace(old, new)
        screen = 'com/tencent/mm/ui/base/preference/g0.java'
        fixtures[screen] = fixtures[screen].replace('.J(', '.H(').replace('.S(', '.R(')
        wrapper = 'ai5/b0.java'
        fixtures[wrapper] = fixtures[wrapper].replace('int q(', 'int p(').replace('long w(', 'long v(')
        test = test.replace('getDeclaredMethod("B", android.view.View.class)', 'getDeclaredMethod("x", android.view.View.class)')
        test = test.replace('List.of("q", "l", "m", "w")', 'List.of("p", "l", "m", "v")').replace('method.equals("q")', 'method.equals("p")')
        environment = 'new FeatureEnvironment(com.nice.mm.core.host.HostProfile.V8080_3220,java.util.Set.of(com.nice.mm.core.host.HostCapability.DIRECTORY,com.nice.mm.core.host.HostCapability.PROFILE_EXTENSION))'
        if manifest:
            environment = 'com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(com.nice.mm.core.host.HostProfile.V8080_3220)'
        test = test.replace(', 3180)', ', ' + environment + ')')
        fixtures['eq0/a.java'] = 'package eq0; public interface a {}'
        fixtures['gp3/c4.java'] = 'package gp3;public interface c4 extends eq0.a {}'
        fixtures['com/tencent/mm/plugin/messenger/foundation/h2.java'] = '''package com.tencent.mm.plugin.messenger.foundation;
        public class h2 implements gp3.c4 {public com.tencent.mm.storage.g9 Oj(){return new com.tencent.mm.storage.g9();}}'''
        fixtures['com/tencent/mm/storage/g9.java'] = '''package com.tencent.mm.storage;public class g9 {
        public String mb(String talker){return "message";}}'''
        fixtures['zp0/j1.java'] = fixtures['zp0/j1.java'].replace('public static lp0.a v(Class<?> key)', 'public static eq0.a v(Class<?> key)')
    fixtures['com/nice/mm/runtime/ProfileExtensionChecks.java'] = test
    if manifest and not modern:
        fixtures['com/nice/mm/runtime/ProfileExtensionChecks.java'] = test.replace(', 3180)', ', com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(com.nice.mm.core.host.HostProfile.V8078_3180))')
    with tempfile.TemporaryDirectory(prefix='nice-profile8080-') as tmp:
        out = Path(tmp)
        paths = []
        for name, text in fixtures.items():
            path = out / 'fixtures' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            paths.append(path)
        paths += [ROOT / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in ('PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java')]
        paths += [ROOT / 'scripts/fixtures/balance/CustomBalanceRuntimeChecks.java']
        paths += [path for path in (ROOT / 'scripts/fixtures/profile').glob('*.java') if path.name != 'ProfileExtensionChecks.java']
        production = list((ROOT / 'core/src/main/java').rglob('*.java'))
        host = ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/profile'
        feature = ROOT / 'runtime/src/main/java/com/nice/mm/runtime/features/profile'
        production += list(host.glob('*.java')) + list(feature.glob('*.java'))
        production += [ROOT / 'runtime/src/main/java/com/nice/mm/runtime/platform/MessageStorage.java']
        production += [ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java']
        kotlin = list(host.glob('*.kt')) + list(feature.glob('*.kt'))
        cp = ':'.join(map(str, [out, sdk, *ns['deps']]))
        subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, ns['libs'].glob('*.jar'))),
                        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                        '-jvm-target', '17', '-classpath', cp, '-Xfriend-paths=' + str(sdk), '-d', tmp,
                        *map(str, kotlin), *map(str, production), *map(str, paths)], check=True, timeout=180)
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', tmp, *map(str, production), *map(str, paths)], check=True, timeout=120)
        if os.environ.get('NICE_PROFILE_CLASSES'):
            destination = Path(os.environ['NICE_PROFILE_CLASSES'])
            shutil.copytree(out / 'com/nice/mm/runtime/features/profile', destination / 'com/nice/mm/runtime/features/profile', dirs_exist_ok=True)
        command = ['java', '-Dnice.install.source=' + str(source), '-Dnice.install.files=' + tmp,
                   '-cp', os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar') + ':' + cp,
                   'com.nice.mm.runtime.ProfileExtensionChecks']
        for arguments in ([], ['--binding-files']):
            subprocess.run(command + arguments, check=True, timeout=90)
        print('PASS', 3220 if modern else 3180, 'current production profile installer/native ABI;', 'published manifest' if manifest else 'explicit dedicated capability fixture', flush=True)
