def run(work):
    sdk = cached_sdk
    sdk.mkdir(exist_ok=True)
    cp = ':'.join(map(str, [sdk, *deps]))
    paths = []
    for name, text in fixtures.items():
        target = work / 'fixtures' / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text)
        paths.append(target)
    paths += [root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in ['PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java']]
    for folder in ['balance', 'message', 'forward', 'chatutilities']:
        paths += list((root / 'scripts/fixtures' / folder).glob('*.java'))
    paths += list((root / 'scripts/fixtures/forward/im').glob('*.java'))
    cp = str(work) + ':' + cp
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), *map(str, paths)], check=True)
    alias = work / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    runtime_cp = f'{xml}:/tmp/join-json-20240303.jar:{cp}'
    for suite in ('ChatUtilityRuntimeChecks', 'ChatLogRepairChecks'):
        subprocess.run(['java', '-Dnice.install.source=' + str(ns['source']), '-Dnice.install.files=' + str(work / 'host-files'), '-cp', runtime_cp, 'com.nice.mm.runtime.' + suite], check=True, timeout=100)
    print('PASS chat utility production installers and resource lifecycle; Android/native bodies are explicit fixtures')
