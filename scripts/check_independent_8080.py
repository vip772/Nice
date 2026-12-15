"""Compile changed production contracts and exercise real registry/services with native doubles."""
from pathlib import Path
import argparse
import importlib.util
import json
import os
import subprocess

ROOT = Path(__file__).resolve().parents[1]


def run(command, cwd):
    subprocess.run(list(map(str, command)), check=True, cwd=cwd)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True, help='Previous SDK output; only unchanged dependencies are reused')
    parser.add_argument('--work', type=Path, required=True)
    args = parser.parse_args()
    args.work.mkdir(parents=True, exist_ok=False)
    receipt = json.loads((args.sdk / 'validation.json').read_text())
    deps = [Path(p) for p in receipt['dependencies']]
    sdk = Path(receipt['classes_dir'])
    compiler_cp = os.pathsep.join(str(p) for p in deps if p.suffix == '.jar')
    compiler = ['java', '-Xmx512m', '-cp', compiler_cp, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                '-no-stdlib', '-no-reflect', '-jvm-target', '17']
    host = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
    changed = [host / 'features/restrictions/RemoveRestrictionsFeature.kt',
               host / 'host/restrictions/RemoveRestrictionsContract.kt',
               *sorted((host / 'host/nicknamewidth').glob('*.kt'))]
    production = args.work / 'production'; production.mkdir()
    cp = os.pathsep.join(map(str, [production, sdk, *deps]))
    core = sorted((ROOT / 'core/src/main/java').rglob('*.java'))
    shared = host / 'SharedChatNameBindings.java'
    manifest = host / 'host/versions/HostCapabilityManifest.java'
    run(['javac', '--release', '17', '-cp', cp, '-d', production, *core, shared, manifest], args.work)
    run([*compiler, '-classpath', cp, '-d', production, *changed], args.work)
    print('PASS changed production Kotlin + current core/shared-name/manifest SDK/API102 compilation; previous SDK used for unchanged dependencies', flush=True)
    here = ROOT / 'scripts/fixtures/real_name_tail/installation'
    spec = importlib.util.spec_from_file_location('native_boundaries', here / 'fixture_sources.py')
    boundaries = importlib.util.module_from_spec(spec); spec.loader.exec_module(boundaries)
    for profile in ('8078', '8080'):
        work = args.work / profile; work.mkdir()
        output = work / 'classes'; output.mkdir()
        generated = work / 'fixtures'; generated.mkdir()
        sources = boundaries.sources(ROOT)
        sources['AndroidApp.kt'] = sources['AndroidApp.kt'].replace('var isDestroyed=false;', 'var intent=android.content.Intent();var isDestroyed=false;')
        sources['android/content/Intent.java'] = '''package android.content;public class Intent {
 private final java.util.Map<String,Object> values=new java.util.HashMap<>();
 public Intent putExtra(String k,int v){values.put(k,v);return this;}public Intent putExtra(String k,long v){values.put(k,v);return this;}
 public Intent putExtra(String k,boolean v){values.put(k,v);return this;}public Intent putExtra(String k,String v){values.put(k,v);return this;}
 public int getIntExtra(String k,int d){return values.get(k) instanceof Integer v?v:d;}
 public boolean getBooleanExtra(String k,boolean d){return values.get(k) instanceof Boolean v?v:d;}
 public boolean hasExtra(String k){return values.containsKey(k);}public void removeExtra(String k){values.remove(k);}
}'''
        sources['android/content/DialogInterface.java'] = 'package android.content;public interface DialogInterface {interface OnClickListener {void onClick(DialogInterface d,int which);}}'
        sources['wk5/d.java'] = 'package wk5;public class d {public String room="room@chatroom";public String x(){return room;}}'
        sources['com/tencent/mm/storage/f9.java'] = 'package com.tencent.mm.storage;public class f9 {}'
        sources['com/tencent/mm/ui/chatting/viewitems/b0.java'] = '''package com.tencent.mm.ui.chatting.viewitems;public class b0 {
 public void p(h0 h,gk5.d c,com.tencent.mm.storage.e9 m,String s){}public void p(h0 h,wk5.d c,com.tencent.mm.storage.f9 m,String s){}
}'''
        for owner in ('cn', 'nn'):
            sources[f'com/tencent/mm/ui/chatting/component/{owner}.java'] = f'package com.tencent.mm.ui.chatting.component;public class {owner} {{public void u0(int status){{}}}}'
        sources['com/tencent/mm/ui/transmit/SelectConversationUI.java'] = 'package com.tencent.mm.ui.transmit;public class SelectConversationUI extends android.app.Activity {public boolean s8(boolean b){return true;}public boolean M8(boolean b){return true;}}'
        sources['com/tencent/mm/ui/mvvm/MvvmContactListUI.java'] = 'package com.tencent.mm.ui.mvvm;public class MvvmContactListUI extends android.app.Activity {public void onCreate(android.os.Bundle b){}}'
        sources['com/tencent/mm/sdk/event/IEvent.java'] = 'package com.tencent.mm.sdk.event;public class IEvent {public boolean e(){return true;}}'
        sources['com/tencent/mm/plugin/msgquote/model/MsgQuoteItem.java'] = 'package com.tencent.mm.plugin.msgquote.model;public class MsgQuoteItem {}'
        for prefix, chat, message in [('nq', 'gk5.d', 'e9'), ('sq', 'wk5.d', 'f9')]:
            sources[f'com/tencent/mm/ui/chatting/viewitems/{prefix}.java'] = f'package com.tencent.mm.ui.chatting.viewitems;public class {prefix} {{public static boolean g({chat} c,com.tencent.mm.storage.{message} m,com.tencent.mm.plugin.msgquote.model.MsgQuoteItem q){{return true;}}}}'
        for package, result, config, config_method, config_result in [('ao5','fm.g10','sr5.d5','F7','of5.a'), ('ro5','im.b10','ls5.h5','J7','eg5.a')]:
            sources[f'{package}/o.java'] = f'package {package};public class o {{private final android.content.Intent intent=new android.content.Intent();public android.content.Intent getIntent(){{return intent;}}}}'
            rp, rn = result.split('.')
            sources[f'{rp}/{rn}.java'] = f'package {rp};public class {rn} {{public boolean a=true,b=true,c=true;public String d="keep";}}'
            rp, rn = config_result.split('.')
            sources[f'{rp}/{rn}.java'] = f'package {rp};public class {rn} {{}}'
            rp, rn = config.split('.')
            sources[f'{rp}/{rn}.java'] = f'package {rp};public class {rn} extends {package}.o {{public {config_result} {config_method}(){{return new {config_result}();}}}}'
        event_result = 'fm.g10' if profile == '8078' else 'im.b10'
        sources['com/tencent/mm/autogen/events/VoipCheckIsDeviceUsingEvent.java'] = f'package com.tencent.mm.autogen.events;public class VoipCheckIsDeviceUsingEvent extends com.tencent.mm.sdk.event.IEvent {{public final {event_result} g=new {event_result}();}}'
        occupied = '''public static boolean C(android.content.Context c){return true;}public static boolean D(android.content.Context c,android.content.DialogInterface.OnClickListener l){return true;}
 public static boolean e(android.content.Context c){return true;}public static boolean f(android.content.Context c,android.content.DialogInterface.OnClickListener l){return true;}
 public static boolean h(android.content.Context c,boolean b,android.content.DialogInterface.OnClickListener l){return true;}public static boolean i(android.content.Context c,boolean b,android.os.Bundle v){return true;}
 public static boolean v(android.content.Context c){return true;}public static boolean w(android.content.Context c,android.content.DialogInterface.OnClickListener l){return true;}public static boolean H(){return true;}'''
        for package in ('pq', 'sq'):
            sources[f'{package}/b.java'] = f'package {package};public class b {{{occupied}}}'
        paths = []
        for name, text in sources.items():
            path = generated / name; path.parent.mkdir(parents=True, exist_ok=True); path.write_text(text); paths.append(path)
        java = [p for p in paths if p.suffix == '.java'] + sorted((here / 'android/os').glob('*.java'))
        kotlin = [p for p in paths if p.suffix == '.kt']
        run_cp = os.pathsep.join(map(str, [output, production, sdk, *deps]))
        run([*compiler, '-classpath', run_cp, '-d', output, *kotlin, *java], work)
        run(['javac', '--release', '17', '-cp', run_cp, '-d', output, *java,
             here / 'Api102Driver.java', here / 'RealTailInstallationHarness.java'], work)
        run([*compiler, '-classpath', run_cp, '-d', output, *changed], work)
        test = ROOT / 'scripts/fixtures/independent8080/IndependentContractChecks.java'
        run(['javac', '--release', '17', '-cp', run_cp, '-d', output, test], work)
        run(['java', '-cp', run_cp, 'com.nice.mm.runtime.IndependentContractChecks', profile], work)


if __name__ == '__main__':
    main()
