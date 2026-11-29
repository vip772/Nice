"""Actual notification image owner + core lifecycle/budgets; Android decode/account are explicit doubles. No Gradle/APK."""
from pathlib import Path
import argparse
import hashlib
import json
import subprocess
import uuid

ROOT = Path(__file__).resolve().parents[1]

FIXTURES = {
    'android/graphics/Bitmap.java': '''package android.graphics;
public final class Bitmap {
    public enum Config { ARGB_8888 }
    private final int bytes;
    private boolean recycled;
    public Bitmap(int bytes) { this.bytes=bytes; }
    public int getAllocationByteCount() { return bytes; }
    public boolean isRecycled() { return recycled; }
    public void recycle() { recycled=true; }
}''',
    'android/graphics/BitmapFactory.java': '''package android.graphics;
public final class BitmapFactory {
    public static int allocation=256*1024, decoded;
    public static Bitmap last;
    public static final class Options {
        public boolean inJustDecodeBounds;
        public int outWidth, outHeight, inSampleSize;
        public Bitmap.Config inPreferredConfig;
    }
    public static Bitmap decodeByteArray(byte[] data,int offset,int length,Options options) {
        if(options.inJustDecodeBounds) { options.outWidth=256; options.outHeight=256; return null; }
        decoded++; return last=new Bitmap(allocation);
    }
}''',
    'android/os/SystemClock.java': '''package android.os;
public final class SystemClock { public static long elapsedRealtime() { return 100; } }''',
    'android/database/Cursor.java': '''package android.database;
public interface Cursor { boolean moveToFirst(); boolean isNull(int index); String getString(int index); }''',
    'com/nice/mm/runtime/host/customnotification/CustomNotificationMessageObserver.java': '''package com.nice.mm.runtime.host.customnotification;
final class CustomNotificationMessageObserver {
    static String bounded(String value,int capacity) {
        if(value.length()>capacity) throw new IllegalArgumentException("fixture text capacity"); return value;
    }
}''',
    'com/nice/mm/runtime/host/customnotification/CustomNotificationAccount.java': '''package com.nice.mm.runtime.host.customnotification;
import android.database.Cursor;
import java.util.concurrent.CountDownLatch;
final class CustomNotificationAccount {
    static String path;
    int verifies, failAt=-1;
    CountDownLatch entered, release;
    void verify() { if(++verifies==failAt) throw new IllegalStateException("fixture account replaced"); }
    interface Reader<T> { T read(Cursor cursor) throws Exception; }
    <T> T read(String sql,String[] arguments,Reader<T> reader) throws Exception {
        if(entered!=null) { entered.countDown(); release.await(); }
        return reader.read(new Cursor() {
            public boolean moveToFirst() { return true; }
            public boolean isNull(int index) { return false; }
            public String getString(int index) { return path; }
        });
    }
    String avatarRoot() { return ""; }
}''',
    'com/nice/mm/runtime/host/customnotification/CustomNotificationImagesChecks.java': '''package com.nice.mm.runtime.host.customnotification;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

public final class CustomNotificationImagesChecks {
    static final String ID="custom_notification";
    static final long UNIT=256L*1024, LIMIT=64*UNIT;
    static int checks;
    static void check(boolean value,String label) { checks++; if(!value) throw new AssertionError(label); }
    static Object field(Object target,String name) throws Exception {
        Field field=target.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(target);
    }
    @SuppressWarnings("unchecked") static BudgetCache<Long,WeakReference<Bitmap>> cache(CustomNotificationImages owner) throws Exception {
        return (BudgetCache<Long,WeakReference<Bitmap>>)field(owner,"cache");
    }
    static void exitAliases(CustomNotificationImages owner) throws Exception {
        BudgetCache<Long,WeakReference<Bitmap>> debts=cache(owner);
        long sequence=(long)field(owner,"sequence");
        for(long id=1;id<=sequence;id++) { WeakReference<Bitmap> reference=debts.get(id); if(reference!=null)reference.clear(); }
    }
    static final class Resources implements FeatureResources {
        final ResourceBudget bytes=new ResourceBudget(Map.of(ID,LIMIT));
        final ResourceBudget entries=new ResourceBudget(Map.of(ID,64L));
        boolean rejectOwn;
        public TaskOwner tasks(String id,Consumer<Throwable> errors) { throw new UnsupportedOperationException(); }
        public <K,V> BudgetCache<K,V> cache(String id) { return new BudgetCache<>(bytes,entries,id,64); }
        public AutoCloseable own(String id,AutoCloseable owner) throws Exception {
            if(rejectOwn) { owner.close(); throw new RejectedExecutionException("fixture ownership refusal"); }
            return owner;
        }
        public AutoCloseable observe(Executable target,String id,Consumer<Executable> observer) { throw new UnsupportedOperationException(); }
    }
    static final class Run implements AutoCloseable {
        final Resources resources=new Resources();
        final List<Throwable> errors=new ArrayList<>();
        final SettingKey<Boolean> enabled=new SettingKey<>(ID+".enabled",ID,Boolean.class,false,1,BackupPolicy.INCLUDE,v->true);
        final FeatureDefinition definition=new FeatureDefinition(ID,"Images","images","images",enabled,List.of(enabled),Set.of("host"),Set.of(3180L),2,
            new FeatureBudget(0,1,1,0,0,64,LIMIT,0,0,0));
        final ConfigSchema schema=new ConfigSchema(List.of(enabled));
        final FeatureRegistry registry=new FeatureRegistry(schema,resources,"host",errors::add);
        CustomNotificationImages owner;
        CustomNotificationAccount account;
        int installs;
        Run() {
            registry.register(definition,feature->{
                installs++; account=new CustomNotificationAccount(); owner=new CustomNotificationImages(feature,account);
            });
        }
        void on() { registry.apply(Map.of(enabled.id(),true),3180L); }
        void off() { registry.apply(Map.of(enabled.id(),false),3180L); }
        void healthy() { check("ENABLED".equals(registry.states().get(ID)),"actual feature generation enabled "+registry.states()); }
        public void close() throws Exception {
            registry.close();
            if(owner!=null)exitAliases(owner);
            registry.close(); registry.close();
            check(resources.bytes.used()==0&&resources.entries.used()==0,"all modeled aliases exited; actual budgets released");
        }
    }
    static void capacityAndRetirement() throws Exception {
        try(Run run=new Run()) {
            run.on();run.healthy();
            List<Bitmap> host=new ArrayList<>();
            for(int i=0;i<64;i++) { Bitmap image=run.owner.load("chat"+i);check(image!=null,"image admitted "+i);host.add(image); }
            check(run.resources.bytes.used()==LIMIT&&run.resources.entries.used()==64,"64 images reserve exactly 16MiB/64 slots");
            int before=BitmapFactory.decoded;
            check(run.owner.load("chat0")==host.get(0)&&BitmapFactory.decoded==before,"cache hit does not decode or allocate a second charge");
            check(run.owner.load("chat64")==null&&BitmapFactory.last.isRecycled(),"65th live allocation rejected and unpublished bitmap recycled");
            check(!host.get(0).isRecycled()&&cache(run.owner).get(1L).get()==host.get(0),"lookup eviction preserves live publication and weak charge");
            check(run.resources.bytes.used()==LIMIT,"eviction never returns live allocation budget");
            host.set(0,null);cache(run.owner).get(1L).clear();
            Bitmap replacement=run.owner.load("chat64");host.add(replacement);
            check(replacement!=null&&run.resources.bytes.used()==LIMIT,"modeled alias exit returns exactly one slot for replacement");
            int installed=run.installs;
            int decodesBeforeClose=BitmapFactory.decoded;
            run.off();
            check(BitmapFactory.decoded==decodesBeforeClose,"close/reap adds no decoded image or copied pixel allocation");
            check(((Map<?,?>)field(run.owner,"lookup")).isEmpty(),"close drops every strong lookup");
            check(!run.owner.cleanupComplete()&&run.resources.bytes.used()==LIMIT,"closed owner retains live bitmap debt");
            run.on();check(run.installs==installed,"actual controller refuses replacement while prior aliases remain");
            host.clear();exitAliases(run.owner);run.on();
            run.healthy();check(run.installs==installed+1&&run.resources.bytes.used()==0,"actual controller reopens only after weak debt repayment");
        }
        System.out.println("PASS 64/65 live allocations, non-recycled publications, cache hit reuse, eviction debt, explicit alias exit, close/reopen gating");
    }
    static void refusedAndFailedDecodes() throws Exception {
        try(Run run=new Run()) {
            run.on();run.healthy();
            BudgetCache<String,Object> occupied=run.resources.cache(ID);occupied.put("occupied",new Object(),LIMIT);
            try {
                check(run.owner.load("refused")==null&&BitmapFactory.last.isRecycled(),"upstream weighted refusal never publishes a bitmap");
                check(cache(run.owner).size()==0&&((Map<?,?>)field(run.owner,"lookup")).isEmpty(),"failed admission leaves no lookup or debt entry");
            } finally { occupied.close(); }
            run.account.failAt=run.account.verifies+2;
            try { run.owner.load("changed-account");throw new AssertionError("account failure absent"); }
            catch(IllegalStateException expected) { check(BitmapFactory.last.isRecycled(),"account failure after decoding recycles the unpublished result"); }
            check(run.resources.bytes.used()==0,"account failure leaves no image charge");
            run.account.failAt=-1;BitmapFactory.allocation=256*1024+1;
            try { check(run.owner.load("oversized")==null&&BitmapFactory.last.isRecycled(),"oversized decoded allocation is recycled before returning"); }
            finally { BitmapFactory.allocation=256*1024; }
        }
        try(Run run=new Run()) {
            run.resources.rejectOwn=true;run.on();
            check(!run.errors.isEmpty()&&run.resources.bytes.used()==0,"ownership rejection safely closes before final cache assignment");
            for(Throwable failure:run.errors)check(!(failure instanceof NullPointerException),"no null cache dereference during early rollback");
        }
        System.out.println("PASS weighted rejection, account replacement rollback, oversized decode recycling and ownership rejection before cache registration");
    }
    static void closeDuringLoading() throws Exception {
        try(Run run=new Run()) {
            run.on();run.healthy();
            run.account.entered=new CountDownLatch(1);run.account.release=new CountDownLatch(1);
            FutureTask<Bitmap> load=new FutureTask<>(()->run.owner.load("late"));
            Thread worker=new Thread(load,"image-owner-fixture");worker.start();
            check(run.account.entered.await(5,TimeUnit.SECONDS),"worker reached deterministic account read barrier");
            try {
                run.off();check(!run.owner.cleanupComplete(),"loading operation retains owner after close");
                run.on();check(run.installs==1,"late in-flight decode prevents actual generation reopen");
            } finally { run.account.release.countDown(); }
            check(load.get(5,TimeUnit.SECONDS)==null,"old generation loading never publishes after close");worker.join(5000);
            check(!worker.isAlive(),"fixture worker exits");run.on();run.healthy();
            check(run.installs==2&&run.resources.bytes.used()==0,"reopen succeeds after actual loading exit");
        }
        System.out.println("PASS deterministic loading/close/reopen barrier and retired-generation publication isolation");
    }
    static void repeatedGenerations() throws Exception {
        try(Run run=new Run()) {
            for(int cycle=0;cycle<20;cycle++) {
                run.on();run.healthy();Bitmap image=run.owner.load("cycle"+cycle);
                check(image!=null&&run.resources.bytes.used()==UNIT,"current generation publishes exactly one charged bitmap");
                int installs=run.installs;run.off();run.on();
                check(run.installs==installs&&!image.isRecycled(),"retained external bitmap prevents replacement without recycling it");
                exitAliases(run.owner);run.off();
                check(run.resources.bytes.used()==0,"explicit modeled alias exit reaps one generation's entire pixel debt");
            }
            check(run.installs==20,"twenty actual image-owner generations installed");
        }
        System.out.println("PASS 20 actual image-owner generations, external-reference holding and explicit modeled alias exit; no close-time pixel copies");
    }
    public static void main(String[] args) throws Exception {
        CustomNotificationAccount.path=args[0];
        capacityAndRetirement();refusedAndFailedDecodes();closeDuringLoading();repeatedGenerations();
        System.out.println("PASS actual CustomNotificationImages/core FeatureContext/FeatureRegistry/FeatureController/ResourceScope/BudgetCache/ResourceBudget; checks="+checks+
            "; Bitmap/account/Android are explicit doubles; weak-alias exits are modeled, not GC/ART/Binder/OS-memory evidence");
    }
}''',
}


def hashes(paths):
    return {str(path): hashlib.sha256(path.read_bytes()).hexdigest() for path in paths}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', required=True, type=Path, help='Retain generated doubles, commands, logs and failures')
    args = parser.parse_args()
    run = args.work / ('images-' + uuid.uuid4().hex[:10])
    run.mkdir(parents=True)
    actual = ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/customnotification/CustomNotificationImages.java'
    core = sorted((ROOT / 'core/src/main/java').rglob('*.java'))
    inputs = [Path(__file__), actual, *core]
    before = hashes(inputs)
    generated = []
    for name, text in FIXTURES.items():
        path = run / 'src' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text + '\n')
        generated.append(path)
    image = run / 'image.bin'
    image.write_bytes(b'x')
    classes = run / 'classes'
    classes.mkdir()
    commands = []
    for label, command in [
        ('compile', ['javac', '--release', '17', '-d', str(classes), *map(str, [*core, actual, *generated])]),
        ('behavior', ['java', '-ea', '-cp', str(classes),
                      'com.nice.mm.runtime.host.customnotification.CustomNotificationImagesChecks', str(image)]),
    ]:
        with (run / (label + '.log')).open('w') as log:
            result = subprocess.run(command, stdout=log, stderr=subprocess.STDOUT, timeout=120)
        commands.append({'command': command, 'exitCode': result.returncode, 'log': str(run / (label + '.log'))})
        (run / 'commands.json').write_text(json.dumps(commands, indent=2) + '\n')
        if result.returncode:
            print((run / (label + '.log')).read_text())
            raise RuntimeError(f'{label} exit {result.returncode}; evidence retained: {run}')
    if hashes(inputs) != before:
        raise AssertionError(f'Production/check input drift; success withheld; logs: {run}')
    receipt = {'status': 'PASS', 'inputs': before, 'commands': commands,
               'scope': 'Actual notification image owner and core lifecycle/budgets; explicit Android/account/decoder doubles. Weak-reference exits are modeled, not observed GC/ART/Binder lifetime or memory measurements.'}
    (run / 'result.json').write_text(json.dumps(receipt, indent=2) + '\n')
    print((run / 'behavior.log').read_text(), end='')
    print('PASS frozen actual source/check inputs; receipt:', run / 'result.json')


if __name__ == '__main__':
    main()
