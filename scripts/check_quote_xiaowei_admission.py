"""Check the published quote admission and production static installer before native lookup.

Uses fresh production core/manifest/RuntimeFeatures for admission. Installer bodies in
that phase are counting doubles. A separate phase executes the real quote installer
against explicit platform/host doubles and checks that denied builds enter none of them.
"""
import argparse
import json
from pathlib import Path
import subprocess

from check_feature_bindings import CORE, ROOT, RUNTIME_FEATURES, write_stubs
from quote_xiaowei_runtime_fixtures import fixtures


CALLS = '''package com.nice.mm.runtime;
public final class StubCalls {
 private static final java.util.Map<String,Integer> calls=new java.util.HashMap<>();
 public static void hit(String name){calls.merge(name,1,Integer::sum);}
 public static int calls(String name){return calls.getOrDefault(name,0);}
 public static int count(){return calls.values().stream().mapToInt(Integer::intValue).sum();}
}'''

INSTALLER = '''package com.nice.mm.runtime.host.quotexiaowei;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostProfile;
public final class QuoteInstallerChecks {
 private static int checks;
 private static void check(boolean value,String reason){checks++;if(!value)throw new AssertionError(reason);}
 public static void main(String[] args)throws Exception{
  var app=new android.app.Application();
  for(HostProfile profile:HostProfile.values())for(boolean capability:new boolean[]{false,true}){
   var context=new FeatureContext();context.profile=profile;context.quoteCapability=capability;
   int before=QuoteImageSender.constructed;
   if(profile==HostProfile.V8080_3220&&capability){
    com.nice.mm.runtime.features.quotexiaowei.QuoteXiaoweiFeature.install(context,app);
    check(QuoteImageSender.constructed==before+1&&context.owned.size()==1&&context.interceptor!=null&&app.lifecycle!=null,
      "Verified build reaches the runtime and its command hook");
    context.releaseListener();check(app.lifecycle==null,"Host return listener removed");
    for(AutoCloseable owner:context.owned)owner.close();
    try(var control=new com.nice.mm.core.lifecycle.ControlScheduler(1,()->{},context::reportCleanup)){
     java.util.concurrent.CountDownLatch closed=new java.util.concurrent.CountDownLatch(1);
     control.submit(null,()->{try{for(AutoCloseable owner:context.owned)owner.close();}
       catch(Exception failure){throw new AssertionError(failure);}finally{closed.countDown();}});
     check(closed.await(3,java.util.concurrent.TimeUnit.SECONDS)&&context.errors.isEmpty()
       &&context.owned.stream().allMatch(owner->owner instanceof com.nice.mm.core.lifecycle.DeferredCleanup cleanup
         &&cleanup.cleanupComplete()),"Runtime cleanup completes on the existing control worker");
    }
   }else{
    try{com.nice.mm.runtime.features.quotexiaowei.QuoteXiaoweiFeature.install(context,app);
      throw new AssertionError("Denied installer entered");}
    catch(UnsupportedOperationException expected){
     check(QuoteImageSender.constructed==before&&context.owned.isEmpty()&&context.interceptor==null&&app.lifecycle==null,
       "Profile/capability refusal precedes sender metadata and command hook");
    }
   }
  }
  System.out.println("PASS production quote static installer: "+checks+" assertions; platform/source/sender are doubles");
 }
}'''


def run(work: Path):
    work.mkdir(parents=True, exist_ok=False)
    runtime = ROOT / RUNTIME_FEATURES
    declarations = work / 'admission'
    declarations.mkdir()
    stubs = write_stubs(declarations, runtime.read_text())
    (declarations / 'com/nice/mm/runtime/StubCalls.java').write_text(CALLS)
    driver = ROOT / 'scripts/fixtures/quote-xiaowei/QuoteAdmissionChecks.java'
    sources = [*sorted(CORE.rglob('*.java')), runtime,
               runtime.parent / 'host/versions/HostCapabilityManifest.java', driver, *stubs]
    subprocess.run(['javac', '--release', '17', '-d', str(work / 'admission-classes'), *map(str, sources)], check=True)
    admission = subprocess.run(['java', '-ea', '-cp', str(work / 'admission-classes'),
                               'com.nice.mm.runtime.QuoteAdmissionChecks'], check=True, text=True, capture_output=True)
    print(admission.stdout, end='', flush=True)
    (work / 'admission.txt').write_text(admission.stdout)

    doubles = fixtures()
    context_key = 'com/nice/mm/core/feature/FeatureContext.java'
    doubles[context_key] = doubles[context_key].replace(
        'public com.nice.mm.core.host.HostProfile hostProfile(){return com.nice.mm.core.host.HostProfile.V8080_3220;}\n'
        'public void requireHostCapability(com.nice.mm.core.host.HostCapability ignored){}',
        'public com.nice.mm.core.host.HostProfile profile;public boolean quoteCapability;\n'
        'public com.nice.mm.core.host.HostProfile hostProfile(){return profile;}\n'
        'public void requireHostCapability(com.nice.mm.core.host.HostCapability capability){\n'
        'if(!quoteCapability)throw new UnsupportedOperationException("Missing quote contract");}')
    sender_key = 'com/nice/mm/runtime/host/quotexiaowei/QuoteImageSender.java'
    doubles[sender_key] = doubles[sender_key].replace(
        'QuoteImageSender(com.nice.mm.core.feature.FeatureContext c,android.app.Application a){}',
        'static int constructed;QuoteImageSender(com.nice.mm.core.feature.FeatureContext c,android.app.Application a){constructed++;}')
    if 'public boolean quoteCapability' not in doubles[context_key] or 'constructed++' not in doubles[sender_key]:
        raise AssertionError('Installer test doubles must expose their exact profile and constructor entry')
    doubles['com/nice/mm/runtime/host/quotexiaowei/QuoteInstallerChecks.java'] = INSTALLER
    fixture_sources = []
    for name, text in doubles.items():
        path = work / 'installer-src' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        fixture_sources.append(path)
    core = CORE / 'com/nice/mm/core'
    production = [*sorted((core / 'xiaowei').glob('*.java')),
                  *(core / 'config' / name for name in ('BackupPolicy.java', 'SettingKey.java')),
                  *(core / 'host' / name for name in ('HostProfile.java', 'HostCapability.java')),
                  *(core / 'feature' / name for name in ('FeatureInvocation.java', 'FeatureInterceptor.java',
                                                        'QuoteXiaoweiSettings.java')),
                  *(core / 'lifecycle' / name for name in ('DeferredCleanup.java', 'ResourceBudget.java',
                                                         'BudgetCache.java', 'ControlScheduler.java', 'KeyedCallbacks.java')),
                  core / 'host/HostReflection.java', core / 'host/versions/HostVersions.java',
                  runtime.parent / 'host/payment/PaymentNetwork.java', runtime.parent / 'host/payment/PaymentTextSender.java',
                  runtime.parent / 'config/QuoteXiaoweiProtocol.java',
                  runtime.parent / 'host/quotexiaowei/QuoteXiaoweiRuntime.java',
                  runtime.parent / 'features/quotexiaowei/QuoteXiaoweiFeature.java']
    subprocess.run(['javac', '--release', '17', '-d', str(work / 'installer-classes'),
                    *map(str, fixture_sources + production)], check=True)
    installer = subprocess.run(['java', '-ea', '-cp', str(work / 'installer-classes'),
                               'com.nice.mm.runtime.host.quotexiaowei.QuoteInstallerChecks'],
                              check=True, text=True, capture_output=True)
    print(installer.stdout, end='', flush=True)
    (work / 'installer.txt').write_text(installer.stdout)
    (work / 'results.json').write_text(json.dumps({
        'result': 'PASS', 'published_admission': admission.stdout.splitlines(),
        'production_static_installer': installer.stdout.splitlines(),
        'limits': ['Business installer bodies are doubles in registry checks.',
                   'Platform, native metadata, source and sender are doubles in static installer checks.',
                   'No ART, JNI, real media, native hook or device acceptance.']}, ensure_ascii=False, indent=2) + '\n')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path, required=True)
    run(parser.parse_args().work)
