"""Reuse exact current SDK; exercise five real AddMsg consumers, no K2/Gradle/APK/device."""
from pathlib import Path
import argparse
import ast
import hashlib
import json
import subprocess
import sys
import uuid

sys.dont_write_bytecode = True
ROOT = Path(__file__).resolve().parents[1]


def hashes(paths):
    return {str(p): hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(set(paths))}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True)
    parser.add_argument('--sdk-inputs', type=Path, required=True)
    parser.add_argument('--work', type=Path, required=True)
    args = parser.parse_args()
    run = args.work / ('consumers-' + uuid.uuid4().hex[:10])
    run.mkdir(parents=True)
    source = ROOT / 'scripts/check_media_features.py'
    nodes = []
    for node in ast.parse(source.read_text()).body:
        if isinstance(node, ast.FunctionDef) and node.name == 'run':
            break
        nodes.append(node)
    namespace = {'__file__': str(source)}
    exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
    from custom_notification_fixtures import build
    from check_custom_notification import production_inputs, validation_inputs
    production = production_inputs()
    current = {p.relative_to(ROOT).as_posix(): hashlib.sha256(p.read_bytes()).hexdigest() for p in production}
    sdk_inputs = json.loads(args.sdk_inputs.read_text())
    recorded = {k: v for k, v in sdk_inputs.items() if k.startswith(('core/src/main/java/', 'runtime/src/main/java/', 'script-engine/src/main/java/')) and k.endswith(('.java', '.kt'))}
    if recorded != current:
        changes = sorted(k for k in recorded.keys() | current.keys() if recorded.get(k) != current.get(k))
        (run / 'sdk-mismatch.json').write_text(json.dumps(changes, indent=2) + '\n')
        raise AssertionError('Exact current production SDK required: ' + ', '.join(changes))
    fixtures = build(namespace['fixtures'])
    # Keep the real consumers, supplying their Android/host ABI only. No Nice runtime is substituted.
    fixtures['pc5/k4.java'] = fixtures['pc5/k4.java'].replace('public int m,o;', 'public int g,m,o;public long r;')
    fixtures['im/c8.java'] = fixtures['im/c8.java'].replace('public String field_talker=', 'public String field_imgPath="";public String field_talker=')
    # Notification's narrow message and avatar resolver declarations replace these ABI members.
    # Restore the existing recall/transfer boundaries without substituting a production consumer.
    fixtures['com/tencent/mm/storage/e9.java'] = fixtures['com/tencent/mm/storage/e9.java'].replace(
        'extends im.c8{', 'extends im.c8{public boolean q;public String field_reserved;')
    resolver = fixtures['android/content/ContentResolver.java']
    attachment_methods = resolver[resolver.index('public static int opens;'):resolver.index('public android.os.Bundle call(')]
    fixtures['android/content/ContentResolver.java'] = namespace['fixtures']['android/content/ContentResolver.java'].replace(
        'public class ContentResolver {', 'public class ContentResolver {' + attachment_methods)
    # Transfer feedback resolves attachment metadata even for an ordinary non-payment message.
    fixtures['com/tencent/mm/pluginsdk/model/app/k0.java'] = fixtures['com/tencent/mm/pluginsdk/model/app/k0.java'].replace(
        'public final class k0 {', '''public final class k0 {
        public static String s(long id,String talker,String xml,String path){throw new AssertionError("No attachment initialization in ordinary-message checks");}
        public static String k(){throw new AssertionError("No attachment preparation in ordinary-message checks");}
        public static String f(String a,String b,String c){throw new AssertionError("No attachment copy in ordinary-message checks");}
        public static int D(com.tencent.mm.opensdk.modelmsg.WXMediaMessage m,String a,String b,String c,int d,String e){throw new AssertionError("No attachment send in ordinary-message checks");}''')
    directory = fixtures['com/nice/mm/runtime/host/HostDirectory.java']
    write_identity = 'public Object writeDatabaseIdentity(){com.nice.mm.runtime.NotificationActionFixture.boundary("write-identity");return current;}'
    assert directory.count(write_identity) == 1, 'Current notification write-identity ABI required'
    fixtures['com/nice/mm/runtime/host/HostDirectory.java'] = directory.replace(write_identity,
        'private final com.tencent.wcdb.compat.SQLiteDatabase writes=new com.tencent.wcdb.compat.SQLiteDatabase();public Object writeDatabaseIdentity(){com.nice.mm.runtime.NotificationActionFixture.boundary("write-identity");return writes;}public java.util.List<String> groups(){return java.util.List.of();}public java.util.List<String> members(String id){return java.util.List.of();}public String groupForRow(String id){return "room@chatroom";}')
    fixtures['android/app/Activity.java'] = fixtures['android/app/Activity.java'].replace('public boolean finishing,', 'public void onResume(){}public boolean finishing,')
    fixtures['android/os/Handler.java'] = fixtures['android/os/Handler.java'].replace('public Handler(){}', 'public interface Callback{boolean handleMessage(Message m);}private Callback callback;public Handler(Looper l,Callback c){callback=c;}public void dispatch(Message m){if(callback!=null)callback.handleMessage(m);}public Handler(){}')
    fixtures['android/os/Bundle.java'] = fixtures['android/os/Bundle.java'].replace('public Bundle(){}', 'public void putBinder(String k,IBinder v){values.put(k,v);}public IBinder getBinder(String k){return (IBinder)values.get(k);}public void putParcelableArrayList(String k,java.util.ArrayList<? extends Parcelable> v){values.put(k,v);}public Bundle(){}')
    for name in ('IBinder', 'Binder', 'Messenger', 'Message', 'RemoteException'):
        fixtures['android/os/' + name + '.java'] = namespace['fixtures']['android/os/' + name + '.java']
    fixtures['android/content/ServiceConnection.java'] = namespace['fixtures']['android/content/ServiceConnection.java']
    fixtures['android/content/ComponentName.java'] = (ROOT / 'scripts/fixtures/plugin/android/content/ComponentName.java').read_text()
    generated = []
    for name, text in fixtures.items():
        p = run / 'src' / name
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text)
        generated.append(p)
    root = ROOT / 'scripts/fixtures/custom-notification'
    sources = [root / name for name in ('NotificationJvmBridge.java', 'NotificationActionFixture.java', 'CustomNotificationActionChecks.java', 'CustomNotificationNativeChecks.java', 'CustomNotificationChecks.java', 'NotificationMessageConsumersChecks.java')]
    sources += [ROOT / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in ('PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java')]
    sources.append(ROOT / 'scripts/fixtures/balance/CustomBalanceRuntimeChecks.java')
    dependencies = namespace['deps']
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    output = run / 'classes'
    output.mkdir()
    json_jar = Path('/tmp/join-json-20240303.jar')
    # The executable JSON implementation must precede android.jar's declaration-only stubs.
    cp = ':'.join(map(str, [output, json_jar, args.sdk, *dependencies, xml]))
    inputs = [*production, *validation_inputs(), *sources, *generated, *dependencies, xml, json_jar, args.sdk_inputs, *args.sdk.rglob('*.class')]
    before = hashes(inputs)
    (run / 'inputs-before.json').write_text(json.dumps(before, indent=2) + '\n')
    commands = []
    failure = None
    try:
        for label, command in [('compile', ['javac', '--release', '17', '-cp', cp, '-d', str(output), *map(str, [*generated, *sources])]),
                               ('behavior', ['java', '-ea', '-Dnice.install.source=' + str(Path(__file__)), '-Dnice.install.files=' + str(run / 'files'), '-cp', cp, 'com.nice.mm.runtime.NotificationMessageConsumersChecks'])]:
            log = run / (label + '.log')
            receipt = {'command': command, 'exitCode': None, 'log': str(log)}
            commands.append(receipt)
            (run / 'commands.json').write_text(json.dumps(commands, indent=2) + '\n')
            with log.open('w') as stream:
                result = subprocess.run(command, stdout=stream, stderr=subprocess.STDOUT, timeout=120)
            receipt['exitCode'] = result.returncode
            (run / 'commands.json').write_text(json.dumps(commands, indent=2) + '\n')
            print(log.read_text()[-14000:], end='', flush=True)
            if result.returncode:
                raise RuntimeError(label + ' failed; evidence: ' + str(run))
    except BaseException as error:
        failure = error
    finally:
        after = hashes(inputs)
        (run / 'inputs-after.json').write_text(json.dumps(after, indent=2) + '\n')
        drift = sorted(k for k in before.keys() | after.keys() if before.get(k) != after.get(k))
        result = {'status': 'FAIL' if failure or drift else 'PASS', 'commands': commands, 'drift': drift, 'inputCount': len(before),
                  'scope': 'Actual real notification, transfer, script-plugin and auto-cache roots plus four actual redpacket Hook installers; same RuntimeServices/SharedPaymentMessages. Ordinary incoming text and idle external script selection only. Explicit Android/host method/DB/OS doubles, no native payment/media/plugin effects or ART/performance claim.'}
        if failure:
            result['failure'] = {'type': type(failure).__name__, 'detail': str(failure)}
        (run / 'result.json').write_text(json.dumps(result, indent=2) + '\n')
        print('Message-consumer evidence:', run / 'result.json', flush=True)
    if failure:
        raise failure
    assert not drift, 'Validation inputs drifted'


if __name__ == '__main__':
    main()
