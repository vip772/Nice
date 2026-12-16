"""Targeted message-menu-grid checks; no Gradle/APK or device operation.

core: real schema/codec/FeatureRegistry/ResourceScope and declaration budgets.
geometry: compile the actual standalone Kotlin geometry, without Android doubles.
sharing: real SharedForwardTargets/SharedChatBindings with explicit host/native doubles.
runtime: actual targets and four interceptors with Android and 3180/3220 doubles.
static: routes, Nice components, API102 boundary and hot configuration wiring.
The runtime fixture does not model Android drawing or real PopupWindow behavior;
this entry point does not label JVM results as native device acceptance.
"""
from pathlib import Path
import argparse
from datetime import datetime, timezone
import json
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
CORE = ROOT / 'core/src/main/java'
RUNTIME = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
FIXTURES = ROOT / 'scripts/fixtures/menugrid'

SHARING_DOUBLES = {
    'android/view/View.java': 'package android.view; public class View {}',
    'android/view/MenuItem.java': 'package android.view; public interface MenuItem {}',
    'android/view/ContextMenu.java': 'package android.view; public interface ContextMenu { interface ContextMenuInfo {} }',
    'kj5/i4.java': 'package kj5; public final class i4 {}',
    'ak5/h4.java': 'package ak5; public final class h4 {}',
    'com/tencent/mm/ui/chatting/viewitems/o0.java': '''package com.tencent.mm.ui.chatting.viewitems;
public class o0 {
    public void a(kj5.i4 menu, android.view.View anchor, android.view.ContextMenu.ContextMenuInfo info) {}
    public void a(ak5.h4 menu, android.view.View anchor, android.view.ContextMenu.ContextMenuInfo info) {}
}''',
    'com/tencent/mm/ui/chatting/viewitems/r0.java': '''package com.tencent.mm.ui.chatting.viewitems;
public class r0 { public void onMMMenuItemSelected(android.view.MenuItem item, int position) {} }''',
    'com/tencent/mm/ui/transmit/MsgRetransmitUI.java': '''package com.tencent.mm.ui.transmit;
public class MsgRetransmitUI { public void i7(String token) {} }''',
}


def kotlin_environment(directory):
    def newest(pattern):
        return max(directory.glob(pattern),
                   key=lambda p: tuple(map(int, re.findall(r'\d+', p.name))), default=None)
    compiler = newest('kotlin-compiler-embeddable-*.jar')
    if compiler is None:
        raise AssertionError('Kotlin compiler is missing; pass --kotlin-libs')
    version = compiler.name.removeprefix('kotlin-compiler-embeddable-').removesuffix('.jar')
    stdlib = [directory / f'kotlin-stdlib-{version}.jar']
    if not stdlib[0].is_file():
        raise AssertionError(f'Matching Kotlin stdlib {version} is missing; do not mix old stdlib jars')
    jars = [compiler, *stdlib]
    for prefix in ('kotlin-daemon-embeddable', 'kotlin-script-runtime'):
        path = directory / f'{prefix}-{version}.jar'
        if path.is_file(): jars.append(path)
    for pattern in ('kotlin-reflect-*.jar', 'kotlinx-coroutines-core-jvm-*.jar', 'annotations-*.jar'):
        dependency = newest(pattern)
        if dependency is not None: jars.append(dependency)
    return jars, stdlib


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--suite', choices=('all', 'core', 'geometry', 'sharing', 'runtime', 'static'), default='all')
    parser.add_argument('--work', type=Path, help='Keep compilation output in this directory')
    parser.add_argument('--report-dir', type=Path, help='Write actual commands, exit codes and output here')
    parser.add_argument('--kotlin-libs', type=Path, default=Path('/tmp/pl-kotlin-libs'))
    parser.add_argument('--candidate', action='store_true', help='Test only the isolated menu capability before publishing')
    args = parser.parse_args()
    reports = []
    if args.report_dir:
        args.report_dir.mkdir(parents=True, exist_ok=True)

    def command(arguments, label):
        print('RUN ' + label, flush=True)
        completed = subprocess.run(list(map(str, arguments)), cwd=ROOT, text=True, stdout=subprocess.PIPE,
                                   stderr=subprocess.STDOUT, timeout=180)
        print(completed.stdout, end='' if completed.stdout.endswith('\n') else '\n', flush=True)
        reports.append({'label': label, 'command': list(map(str, arguments)), 'exit_code': completed.returncode,
                        'finished_at_utc': datetime.now(timezone.utc).isoformat(), 'output': completed.stdout})
        if args.report_dir:
            (args.report_dir / (label + '.log')).write_text(completed.stdout)
            (args.report_dir / 'results.json').write_text(json.dumps(reports, ensure_ascii=False, indent=2) + '\n')
        completed.check_returncode()

    def run(work):
        selected = ('core', 'geometry', 'sharing', 'runtime', 'static') if args.suite == 'all' else (args.suite,)
        if 'core' in selected:
            out = work / 'core'; out.mkdir(parents=True, exist_ok=True)
            sources = sorted(CORE.rglob('*.java')) + [
                ROOT / 'core/src/test/java/com/nice/mm/core/MessageMenuGridSettingChecks.java',
                ROOT / 'core/src/test/java/com/nice/mm/core/GroupRealNameTailSettingChecks.java',
                ROOT / 'core/src/test/java/com/nice/mm/core/UiFoundationChecks.java']
            command(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', out, *sources], 'core-compile')
            command(['java', '-cp', out, 'com.nice.mm.core.MessageMenuGridSettingChecks'], 'core-behavior')
            command(['java', '-cp', out, 'com.nice.mm.core.UiFoundationChecks'], 'core-ui-catalog')
        if 'geometry' in selected:
            geometry = RUNTIME / 'host/menugrid/MessageMenuGridGeometry.kt'
            if not geometry.is_file():
                raise AssertionError('Missing standalone production host/menugrid/MessageMenuGridGeometry.kt; do not substitute a copied test implementation')
            out = work / 'geometry'; out.mkdir(parents=True, exist_ok=True)
            jars, stdlib = kotlin_environment(args.kotlin_libs)
            command(['java', '-Xmx256m', '-cp', ':'.join(map(str, jars)),
                     'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
                     '-classpath', ':'.join(map(str, stdlib)), '-d', out, geometry,
                     FIXTURES / 'MenuGridGeometryChecks.kt'], 'geometry-compile')
            command(['java', '-cp', ':'.join(map(str, [out, *stdlib])),
                     'com.nice.mm.runtime.host.menugrid.MenuGridGeometryChecksKt'], 'geometry-behavior')
        if 'sharing' in selected:
            out = work / 'sharing'; out.mkdir(parents=True, exist_ok=True)
            doubles = []
            for name, text in SHARING_DOUBLES.items():
                path = work / 'sharing-src' / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(text + '\n'); doubles.append(path)
            sources = sorted(CORE.rglob('*.java')) + [RUNTIME / 'SharedChatBindings.java',
                RUNTIME / 'SharedForwardTargets.java', FIXTURES / 'MenuGridSharingChecks.java', *doubles]
            # Production Subscription.close() intentionally exposes Exception for retryable native unhook.
            command(['javac', '--release', '17', '-Xlint:all,-try', '-Werror', '-d', out, *sources], 'sharing-compile')
            command(['java', '-cp', out, 'com.nice.mm.runtime.MenuGridSharingChecks'], 'sharing-behavior')
        if 'runtime' in selected:
            from fixtures.menugrid.runtime_doubles import SOURCES as runtime_doubles
            jars, stdlib = kotlin_environment(args.kotlin_libs)
            production = sorted((RUNTIME / 'host/menugrid').glob('*.kt'))
            production.append(RUNTIME / 'features/menugrid/MessageMenuGridFeature.kt')
            for build in ('3180', '3220'):
                # Isolated classpaths: an 8080 test cannot succeed by resolving the old class.
                folder = work / build
                declarations = folder / 'java'; declarations.mkdir(parents=True, exist_ok=True)
                out = folder / 'kotlin'; out.mkdir(parents=True, exist_ok=True)
                sources = sorted(CORE.rglob('*.java')) + [RUNTIME / 'host/versions/HostCapabilityManifest.java']
                replacements = [('eu5.Binding', 'ak5.s4'), ('.t.bind(', '.t.a('),
                                ('kj5', 'ak5'), ('i4', 'h4'), ('f5', 'e5'), ('eu5', 'zu5'),
                                ('V8078_3180', 'V8080_3220'),
                                ('0x7f0a48cf', '0x7f0a4811'), ('0x7f0a48d2', '0x7f0a4814'),
                                ('0x7f0a48d1', '0x7f0a4813'), ('Android/3180', 'Android/3220')]
                def adapt(text):
                    if build == '3220':
                        for old, new in replacements:
                            text = text.replace(old, new)
                    return text
                for name, text in runtime_doubles.items():
                    if build == '3220' and name == 'eu5/Binding.java':
                        name = 'ak5/s4.java'
                        text = 'package ak5; public interface s4 {void a(android.view.View v,int i,android.view.MenuItem m);}'
                    if build == '3220' and name == 'eu5/s0.java':
                        text = text.replace('public Binding t;', 'public ak5.s4 t;')
                    path = folder / 'src' / adapt(name)
                    path.parent.mkdir(parents=True, exist_ok=True)
                    path.write_text(adapt(text)); sources.append(path)
                driver = folder / 'MenuGridRuntimeChecks.kt'
                driver.write_text(adapt((FIXTURES / driver.name).read_text()))
                command(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', declarations, *sources], 'runtime-declarations-' + build)
                command(['java', '-Xmx256m', '-cp', ':'.join(map(str, jars)),
                         'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
                         '-classpath', ':'.join(map(str, [declarations, *stdlib])), '-d', out, *production,
                         driver], 'runtime-compile-' + build)
                command(['java', '-Dnice.grid.candidate=' + str(args.candidate and build == '3220').lower(),
                         '-cp', ':'.join(map(str, [out, declarations, *stdlib])),
                         'com.nice.mm.runtime.host.menugrid.MenuGridRuntimeChecksKt'], 'runtime-behavior-' + build)
        if 'static' in selected:
            static_checks()
            reports.append({'label': 'static', 'exit_code': 0, 'finished_at_utc': datetime.now(timezone.utc).isoformat(),
                            'output': 'PASS source routes, Nice components, hot configuration and managed hook boundaries'})
            if args.report_dir:
                (args.report_dir / 'results.json').write_text(json.dumps(reports, ensure_ascii=False, indent=2) + '\n')
        print('PASS selected message-menu-grid checks; actual core/geometry/sharing/runtime with explicit boundary doubles, no real PopupWindow layout, ART, R8 or long-run device acceptance', flush=True)

    if args.work:
        args.work.mkdir(parents=True, exist_ok=True)
        run(args.work)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-message-menu-grid-') as directory:
            run(Path(directory))


def static_checks():
    ui = ROOT / 'app/src/main/java/com/nice/mm/ui'
    page = (ui / 'MessageMenuGridPage.kt').read_text()
    assert 'FeatureSwitchCard' in page and page.count('PaymentChoiceRow') >= 2, 'Use outlined activation card and existing Nice choice rows'
    inline = page.split('if (enabled) {', 1)[1]
    assert inline.count('PaymentChoiceRow(') == 2 and 'navigate(' not in inline, 'Show both dropdowns directly on the enabled feature page'
    assert 'MessageMenuSettingRow' not in page, 'Do not reopen separate parameter pages from the feature page'
    for title, key, minimum, choices, labels in (
            ('横向图标数量', 'COLUMNS', 5, 'messageMenuColumnChoices', '"5个", "6个", "7个", "8个"'),
            ('竖向最多排数', 'MAX_ROWS', 3, 'messageMenuRowChoices', '"3排", "4排", "5排"')):
        assert f'private val {choices} = listOf({labels})' in page, 'Retain the exact source choice ranges and order'
        assert f'PaymentChoiceRow("{title}", model.value(S.{key}) - {minimum}, {choices}, !model.busy)' in inline, 'Map the current value to the Nice dropdown and disable it while busy'
        assert f'model.update(S.{key}, it + {minimum})' in inline, 'Save dropdown selections immediately through SettingsModel'
    assert 'MessageMenuGridNavigation.COLUMNS ->' in page and 'MessageMenuGridNavigation.ROWS ->' in page, 'Keep the existing parameter routes compatible'
    assert 'MaterialTheme' in page and 'verticalScroll' not in page and 'LazyColumn' not in page, 'Keep the shared Nice Page scroll owner'
    assert 'MessageMenuGridSettings' in (ui / 'FeatureScreens.kt').read_text(), 'Real chat-category and page route required'
    assert 'MessageMenuGridNavigation.parent(featureRoute)' in (ui / 'NiceApp.kt').read_text() and 'S.ROUTE -> Categories.CHAT.route' in page, 'Back navigation must return from choices to the feature, then to chat category'
    assert 'MessageMenuGridSettings.ID' in (RUNTIME / 'RuntimeFeatures.java').read_text(), 'Bind the real runtime installer'
    registry = (CORE / 'com/nice/mm/core/feature/FeatureRegistry.java').read_text()
    assert 'MessageMenuGridSettings.ID' in registry, 'Numeric options should preserve the source owner generation'
    host = (RUNTIME / 'HostRuntime.java').read_text()
    activation = host.index('features.apply(configuration, environment);')
    update = host.index('MessageMenuGridRuntime.configure(configuration);')
    assert activation < update < host.index('paymentEpoch = nextPaymentEpoch;'), 'Apply next-menu configuration after activation'
    sources = list((RUNTIME / 'host/menugrid').glob('*.kt')) + list((RUNTIME / 'features/menugrid').glob('*'))
    assert sources, 'Production feature implementation is missing'
    for source in sources:
        if source.suffix not in ('.kt', '.java'):
            continue
        text = source.read_text()
        for forbidden in ('de.robv.android.xposed', 'HookRegistry', 'Hchat', 'hchat.', 'getSharedPreferences(', 'Thread.sleep(', 'newSingleThreadExecutor'):
            assert forbidden not in text, (source, forbidden)
    runtime = (RUNTIME / 'host/menugrid/MessageMenuGridRuntime.kt').read_text()
    assert 'context.modify' in runtime and 'context.own' in runtime, 'Native hooks and close owner must use FeatureContext'
    assert '0x7f0a48cf' in runtime and '0x7f0a48d2' in runtime and '0x7f0a48d1' in runtime, 'Retain the three source native row IDs'
    assert all(row in runtime for row in ('0x7f0a4811', '0x7f0a4814', '0x7f0a4813')), 'Check the three 3220 native rows'
    print('PASS source routes, Nice components, hot configuration and managed hook boundaries', flush=True)


if __name__ == '__main__':
    main()
