"""Compile actual notification/shared resource adapters + core only; explicit platform ABI doubles, no SDK/Gradle/APK."""
from pathlib import Path
import argparse
import hashlib
import json
import subprocess
import uuid

ROOT = Path(__file__).resolve().parents[1]
FIXTURES = {
    'android/content/Context.java': 'package android.content;public class Context{}',
    'android/app/Notification.java': 'package android.app;public class Notification{}',
    'android/app/NotificationManager.java': '''package android.app;public class NotificationManager {
        public void notify(int id,Notification n){}public void notify(String tag,int id,Notification n){} }''',
    'android/widget/ImageView.java': 'package android.widget;public class ImageView{}',
    'com/tencent/mm/sdk/coroutines/LifecycleScope.java': 'package com.tencent.mm.sdk.coroutines;public class LifecycleScope{}',
    'kotlin/jvm/internal/i.java': 'package kotlin.jvm.internal;public class i{}',
    'com/tencent/mm/pluginsdk/ui/u.java': '''package com.tencent.mm.pluginsdk.ui;public class u {
        public static void b(android.widget.ImageView v,String id,float r,boolean f){} }''',
    'ds1/e.java': '''package ds1;public class e {
        public e(com.tencent.mm.sdk.coroutines.LifecycleScope s,String id,float r,boolean b,String v,int m,kotlin.jvm.internal.i i){}
        public static void c(e d,com.tencent.mm.sdk.coroutines.LifecycleScope s,String id,float r,boolean b,String v,int m,Object o){} }''',
    'tm/a.java': 'package tm;public class a{}',
    'com/tencent/mm/booter/notification/NotificationItem.java': '''package com.tencent.mm.booter.notification;
        public class NotificationItem {public void a(android.content.Context c){} }''',
    'com/tencent/mm/booter/notification/e0.java': '''package com.tencent.mm.booter.notification;
        public class e0 {public android.app.Notification b(tm.a p){return null;} }''',
    'com/tencent/mm/modelbase/p0.java': 'package com.tencent.mm.modelbase;public class p0{}',
    'com/tencent/mm/modelbase/q0.java': 'package com.tencent.mm.modelbase;public class q0{}',
    'pc5/p35.java': 'package pc5;public class p35{}',
    'pc5/k4.java': 'package pc5;public class k4{}',
    'tn3/e5.java': 'package tn3;public class e5{}',
    'com/tencent/mm/plugin/messenger/foundation/a2.java': '''package com.tencent.mm.plugin.messenger.foundation;public class a2 {
        public static com.tencent.mm.modelbase.q0 b(com.tencent.mm.modelbase.p0 p,pc5.p35 m,tn3.e5 e){return null;}
        public void c(pc5.k4 p,Object o,int i,pc5.p35 m,tn3.e5 e){} }''',
    'android/os/Looper.java': 'package android.os;public class Looper {public static Looper getMainLooper(){return new Looper();}}',
    'android/os/SystemClock.java': 'package android.os;public class SystemClock {public static long now=10000;public static long elapsedRealtime(){return now;}}',
    'android/os/Handler.java': '''package android.os;public class Handler {
        public static final java.util.List<Runnable> queue=new java.util.concurrent.CopyOnWriteArrayList<>();
        public static boolean reject,failRemove;public Handler(Looper l){}
        public boolean post(Runnable r){return postDelayed(r,0);}
        public boolean postDelayed(Runnable r,long d){if(reject)return false;queue.add(r);return true;}
        public void removeCallbacks(Runnable r){if(failRemove)throw new IllegalStateException("fixture remove");queue.remove(r);}
        public static void drain(){int n=0;while(!queue.isEmpty()){if(++n>1000)throw new AssertionError("unbounded callbacks");Runnable r=queue.remove(0);r.run();}}
    }''',
    'android/net/Uri.java': 'package android.net;public class Uri {public static Uri parse(String v){return new Uri();}}',
    'android/media/AudioManager.java': 'package android.media;public class AudioManager {public static int STREAM_NOTIFICATION=5;}',
    'android/media/Ringtone.java': '''package android.media;public class Ringtone {
        public static boolean failStop;public static int plays,stops;public void setStreamType(int type){}
        public void play(){plays++;}public void stop(){stops++;if(failStop)throw new IllegalStateException("fixture stop");}
    }''',
    'android/media/RingtoneManager.java': '''package android.media;public class RingtoneManager {
        public static int TYPE_NOTIFICATION=2,loads;public static volatile java.util.concurrent.CountDownLatch entered,release;
        public static android.net.Uri getDefaultUri(int type){return new android.net.Uri();}
        public static Ringtone getRingtone(android.content.Context c,android.net.Uri u){loads++;var e=entered;var r=release;
            if(e!=null){
                // Model a native load still in progress: cancellation must not release this barrier.
                e.countDown();boolean interrupted=false;long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
                try{for(;;){long remaining=deadline-System.nanoTime();if(remaining<=0)throw new AssertionError("fixture load timeout");
                    try{if(r.await(remaining,java.util.concurrent.TimeUnit.NANOSECONDS))break;throw new AssertionError("fixture load timeout");}
                    catch(InterruptedException ignored){interrupted=true;}}}
                finally{if(interrupted)Thread.currentThread().interrupt();}
            }
            return new Ringtone();}
    }''',
    'com/nice/mm/runtime/config/PaymentMediaStore.java': '''package com.nice.mm.runtime.config;public class PaymentMediaStore {
        public static String PREFIX="nice-media:";public static android.net.Uri uriForReference(String r){return new android.net.Uri();}}
    ''',
}


def hashes(paths):
    return {str(p): hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(set(paths))}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path, required=True)
    parser.add_argument('--suite', choices=('sharing', 'owners', 'budget'), action='append')
    args = parser.parse_args()
    run = args.work / ('resources-' + uuid.uuid4().hex[:10])
    run.mkdir(parents=True)
    core = sorted((ROOT / 'core/src/main/java').rglob('*.java'))
    runtime = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
    actual = [runtime / name for name in ('SharedAvatarTargets.java', 'SharedPaymentMessages.java', 'SharedChatBindings.java',
              'host/customnotification/CustomNotificationMainQueue.java', 'host/customnotification/CustomNotificationSounds.java')]
    fixtures = sorted((ROOT / 'scripts/fixtures/custom-notification-resources').glob('*.java'))
    inputs = [Path(__file__), *core, *actual, *fixtures]
    before = hashes(inputs)
    commands = []
    failure = None
    try:
        generated = []
        for name, content in FIXTURES.items():
            p = run / 'src' / name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(content + '\n')
            generated.append(p)
        classes = run / 'classes'
        classes.mkdir()
        targets = [('compile', ['javac', '--release', '17', '-d', str(classes), *map(str, [*core, *actual, *fixtures, *generated])])]
        for suite in args.suite or ('sharing', 'owners', 'budget'):
            name = {'sharing': 'com.nice.mm.runtime.NotificationSharingResourceChecks',
                    'owners': 'com.nice.mm.runtime.host.customnotification.NotificationOwnerResourceChecks',
                    'budget': 'com.nice.mm.runtime.NotificationBudgetChecks'}[suite]
            targets.append((suite, ['java', '-ea', '-cp', str(classes), name]))
        for label, command in targets:
            log = run / (label + '.log')
            receipt = {'command': command, 'exitCode': None, 'log': str(log)}
            commands.append(receipt)
            (run / 'commands.json').write_text(json.dumps(commands, indent=2) + '\n')
            with log.open('w') as output:
                result = subprocess.run(command, stdout=output, stderr=subprocess.STDOUT, timeout=120)
            receipt['exitCode'] = result.returncode
            (run / 'commands.json').write_text(json.dumps(commands, indent=2) + '\n')
            print(log.read_text(), end='', flush=True)
            if result.returncode:
                raise RuntimeError(f'{label} exit {result.returncode}; evidence: {run}')
    except BaseException as error:
        failure = error
    finally:
        after = hashes(inputs)
        drift = sorted(p for p in before.keys() | after.keys() if before.get(p) != after.get(p))
        result = {'status': 'FAIL' if failure or drift else 'PASS', 'inputsBefore': before, 'inputsAfter': after,
                  'drift': drift, 'commands': commands,
                  'scope': 'Actual shared adapters/core budgets and notification queue/sound owners; all approved direct owner IDs. Android/WeChat/signatures, dispatcher and ringtone are explicit doubles; not ART/OS delivery/GC or process RAM evidence.'}
        if failure:
            result['failure'] = {'type': type(failure).__name__, 'detail': str(failure)}
        (run / 'result.json').write_text(json.dumps(result, indent=2) + '\n')
        print('Resource evidence:', run / 'result.json', flush=True)
    if failure:
        raise failure
    assert not drift, 'Inputs drifted; no success accepted'
    print('PASS frozen local resource/shared-adapter checks; no full SDK compilation')


if __name__ == '__main__':
    main()
