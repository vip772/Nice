"""Compile and run the quote command/transaction and production exact-target sharing checks."""
import argparse
import json
import os
from pathlib import Path
import subprocess
from quote_xiaowei_fixtures import FIXTURES
from quote_xiaowei_runtime_fixtures import fixtures as runtime_fixtures
from quote_xiaowei_source_fixtures import source_fixtures

ROOT = Path(__file__).resolve().parents[1]


def run(work: Path, sdk: Path | None):
    work.mkdir(parents=True, exist_ok=False)
    fixture = work / 'src/com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java'
    fixture.parent.mkdir(parents=True)
    fixture.write_text('''package com.tencent.mm.pluginsdk.ui.chat;
public class ChatFooter {
  public boolean V0(String text,Integer flags,java.util.HashMap<?,?> source){return true;}
  public boolean Q0(String text,Integer flags,java.util.HashMap<?,?> source){return true;}
}
''')
    core = ROOT / 'core/src/main/java/com/nice/mm/core'
    runtime = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
    sources = [*sorted((core / 'xiaowei').glob('*.java')),
               core / 'feature/FeatureInvocation.java', core / 'feature/FeatureInterceptor.java',
               core / 'lifecycle/ResourceBudget.java', runtime / 'SharedChatBindings.java',
               runtime / 'SharedQuoteSendTargets.java', fixture,
                ROOT / 'core/src/test/java/com/nice/mm/core/QuoteXiaoweiChecks.java',
                ROOT / 'core/src/test/java/com/nice/mm/core/QuoteXiaoweiCardsChecks.java',
                ROOT / 'runtime/src/test/java/com/nice/mm/runtime/QuoteSendSharingChecks.java']
    classes = work / 'checks'
    subprocess.run(['javac', '--release', '17', '-d', str(classes), *map(str, sources)], check=True)
    for name in ('com.nice.mm.core.QuoteXiaoweiChecks', 'com.nice.mm.core.QuoteXiaoweiCardsChecks',
                 'com.nice.mm.runtime.QuoteSendSharingChecks'):
        subprocess.run(['java', '-ea', '-cp', str(classes), name], check=True)
    fixture_sources = []
    for name, text in FIXTURES.items():
        path = work / 'sender-src' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        fixture_sources.append(path)
    sender_classes = work / 'sender'
    sender_sources = [*fixture_sources, core / 'host/HostProfile.java', core / 'host/HostReflection.java',
                      core / 'lifecycle/DeferredCleanup.java', core / 'lifecycle/ResourceBudget.java',
                      core / 'lifecycle/BudgetCache.java', runtime / 'config/QuoteXiaoweiProtocol.java',
                      runtime / 'host/quotexiaowei/QuoteImageSender.java',
                      ROOT / 'scripts/fixtures/quote-xiaowei/QuoteImageSenderChecks.java']
    # HostReflection's reflective cache is not used by the sender; keep its fixture API consistent.
    context_source = work / 'sender-src/com/nice/mm/core/feature/FeatureContext.java'
    context_source.write_text(context_source.read_text().replace('public boolean isActive()', '''
public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(){return new com.nice.mm.core.lifecycle.BudgetCache<>(
 new com.nice.mm.core.lifecycle.ResourceBudget(65536,65536,1),"fixture",128);}
public boolean isActive()'''))
    subprocess.run(['javac', '--release', '17', '-d', str(sender_classes), *map(str, sender_sources)], check=True)
    subprocess.run(['java', '-ea', '-cp', str(sender_classes),
                    'com.nice.mm.runtime.host.quotexiaowei.QuoteImageSenderChecks', str(work / 'image.bin')], check=True)
    owner_sources = []
    for name, text in runtime_fixtures().items():
        path = work / 'owner-src' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        owner_sources.append(path)
    owner_sources += [*sorted((core / 'xiaowei').glob('*.java')),
                      core / 'config/BackupPolicy.java', core / 'config/SettingKey.java',
                       core / 'feature/FeatureInvocation.java', core / 'feature/FeatureInterceptor.java',
                       core / 'feature/QuoteXiaoweiSettings.java',
                       core / 'host/HostProfile.java', core / 'host/HostCapability.java',
                      *(core / 'lifecycle' / name for name in ('DeferredCleanup.java', 'ResourceBudget.java',
                          'BudgetCache.java', 'ControlScheduler.java', 'KeyedCallbacks.java')),
                      runtime / 'config/QuoteXiaoweiProtocol.java', runtime / 'host/quotexiaowei/QuoteXiaoweiRuntime.java',
                      core / 'host/HostReflection.java', core / 'host/versions/HostVersions.java',
                      runtime / 'host/payment/PaymentNetwork.java', runtime / 'host/payment/PaymentTextSender.java',
                      ROOT / 'scripts/fixtures/quote-xiaowei/QuoteRuntimeChecks.java']
    owner_classes = work / 'owner'
    subprocess.run(['javac', '--release', '17', '-d', str(owner_classes), *map(str, owner_sources)], check=True)
    subprocess.run(['java', '-ea', '-cp', str(owner_classes),
                    'com.nice.mm.runtime.host.quotexiaowei.QuoteRuntimeChecks', str(work / 'owner-files')], check=True)
    # Compile the actual controller and runtime together. Only the host, SDK and Android are doubles.
    integration = [path for path in owner_sources if not str(path).endswith(
        ('/QuoteRuntimeChecks.java', '/com/nice/mm/core/feature/FeatureContext.java'))]
    integration += [*sorted(core.rglob('*.java')), runtime / 'host/versions/HostCapabilityManifest.java',
                    ROOT / 'scripts/fixtures/quote-xiaowei/QuoteTurnChecks.java']
    subprocess.run(['javac', '--release', '17', '-d', str(work / 'turns'),
                    *dict.fromkeys(map(str, integration))], check=True)
    subprocess.run(['java', '-ea', '-cp', str(work / 'turns'),
                    'com.nice.mm.runtime.host.quotexiaowei.QuoteTurnChecks', str(work / 'turn-files')], check=True)
    media_sources = []
    for name, text in source_fixtures().items():
        path = work / 'media-src' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        media_sources.append(path)
    media_sources += [*sorted((core / 'xiaowei').glob('*.java')),
                       core / 'feature/FeatureInvocation.java', core / 'feature/FeatureInterceptor.java',
                       core / 'host/HostProfile.java', core / 'host/HostCapability.java', core / 'host/HostReflection.java',
                      core / 'host/CapabilityKey.java', core / 'host/CapabilityLease.java',
                      *(core / 'lifecycle' / name for name in ('DeferredCleanup.java', 'ResourceBudget.java', 'BudgetCache.java')),
                      runtime / 'config/QuoteXiaoweiProtocol.java', runtime / 'host/quotexiaowei/QuoteSourceMedia.java',
                      ROOT / 'scripts/fixtures/quote-xiaowei/QuoteSourceChecks.java']
    media_classes = work / 'media'
    subprocess.run(['javac', '--release', '17', '-d', str(media_classes), *map(str, media_sources)], check=True)
    subprocess.run(['java', '-ea', '-cp', str(media_classes),
                    'com.nice.mm.runtime.host.quotexiaowei.QuoteSourceChecks', str(work / 'media-files')], check=True)
    source_text = (runtime / 'host/quotexiaowei/QuoteXiaoweiRuntime.java').read_text()
    if 'SharedTasks' in source_text or 'new Thread' in source_text or 'Executors' in source_text:
        raise AssertionError('Quote owner must use the existing work/control schedulers')
    if 'ControlScheduler.isControlThread()' not in source_text:
        raise AssertionError('File cleanup must be gated to the existing control worker')
    core_classes = work / 'context'
    subprocess.run(['javac', '--release', '17', '-d', str(core_classes),
                    *map(str, sorted((ROOT / 'core/src').rglob('*.java')))], check=True)
    for name in ('ControlChecks', 'FeatureContextChecks'):
        subprocess.run(['java', '-ea', '-cp', str(core_classes), 'com.nice.mm.core.' + name], check=True)
    if sdk is not None:
        metadata = json.loads((sdk / 'validation.json').read_text())
        if metadata['result'] != 'PASS' or metadata['compiler_result']['returncode']:
            raise ValueError('Expected successful SDK dependency build')
        output = work / 'sdk'
        production = [*sorted((ROOT / 'core/src/main/java').rglob('*.java')),
                      *sorted(runtime.glob('Shared*.java')), runtime / 'RuntimeServices.java',
                      *sorted((runtime / 'host/quotexiaowei').glob('*.java')),
                      runtime / 'config/QuoteXiaoweiProtocol.java', runtime / 'platform/MessageStorage.java',
                      runtime / 'host/versions/v8080/GameEmojiDispatch.java']
        cp = os.pathsep.join([metadata['classes_dir'], *metadata['dependencies']])
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(output), *map(str, production)], check=True)
        print(f'PASS current SDK type check: {len(production)} production Java inputs; other compiled dependencies reused', flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path, required=True)
    parser.add_argument('--sdk', type=Path)
    args = parser.parse_args()
    run(args.work, args.sdk)
