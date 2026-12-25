"""Targeted SDK/API102 voice compile and offline tests against two isolated host ABIs."""
import argparse
import json
import os
import re
import subprocess
import tempfile
from pathlib import Path

import check_forward as forward
from check_voice_extension import check_stable_playback_surface, extend

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
TESTS = ROOT / 'scripts/fixtures'
PACKAGE = 'com/nice/mm/runtime/'
SUITES = ('VoiceExtensionRuntimeChecks', 'VoicePlaybackChecks', 'VoicePlaybackActionChecks',
          'VoiceTransferRuntimeChecks', 'VoiceProfileChecks', 'VoiceHiFiChecks', 'VoicePanelChecks', 'ForwardVoicePlayerChecks', 'FloatingVoiceChecks')


def compile_current(work, sdk):
    meta = json.loads((sdk / 'validation.json').read_text())
    if meta['result'] != 'PASS' or meta['compiler_result']['returncode'] or meta['changed_inputs']:
        raise ValueError('Expected a successful SDK dependency build')
    baseline = Path(meta['classes_dir'])
    deps = [baseline, *map(Path, meta['dependencies'])]
    classes = work / 'production'
    classes.mkdir(parents=True)
    java = [*(ROOT / 'core/src/main/java').rglob('*.java'), *RUNTIME.glob('Shared*.java')]
    java += [RUNTIME / name for name in ('RuntimeServices.java', 'host/HostEnvironment.java',
            'host/versions/HostCapabilityManifest.java', 'host/chat/ChatBindingContract.java',
            'config/ForwardPickerProtocol.java', 'platform/HostRecoverySignals.java', 'host/payment/PaymentNetwork.java')]
    kotlin = [*(RUNTIME / 'host/voice').glob('*.kt'), *(RUNTIME / 'features/voice').glob('*.kt'),
              *(RUNTIME / 'host/forward').glob('Voice*.kt'), RUNTIME / 'config/VoicePlaybackInfo.kt',
              RUNTIME / 'config/VoicePanelProtocol.kt', RUNTIME / 'host/home/QQMusicClient.kt']
    kotlin += [RUNTIME / 'host/forward' / (name + '.kt') for name in (
        'ForwardVoices', 'ForwardHost', 'ForwardResources', 'ForwardReflection', 'ForwardTargets',
        'ForwardDisk', 'ForwardContacts', 'ForwardSendPolicy', 'ForwardUi', 'MultiSelectMessageMenuLocator',
        'MultiSelectMessageResolver', 'MultiSelectMessageUi', 'SingleMessageMenuLocator', 'WeChatMessage',
        'WeChatMessageTypes')]
    cp = os.pathsep.join(map(str, [classes, *deps]))
    libs = os.pathsep.join(map(str, forward.libs.glob('*.jar')))
    # The retained SDK classes reference the Compose compiler's generated stability fields.
    plugin = next(forward.libs.glob('kotlin-compose-compiler-plugin-embeddable-*.jar'))
    subprocess.run(['java', '-Xmx520m', '-cp', libs, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-Xplugin=' + str(plugin),
                    '-Xfriend-paths=' + str(baseline),
                    '-classpath', cp, '-d', classes, *kotlin, *java], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', classes, *java], check=True)
    print('PASS', len(java) + len(kotlin), 'current targeted SDK/API102 inputs, other dependencies from', sdk, flush=True)
    return [classes, *deps]


def modern_sources(files):
    # Never put 3180 classes on the 3220 classpath. Keep only the voice-related host doubles.
    chat = 'com/tencent/mm/ui/chatting/'
    hosts = ['com/tencent/mm/storage/e9', 'com/tencent/mm/modelbase/m1', 'com/tencent/mm/modelbase/r1',
             'com/tencent/mm/ui/MMBaseActivity', 'com/tencent/mm/ui/transmit/MsgRetransmitUI',
             'im/c8', 'hn5/a', 'am5/d', 'gk5/d', 'ak5/l2', 'b41/c', 'b41/y1', 'ck5/j', 'kj5/i4',
             'wb0/b', 'rn3/u0', 'ou5/x', 'pv/p0', 'qv/h1', 'v61/c1', 'v61/d1', 'v61/o']
    hosts += [chat + 'viewitems/' + name for name in ('o0', 'r0', 'ps', 'h0', 'bq', 'iq', 'nq')]
    hosts += [chat + 'component/' + name for name in ('b5', 'l5', 'm5', 'n5', 'vo')]
    hosts += [chat + 'manager/c', 'bm/y0', PACKAGE + 'FakeVoiceDurationRuntimeChecks']
    names = {'gk5': 'wk5', 'am5': 'qm5', 'hn5': 'xn5', 'b41': 'w41', 'y1': 'z1', 'im': 'lm',
             'c8': 'd8', 'e9': 'f9', 'bq': 'gq', 'iq': 'nq', 'nq': 'sq', 'ps': 'ws', 'vo': 'gp',
             'ak5': 'qk5', 'l2': 'n2', 'kj5': 'ak5', 'i4': 'h4', 'ck5': 'sk5', 'm5': 'u5',
             'n5': 'v5', 'l5': 't5', 'b5': 'j5', 'v61': 'q71', 'd1': 'e1', 'c1': 'd1',
             'wb0': 'mc0', 'rn3': 'ep3', 'Dj': 'gk', 'qv': 'vv', 'pv': 'uv', 'ej': 'Hj',
             'ou5': 'jv5', 'm1': 'n1', 'r1': 's1', 'Z1': 'a2', 'z0': 'A0'}
    tokens = re.compile(r'\b(' + '|'.join(names) + r')\b')

    def translate(text):
        return tokens.sub(lambda m: names[m[0]], text)

    # Only the Session, dispatcher and client are needed from the legacy N-forward driver.
    session = files[PACKAGE + 'ForwardChecks.java']
    session = session[:session.index('    static SelectedMessageSnapshot text(')] + session[
        session.index('    interface Action '):session.index('    static android.view.MenuItem item(')] + '}\n'
    files[PACKAGE + 'ForwardChecks.java'] = session
    shared = files[PACKAGE + 'ForwardSharedChecks.java']
    files[PACKAGE + 'ForwardSharedChecks.java'] = shared[:shared.index('    static void semantics(')] + '}\n'
    picker = files[PACKAGE + 'ForwardPickerChecks.java']
    files[PACKAGE + 'ForwardPickerChecks.java'] = picker[:picker.index('    /** Exercise the actual host bridge;')] + '}\n'
    files[chat + 'manager/c.java'] = files[chat + 'manager/c.java'].replace('Object a(', 'ho.e a(')
    files['ak5/l2.java'] = 'package ak5; public interface l2 extends ho.e {}'
    files[chat + 'component/vo.java'] = files[chat + 'component/vo.java'].replace('void b(', 'void w0(')
    files[chat + 'viewitems/nq.java'] = files[chat + 'viewitems/nq.java'].replace('boolean o(', 'boolean p(')
    result = {k: v for k, v in files.items() if k.startswith(('android/', 'androidx/', 'com/tencent/wcdb/',
                                                            'me/', 'fixture/', 'kh5/', PACKAGE + 'host/'))}
    for name in [*hosts, *(PACKAGE + suite for suite in (*SUITES, 'ForwardSharedChecks', 'ForwardPickerChecks', 'ForwardChecks'))]:
        result[translate(name) + '.java'] = translate(files[name + '.java'])
    result['ho/e.java'] = 'package ho;public interface e {}'
    result['fi5/n0.java'] = '''package fi5; public class n0 {public static Object c(Class<?> type){
        if (type==ep3.u0.class) return new mc0.b(); if (type==vv.h1.class) return new uv.p0();
        throw new AssertionError("Unexpected service: "+type); }}'''
    result['zp0/j1.java'] = '''package zp0; public class j1 {
        public static com.tencent.mm.modelbase.s1 e(){return new com.tencent.mm.modelbase.s1();}}'''
    return result


def host_sources(modern):
    from voice_floating_fixtures import extend as floating_fixtures
    files = extend(forward.fixtures)
    floating_fixtures(files)
    for suite in ('ForwardChecks', 'ForwardSharedChecks', 'ForwardPickerChecks'):
        files[PACKAGE + suite + '.java'] = (TESTS / 'forward' / (suite + '.java')).read_text()
    for name in ('VoiceProfileChecks.java', 'VoicePanelChecks.java', 'VoiceHiFiChecks.java', 'FloatingVoiceChecks.java'):
        files[PACKAGE + name] = (TESTS / 'voice' / name).read_text()
    key = PACKAGE + 'ForwardChecks.java'
    assert files[key].count('registry.apply(values,3180);') == 1
    files[key] = files[key].replace('registry.apply(values,3180);', 'registry.apply(values,VoiceProfileChecks.environment());')
    files['v61/c1.java'] = '''package v61; public class c1 {
        public static int length; public static boolean fail;
        public android.content.ContentValues b(){ if(fail)throw new IllegalStateException("optional duration");
        var row = new android.content.ContentValues();row.put("VoiceLength",length);return row;} }'''
    files['pv/p0.java'] = files['pv/p0.java'].replace('v61.d1.order.add(',
        'if(key!=ou5.x.j)throw new AssertionError("Wrong voice key");v61.d1.order.add(')
    files['wb0/b.java'] = files['wb0/b.java'].replace('return voicePath;',
        'return paths.getOrDefault(name,voicePath);').replace('public static String voicePath=',
        'public static final java.util.Map<String,String> paths=new java.util.HashMap<>();public static String voicePath=')
    if modern:
        return modern_sources(files)
    for group in ('balance', 'message', 'forward', 'forward/im'):
        for src in (TESTS / group).glob('*.java'):
            if src.name != 'ChatBinding8080Checks.java':
                files.setdefault(PACKAGE + src.name, src.read_text())
    return files


def panel_views(sources, modern):
    # HTTP, media, widgets and ChatFooter are doubles. The panel controller and transport are production.
    sources['fixture/PanelMusicFixture.java'] = (TESTS / 'voice/PanelMusicFixture.java').read_text()
    key = 'android/view/View.java'
    sources[key] = sources[key].replace('public boolean isShown()',
        'public boolean isEnabled(){return true;} public boolean isShown()').replace(
        'mListenerInfo.mOnLongClickListener = value;', 'longClickable = true; mListenerInfo.mOnLongClickListener = value;')
    key = 'android/app/Activity.java'
    sources[key] = sources[key].replace('public void onResume()',
        'public android.view.View findViewById(int id){return null;} public void onResume()')
    key = 'android/graphics/Paint.java'
    sources[key] = sources[key].replace('public enum Style',
        'public enum Join {ROUND} public void setStrokeJoin(Join j){} public enum Style')
    key = 'android/graphics/Path.java'
    sources[key] = sources[key].replace('public Path()', 'public void lineTo(float x,float y){} public void close(){} public Path()')
    sources['com/tencent/mm/ui/LauncherUI.java'] = (
        'package com.tencent.mm.ui; public class LauncherUI extends android.app.Activity {}')
    sources['com/tencent/mm/ui/widget/imageview/WeImageButton.java'] = (
        'package com.tencent.mm.ui.widget.imageview; public class WeImageButton extends android.view.View {'
        'public WeImageButton(android.content.Context c){super(c);}}')
    key = 'com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java'
    if modern:
        sources[key] = ('package com.tencent.mm.pluginsdk.ui.chat; public class ChatFooter extends android.view.View {'
                        'public ChatFooter(android.content.Context c){super(c);} public void onAttachedToWindow(){} }')
    sources[key] = sources[key].replace('super(c);',
        'super(c); q=new com.tencent.mm.ui.widget.imageview.WeImageButton(c);q.parent(this);').replace(
        'public void onAttachedToWindow()',
        'public com.tencent.mm.ui.widget.imageview.WeImageButton q; public String d;public int mode=1;'
        'public void setUserName(String value){d=value;} public int getMode(){return mode;}'
        'public void onAttachedToWindow()')

def run_profile(out, deps, modern):
    sources = host_sources(modern)
    panel_views(sources, modern)
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    json_jar = Path(os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar'))
    cp = os.pathsep.join(map(str, [out, ROOT / 'app/src/main', xml, json_jar, *deps]))
    paths = [ROOT / 'runtime/src/test/java' / PACKAGE / name for name in
             ('PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java')]
    for name, text in sources.items():
        path = out / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', out, *paths], check=True)
    if not modern:
        alias = out / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
        alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    for suite in SUITES:
        # The 3220 driver executes the common multi-voice cases directly. The full N-forward
        # installer needs its own host doubles beyond this isolated voice ABI.
        if modern and suite == 'VoiceTransferRuntimeChecks':
            continue
        root = out / suite
        root.mkdir()
        subprocess.run(['java', '-ea', '-Dnice.voice.modern=' + str(modern).lower(),
                        f'-Dnice.install.source={forward.source}', f'-Dnice.install.files={root}',
                        f'-Dnice.plugin.test.files={root}', f'-Dnice.profile.files={root}',
                        '-cp', cp, 'com.nice.mm.runtime.' + suite], check=True, timeout=120)
    # A DEX-only loader: no app/src/main on the classpath. Keep the original loader tests above.
    root = out / 'module-assets'
    root.mkdir()
    asset_cp = os.pathsep.join(map(str, [out, xml, json_jar, *deps]))
    subprocess.run(['java', '-ea', '-Dnice.voice.modern=' + str(modern).lower(),
                    f'-Dnice.install.source={root}/module.zip', f'-Dnice.install.files={root}',
                    f'-Dnice.plugin.test.files={root}', f'-Dnice.profile.files={root}',
                    '-cp', asset_cp, 'com.nice.mm.runtime.FloatingVoiceChecks',
                    ROOT / 'app/src/main/assets/nice/voice/ballet.nvb'], check=True, timeout=120)
    print('PASS voice', out.name, 'published manifest; JVM doubles, no host or native codec execution', flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True, help='Dependency build directory containing validation.json')
    args = parser.parse_args()
    check_stable_playback_surface()
    with tempfile.TemporaryDirectory(prefix='nice-next-album-voice-') as directory:
        work = Path(directory)
        inputs = compile_current(work, args.sdk)
        for current in (False, True):
            run_profile(work / ('3220' if current else '3180'), inputs, current)
