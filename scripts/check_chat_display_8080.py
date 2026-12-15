"""Current chat display consumers on retained SDK/platform dependencies; no APK or ART claim.
Each profile runs production time/bubble/text renderers in separate JVMs with explicit host doubles.
8080 uses explicit pending capabilities so this check cannot accidentally publish the runtime manifest.
"""
import argparse
import json
from pathlib import Path
import subprocess
from bubble_runtime_fixtures import build

ROOT = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--sdk-classes', type=Path, required=True)
p.add_argument('--message-fixtures', type=Path, required=True)
p.add_argument('--work', type=Path, required=True)
p.add_argument('--profiles', type=int, nargs='+', default=[8078, 8080], choices=[8078, 8080])
p.add_argument('--suites', nargs='+', default=['time','text','bubble'], choices=['time','text','bubble'])
p.add_argument('--manifest', action='store_true', help='Use current production requirements and runtime manifest')
a = p.parse_args()
meta = json.loads((a.sdk_classes / 'validation.json').read_text())
assert meta['result'] == 'PASS' and meta['compiler_result']['returncode'] == 0
baseline = Path(meta['classes_dir'])
deps = [Path(s) for s in meta['dependencies']]
work = a.work.resolve()
work.mkdir(parents=True, exist_ok=False)
current = work / 'current'
current.mkdir()
cp = ':'.join(map(str, [current, baseline, *deps]))
java = list((ROOT / 'core/src/main/java').rglob('*.java'))
java += [ROOT / 'runtime/src/main/java/com/nice/mm/runtime/SharedChatBindings.java',
         ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/chat/ChatBindingContract.java',
         ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java']
subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(current), *map(str, java)], check=True)
kotlin = [ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/message/MessageTargets.kt']
for group in ('host/bubble', 'features/bubble', 'host/textcolor', 'features/textcolor', 'host/chattime', 'features/chattime'):
    kotlin += list((ROOT / 'runtime/src/main/java/com/nice/mm/runtime' / group).glob('*.kt'))
kotlin += [ROOT / 'runtime/src/main/java/com/nice/mm/runtime/config/BubbleMediaValidation.kt']
libs = ':'.join(map(str, Path('/tmp/pl-kotlin-libs').glob('*.jar')))
subprocess.run(['java', '-Xmx512m', '-cp', libs, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-Xfriend-paths=' + str(baseline),
                '-classpath', cp, '-d', str(current), *map(str, kotlin)], check=True)

# Reuse only platform fixture source text; all changed production classes above are rebuilt first.
values = {str(s.relative_to(a.message_fixtures)): s.read_text() for s in a.message_fixtures.rglob('*.java')
          if not (str(s.relative_to(a.message_fixtures)).startswith('com/nice/mm/runtime/') and s.name.endswith('Checks.java'))}
for s in (ROOT / 'scripts/fixtures/textcolor/platform').rglob('*.java'):
    values[str(s.relative_to(ROOT / 'scripts/fixtures/textcolor/platform'))] = s.read_text()
text = values['android/widget/TextView.java']
text = text.replace('public int getCurrentTextColor(){return 0;}', 'public int getCurrentTextColor(){return colors.getDefaultColor();}')
text = text.replace('private android.content.res.ColorStateList colors;',
    'private android.content.res.ColorStateList colors=android.content.res.ColorStateList.valueOf(0xff123456);'
    'private android.content.res.ColorStateList links=android.content.res.ColorStateList.valueOf(0xff112244);'
    'public android.content.res.ColorStateList getLinkTextColors(){return links;}'
    'public void setLinkTextColor(int value){setLinkTextColor(android.content.res.ColorStateList.valueOf(value));}'
    'public void setLinkTextColor(android.content.res.ColorStateList value){links=value;paint.linkColor=value.getDefaultColor();}')
values['android/widget/TextView.java'] = text
values['android/view/View.java'] = values['android/view/View.java'].replace('public void setLongClickable(boolean value){}',
    'public void getLocationOnScreen(int[] xy){xy[0]=left;xy[1]=top;}public void setLongClickable(boolean value){}')
# bubble builder expects the historical intermediate layout, confined to this check's work tree.
for name, text in values.items():
    for folder in ('fixtures', 'textcolor/src'):
        out = work / folder / name
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(text)
bubble = build(work)

def modern(text):
    for old, new in [('vv5', 'qw5'), ('xl5', 'nm5'), ('com.tencent.mm.storage.e9', 'com.tencent.mm.storage.f9'),
                     ('"E0"', '"C0"'), ('"F0"', '"D0"'), ('com.tencent.mm.ui.gk', 'com.tencent.mm.ui.ok')]:
        text = text.replace(old, new)
    return text

def admission(text):
    # Reviewed pending feature requirements, deliberately local to this behavioral test.
    text = text.replace('registry.register(definition,', 'registry.register(pending(definition),')
    text = text.replace('registry.register(FeatureDefinitions.all().stream().filter(d->d.id().equals(id)).findFirst().orElseThrow(),',
        'registry.register(pending(FeatureDefinitions.all().stream().filter(d->d.id().equals(id)).findFirst().orElseThrow()),')
    text = text.replace('registry.apply(values,3180)', 'registry.apply(values,environment())').replace('registry.apply(values, 3180)', 'registry.apply(values, environment())')
    text = text.replace('registry.apply(run.values,3180)', 'registry.apply(run.values,environment())').replace('registry.apply(run.values, 3180)', 'registry.apply(run.values, environment())')
    text = text.replace('extra.apply(run.values,3180)', 'extra.apply(run.values,environment())')
    at = text.index('{', text.index('public final class')) + 1
    helper = '''
    static FeatureEnvironment environment() {return new FeatureEnvironment(com.nice.mm.core.host.HostProfile.V8080_3220,
        Set.of(com.nice.mm.core.host.HostCapability.DEX,com.nice.mm.core.host.HostCapability.CHAT_TIME_STYLE,
               com.nice.mm.core.host.HostCapability.MESSAGE_BUBBLE,com.nice.mm.core.host.HostCapability.MESSAGE_TEXT_COLOR));}
    static FeatureDefinition pending(FeatureDefinition d) {return d.withRequirements(FeatureRequirements.required("pending exact chat display contract",
        com.nice.mm.core.host.HostCapability.DEX, switch(d.id()) {
        case "chat_time_style" -> com.nice.mm.core.host.HostCapability.CHAT_TIME_STYLE;
        case "message_bubble" -> com.nice.mm.core.host.HostCapability.MESSAGE_BUBBLE;
        case "message_text_color" -> com.nice.mm.core.host.HostCapability.MESSAGE_TEXT_COLOR;
        default -> throw new AssertionError(d.id());}));}
    '''
    return text[:at] + helper + text[at:]

def manifest(text, version):
    # Keep definitions unchanged; the environment comes from the exact production manifest.
    for value in ('values','run.values'):
        text=text.replace('registry.apply('+value+',3180)', 'registry.apply('+value+',environment())')
        text=text.replace('registry.apply('+value+', 3180)', 'registry.apply('+value+', environment())')
    text=text.replace('extra.apply(run.values,3180)', 'extra.apply(run.values,environment())')
    at=text.index('{',text.index('public final class'))+1
    profile='V8080_3220' if version==8080 else 'V8078_3180'
    return text[:at]+f'\n static FeatureEnvironment environment(){{return com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(com.nice.mm.core.host.HostProfile.{profile});}}\n'+text[at:]

for version in a.profiles:
    for suite, driver, additions in [('time', ROOT / 'scripts/fixtures/message/SystemTimeStyleChecks.java', {}),
                                      ('text', ROOT / 'scripts/fixtures/textcolor/MessageTextColorChecks.java', {}),
                                      ('bubble', ROOT / 'scripts/fixtures/bubble/runtime/MessageBubbleChecks.java', bubble)]:
        if suite not in a.suites:
            continue
        folder = work / str(version) / suite
        platform, tests = folder / 'platform', folder / 'tests'
        platform.mkdir(parents=True)
        tests.mkdir()
        host = dict(values)
        host.update(additions)
        source = driver.read_text()
        if version == 8080:
            host.pop('com/tencent/mm/storage/f9.java', None)  # 8078 storage-table name collides with the new message class.
            host = {key.replace('vv5/', 'qw5/').replace('xl5/', 'nm5/').replace('/storage/e9.java', '/storage/f9.java').replace('/ui/gk.java', '/ui/ok.java'):
                    modern(value).replace('class e9 ', 'class f9 ').replace('class gk ', 'class ok ').replace(' gk()', ' ok()') for key, value in host.items()}
            host['qw5/c.java'] = 'package qw5; public class c {}'
            host['qm5/d.java'] = 'package qm5; public class d extends qw5.c {public xn5.a d;public d(){} public d(com.tencent.mm.storage.f9 m){d=new xn5.a();d.b=m;}}'
            host['xn5/a.java'] = 'package xn5; public class a {public com.tencent.mm.storage.f9 b;}'
            # Real getItem returns the native message; there is also a compiler bridge to Object.
            host['com/tencent/mm/ui/chatting/adapter/k.java'] = '''package com.tencent.mm.ui.chatting.adapter;
 public class k extends com.tencent.mm.view.recyclerview.WxRecyclerAdapter {public void C0(qw5.s0 h,int p){}
 public int nullAt=-1,throwAt=-1,getItemCalls;@Override public Object getItem(int p){getItemCalls++;if(p==nullAt)return null;if(p==throwAt)throw new IllegalStateException("fixture");return super.getItem(p);}}'''
            host['com/tencent/mm/view/recyclerview/WxRecyclerAdapter.java'] = 'package com.tencent.mm.view.recyclerview; public class WxRecyclerAdapter {public java.util.ArrayList<Object> data=new java.util.ArrayList<>();public void D0(qw5.s0 h,int p,java.util.List<Object> list){}public Object getItem(int p){return data.get(p);}}'
            host['com/nice/mm/runtime/BubbleItem.java'] = 'package com.nice.mm.runtime; public class BubbleItem extends qm5.d {public BubbleItem(com.tencent.mm.storage.f9 m){super(m);}}'
            source = modern(source).replace('new am5.d()', 'new qm5.d(row.message)')
            source = manifest(source,version) if a.manifest else admission(source).replace('extra.register(def,', 'extra.register(pending(def),')
            if suite == 'text':
                source = source.replace('check(row.text.getCurrentTextColor()==APPLIED,"cached null getter uses data fallback");',
                    'check(row.text.getCurrentTextColor()==ORIGINAL,"missing exact native item restores owned style");')
                source = source.replace('check(row.text.getCurrentTextColor()==APPLIED,"cached failing getter uses data fallback");',
                    'check(row.text.getCurrentTextColor()==ORIGINAL,"failed exact native item restores owned style");'
                    'check(run.errors.size()==1,"native getter failure reported once");run.errors.clear();'
                    'row.adapter.throwAt=-1;run.bind(row);check(row.text.getCurrentTextColor()==APPLIED,"next native bind recovers");')
        elif a.manifest:
            source = manifest(source,version)
        paths = []
        for name, text in host.items():
            out = folder / 'src' / name
            out.parent.mkdir(parents=True, exist_ok=True)
            out.write_text(text)
            paths.append(out)
        testcp = ':'.join(map(str, [tests, current, platform, a.message_fixtures.parent, baseline, Path('/tmp/join-json-20240303.jar'), *deps]))
        subprocess.run(['javac', '--release', '17', '-cp', testcp, '-d', str(platform), *map(str, paths)], check=True)
        generated = folder / driver.name
        generated.write_text(source)
        drivers = [ROOT / 'runtime/src/test/java/com/nice/mm/runtime/PaymentInstallationBudgetChecks.java',
                   ROOT / 'runtime/src/test/java/com/nice/mm/runtime/TransferInstallationBudgetChecks.java', generated]
        subprocess.run(['javac', '--release', '17', '-cp', testcp, '-d', str(tests), *map(str, drivers)], check=True)
        subprocess.run(['java', '-ea', '-Dnice.install.files=' + str(folder / 'files'), '-Dnice.profile.files=' + str(folder / 'profiles'),
                        '-cp', testcp, 'com.nice.mm.runtime.' + driver.stem], check=True, timeout=120)
        print(f'PASS {version} {suite}: current production chat display; explicit platform/native doubles', flush=True)
