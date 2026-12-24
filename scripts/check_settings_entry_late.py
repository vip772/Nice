"""Compile real SettingsEntry/ResourceScope; exercise retained callbacks on explicit JVM doubles.
No dex generation, Android, ART, Gradle or APK acceptance is implied.
"""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
FIXTURES = {
    'android/os/IBinder.java': 'package android.os; public interface IBinder {}',
    'android/os/Binder.java': 'package android.os; public class Binder implements IBinder {}',
    'android/os/Bundle.java': '''package android.os; public class Bundle {
        public final java.util.Map<String,Object> values=new java.util.HashMap<>();
        public void putBinder(String key,IBinder value){values.put(key,value);} public int getInt(String key){return (int)values.getOrDefault(key,0);}
        public String getString(String key,String fallback){return (String)values.getOrDefault(key,fallback);}
        @SuppressWarnings("unchecked") public <T> T getParcelable(String key){return (T)values.get(key);} }''',
    'android/os/ResultReceiver.java': '''package android.os; public class ResultReceiver {
        public ResultReceiver(Object handler){} protected void onReceiveResult(int code,Bundle data){}
        public void send(int code,Bundle data){onReceiveResult(code,data);} }''',
    'android/content/Intent.java': '''package android.content; public class Intent {
        public static final int FLAG_ACTIVITY_NEW_TASK=1,FLAG_ACTIVITY_CLEAR_TASK=2;
        public String packageName,component; public int flags;
        public final java.util.Map<String,Object> extras=new java.util.HashMap<>();
        public Intent setClassName(String pkg,String name){packageName=pkg;component=name;return this;}
        public Intent addFlags(int flags){this.flags|=flags;return this;}
        public Intent putExtras(android.os.Bundle data){extras.putAll(data.values);return this;}
        public Intent putExtra(String key,Object value){extras.put(key,value);return this;} }''',
    'android/content/Context.java': '''package android.content; public class Context {
        public int launches; public Intent last; public void startActivity(Intent intent){last=intent;launches++;} }''',
    'android/app/Application.java': '''package android.app; public class Application extends android.content.Context {
        public java.io.File getCodeCacheDir(){return new java.io.File(System.getProperty("nice.entry.cache"));} }''',
    'android/view/View.java': 'package android.view; public class View {}',
    'android/net/Uri.java': '''package android.net; public class Uri {
        public static String decode(String value){return value;} public static String encode(String value){return value;} }''',
    'androidx/appcompat/app/AppCompatActivity.java': '''package androidx.appcompat.app;
        public class AppCompatActivity extends android.content.Context {}''',
    'com/nice/mm/runtime/plugin/PluginManagement.java': '''package com.nice.mm.runtime.plugin;
        public class PluginManagement implements AutoCloseable {
        public static int requests,active; private boolean closed;
        public PluginManagement(android.app.Application app,java.util.function.Consumer<Throwable> errors){active++;}
        public void request(android.os.Bundle data){if(closed)throw new AssertionError();requests++;}
        public void close(){if(!closed){closed=true;active--;}} }''',
    'com/nice/mm/runtime/plugin/PluginProtocol.java': '''package com.nice.mm.runtime.plugin;
        public class PluginProtocol { public static final int DELETE=9; }''',
    'com/nice/mm/runtime/config/ReceiverTransport.java': '''package com.nice.mm.runtime.config;
        public class ReceiverTransport { public static Object remote(android.os.ResultReceiver receiver){return receiver;} }''',
    'com/nice/mm/core/feature/CustomFriendAvatarSettings.java': '''package com.nice.mm.core.feature;
        public class CustomFriendAvatarSettings { public static final String ROUTE="avatar";
        public static boolean validId(String value){return !value.isBlank();} }''',
    'com/tencent/mm/plugin/setting/ui/setting_new/MainSettingsUI.java': '''package com.tencent.mm.plugin.setting.ui.setting_new;
        public class MainSettingsUI { public void superImportUIComponents(java.util.HashSet<Class<?>> classes){} }''',
    'com/tencent/mm/plugin/setting/ui/setting_new/settings/SettingGroupMain.java': '''package com.tencent.mm.plugin.setting.ui.setting_new.settings;
        public class SettingGroupMain {}''',
    'com/tencent/mm/plugin/setting/ui/setting_new/settings/SettingAdditionHeaderSearch.java': '''package com.tencent.mm.plugin.setting.ui.setting_new.settings;
        public class SettingAdditionHeaderSearch {}''',
    'com/tencent/mm/plugin/setting/ui/setting_new/settings/SettingGroupPersonalInfo.java': '''package com.tencent.mm.plugin.setting.ui.setting_new.settings;
        public class SettingGroupPersonalInfo {
            public r94.u N7(){return new r94.u(SettingGroupMain.class,SettingAdditionHeaderSearch.class);}
            public na4.u R7(){return new na4.u(SettingGroupMain.class,SettingAdditionHeaderSearch.class);}
        }''',
    'r94/u.java': '''package r94; public class u {
        public static int constructions; public Class<?> a,b;
        public u(Class<?> parent,Class<?> front){constructions++;a=parent;b=front;} }''',
    'r94/i.java': '''package r94; public abstract class i {
        public static int nativeClicks,nativeTitles;
        public abstract String M7(); public abstract u N7();
        public String O7(){nativeTitles++;return "native-title";}
        public abstract int L7(); public abstract int X7(); public abstract int P7();
        public Class<?> Q7(){return i.class;}
        public void c8(android.content.Context context,android.view.View view,int index){nativeClicks++;}
        public abstract boolean bool(); public abstract byte octet(); public abstract short small();
        public abstract char character(); public abstract long large(); public abstract float single();
        public abstract double decimal(); public abstract void nothing();
        public String echo(String value){return value;}
        public void fail(){throw new IllegalStateException("native-failure");} }''',
    'ja4/f.java': '''package ja4; public abstract class f extends r94.i {
        public f(androidx.appcompat.app.AppCompatActivity activity){} }''',
    'ja4/ProxyItem.java': '''package ja4; public final class ProxyItem extends f {
        public ProxyItem(androidx.appcompat.app.AppCompatActivity activity){super(activity);fixture.FakeApi.constructed(this);}
        public String M7(){return null;} public r94.u N7(){return null;}
        public int L7(){return 0;} public int X7(){return 0;} public int P7(){return 0;}
        public boolean bool(){return false;} public byte octet(){return 0;} public short small(){return 0;}
        public char character(){return 0;} public long large(){return 0;} public float single(){return 0;}
        public double decimal(){return 0;} public void nothing(){} }''',
    'la4/g.java': '''package la4; public class g {
        public java.util.HashMap<String,Object> b(androidx.appcompat.app.AppCompatActivity activity){return new java.util.HashMap<>();} }''',
    'na4/u.java': '''package na4; public final class u {
        public final Class<?> a,b;
        public u(Class<?> parent,Class<?> front){a=parent;b=front;} }''',
    'na4/i.java': '''package na4; public abstract class i {
        public abstract String Q7(); public abstract u R7(); public abstract Class<?> U7();
        public abstract int P7(); public abstract int b8(); public abstract int T7();
        public abstract void g8(android.content.Context context,android.view.View view,int index);
        public String S7(){return "native-title";}
        public String M7(){return "other";} public int X7(){return 0;}
        public String c8(){return "subtitle";} public boolean N7(){return true;}
    }''',
    'fb4/f.java': '''package fb4; public abstract class f extends na4.i {
        public f(androidx.appcompat.app.AppCompatActivity activity){} public int P7(){return 1;} }''',
    'fb4/ProxyItem.java': '''package fb4; public final class ProxyItem extends f {
        public ProxyItem(androidx.appcompat.app.AppCompatActivity activity){super(activity);fixture.FakeApi.constructed(this);}
        public String Q7(){return null;} public na4.u R7(){return null;} public Class<?> U7(){return null;}
        public int T7(){return 0;} public int b8(){return 0;}
        public void g8(android.content.Context context,android.view.View view,int index){} }''',
    'hb4/g.java': '''package hb4; public final class g {
        public final java.util.HashMap<String,Object> b(androidx.appcompat.app.AppCompatActivity activity){return new java.util.HashMap<>();} }''',
    'com/android/dx/stock/ProxyBuilder.java': '''package com.android.dx.stock;
        public class ProxyBuilder {
        public static int setters,supers; public static java.lang.reflect.Method lastSuper;
        private static final java.util.IdentityHashMap<Object,java.lang.reflect.InvocationHandler> handlers=new java.util.IdentityHashMap<>();
        private final Class<?> base;
        private ProxyBuilder(Class<?> type){base=type;}
        public static ProxyBuilder forClass(Class<?> type){return new ProxyBuilder(type);}
        public ProxyBuilder parentClassLoader(ClassLoader loader){return this;}
        public ProxyBuilder dexCache(java.io.File path){
            String suffix=base==ja4.f.class?"3180":"3220";
            if(!path.getName().equals("nice-setting-item-"+suffix))throw new AssertionError("wrong cache");return this;}
        public ProxyBuilder constructorArgTypes(Class<?>... types){return this;}
        public Class<?> buildProxyClass(){
            if(base==ja4.f.class)return ja4.ProxyItem.class;
            if(base==fb4.f.class)return fb4.ProxyItem.class;
            throw new AssertionError("wrong item class");}
        public static void setInvocationHandler(Object instance,java.lang.reflect.InvocationHandler handler){setters++;handlers.put(instance,handler);}
        public static java.lang.reflect.InvocationHandler getInvocationHandler(Object instance){return handlers.get(instance);}
        public static Object callSuper(Object instance,java.lang.reflect.Method method,Object... args)throws Throwable {
            supers++;lastSuper=method;
            if(java.lang.reflect.Modifier.isAbstract(method.getModifiers()))throw new AssertionError("abstract super");
            try{return method.invoke(instance,args);}catch(java.lang.reflect.InvocationTargetException failure){throw failure.getCause();}
        } }''',
    'io/github/libxposed/api/XposedInterface.java': '''package io.github.libxposed.api;
        public interface XposedInterface {
        enum ExceptionMode { PROTECTIVE }
        interface HookHandle { void unhook(); }
        interface Chain { Object proceed() throws Throwable; Object getThisObject(); Object getArg(int index); }
        interface Interceptor { Object intercept(Chain chain) throws Throwable; }
        interface Builder { Builder setExceptionMode(ExceptionMode mode); HookHandle intercept(Interceptor interceptor); }
        Builder hook(java.lang.reflect.Executable method); }''',
    'fixture/FakeApi.java': '''package fixture;
        import io.github.libxposed.api.XposedInterface;
        public final class FakeApi implements XposedInterface {
        public static FakeApi current; public boolean failUnhook=true; public Runnable duringConstruction;
        public int proceeds,unhookAttempts,attempts,failAt; public static final Object CONSTRUCTED=new Object();
        public final java.util.Map<java.lang.reflect.Executable,Interceptor> callbacks=new java.util.HashMap<>();
        public FakeApi(){current=this;}
        public Builder hook(java.lang.reflect.Executable method){return new Builder(){
            public Builder setExceptionMode(ExceptionMode mode){return this;}
            public HookHandle intercept(Interceptor body){
                if(++attempts==failAt)throw new IllegalStateException("fixture install failure");
                if(callbacks.putIfAbsent(method,body)!=null)throw new AssertionError("duplicate hook");return ()->{
                unhookAttempts++;if(failUnhook)throw new IllegalStateException("fixture unhook failure");callbacks.remove(method);};}
        };}
        public Object fire(java.lang.reflect.Executable method,Object owner,Object[] args,java.util.concurrent.Callable<Object> nativeBody)throws Throwable {
            Interceptor body=callbacks.get(method);if(body==null)return nativeBody.call();
            return body.intercept(new Chain(){public Object proceed()throws Throwable{proceeds++;return nativeBody.call();}
                public Object getThisObject(){return owner;}public Object getArg(int index){return args[index];}});
        }
        public static void constructed(Object instance){
            try { current.fire(instance.getClass().getConstructor(androidx.appcompat.app.AppCompatActivity.class),instance,new Object[0],()->{
                if(current.duringConstruction!=null)current.duringConstruction.run();return CONSTRUCTED;});
            } catch(RuntimeException|Error failure){throw failure;}catch(Throwable failure){throw new AssertionError(failure);}
        } }''',
}
FIXTURES['com/nice/mm/runtime/host/HostTransferAccounts.java'] = '''package com.nice.mm.runtime.host;
    import com.nice.mm.core.host.HostProfile;
    public class HostTransferAccounts implements AutoCloseable {
        public static int requests, active;
        public static HostProfile lastProfile;
        private final HostProfile profile;
        private boolean closed;
        public HostTransferAccounts(android.app.Application app, ClassLoader loader, HostProfile profile) {
            this.profile = profile; active++;
        }
        public void request(android.os.Bundle data){if(closed)throw new AssertionError();lastProfile=profile;requests++;}
        public void close(){if(!closed){closed=true;active--;}}
    }'''
for picker in ('HostGroupMembersPage', 'HostContactPage', 'groupbar.GroupBarPicker'):
    pkg, _, name = ('com.nice.mm.runtime.host.' + picker).rpartition('.')
    FIXTURES[pkg.replace('.', '/') + '/' + name + '.java'] = f'''package {pkg};
        import com.nice.mm.core.host.HostProfile;
        public class {name} implements AutoCloseable {{
            public static HostProfile lastProfile; public static int requests,active;
            private boolean closed;
            public {name}(ClassLoader loader,HostProfile profile){{lastProfile=profile;active++;}}
            public void request(android.os.Bundle data){{if(closed)throw new AssertionError();requests++;}}
            public void close(){{if(!closed){{closed=true;active--;}}}}
        }}'''


def run():
    with tempfile.TemporaryDirectory(prefix='nice-settings-entry-') as temporary:
        work = Path(temporary)
        sources = [ROOT / 'runtime/src/main/java/com/nice/mm/runtime/entry/SettingsEntry.java',
                   ROOT / 'runtime/src/main/java/com/nice/mm/runtime/config/ContactDirectoryProtocol.java',
                   ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java',
                   ROOT / 'core/src/main/java/com/nice/mm/core/host/HostProfile.java',
                   ROOT / 'core/src/main/java/com/nice/mm/core/host/HostIdentity.java',
                   ROOT / 'core/src/main/java/com/nice/mm/core/host/HostBuildInfo.java',
                   ROOT / 'core/src/main/java/com/nice/mm/core/host/versions/HostFamilies.java',
                   ROOT / 'core/src/main/java/com/nice/mm/core/host/HostCapability.java',
                   ROOT / 'core/src/main/java/com/nice/mm/core/feature/FeatureEnvironment.java',
                   ROOT / 'core/src/main/java/com/nice/mm/core/lifecycle/ResourceScope.java',
                   ROOT / 'core/src/main/java/com/nice/mm/core/lifecycle/DeferredCleanup.java',
                   ROOT / 'scripts/fixtures/host-adaptation/SettingsEntryLateChecks.java']
        for name, text in FIXTURES.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            sources.append(path)
        subprocess.run(['javac', '--release', '17', '-d', str(work), *map(str, sources)], check=True)
        subprocess.run(['java', '-Dnice.entry.cache=' + str(work / 'cache'), '-cp', str(work),
                        'fixture.SettingsEntryLateChecks'], check=True, timeout=30)


if __name__ == '__main__':
    run()
