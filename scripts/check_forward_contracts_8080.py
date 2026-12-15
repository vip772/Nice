"""Exercise exact single/multi menu metadata and captured-list resolver for both builds.
ForwardHost is an explicit boundary double; this does not admit the full forward feature.
"""
from pathlib import Path
import json
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
META = json.loads(Path('/tmp/nice-wechat8080-sdk-final/validation.json').read_text())
DEPS = META['dependencies']
LIBS = ':'.join(map(str, Path('/tmp/pl-kotlin-libs').glob('*.jar')))
HOST = ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/forward'
for modern in (False, True):
    version = 'V8080_3220' if modern else 'V8078_3180'
    menu = 'ak5.h4' if modern else 'kj5.i4'
    create, click, link, component = ('u5', 'v5', 't5', 'j5') if modern else ('m5', 'n5', 'l5', 'b5')
    message = 'f9' if modern else 'e9'
    fixtures = {
        'com/nice/mm/core/feature/FeatureContext.java': 'package com.nice.mm.core.feature;public class FeatureContext {}',
        menu.replace('.', '/') + '.java': f'package {menu.split(".")[0]}; public class {menu.split(".")[1]} {{}}',
        'com/tencent/mm/ui/chatting/viewitems/o0.java': f'''package com.tencent.mm.ui.chatting.viewitems;public class o0{{
            public void a({menu} m,android.view.View v,android.view.ContextMenu.ContextMenuInfo i){{}}}}''',
        'com/tencent/mm/ui/chatting/viewitems/r0.java': '''package com.tencent.mm.ui.chatting.viewitems;public class r0{
            public void onMMMenuItemSelected(android.view.MenuItem m,int i){}}''',
        'com/tencent/mm/ui/chatting/component/' + create + '.java': f'''package com.tencent.mm.ui.chatting.component;
            public class {create}{{public void onCreateMMMenu({menu} m){{}}}}''',
        'com/tencent/mm/ui/chatting/component/' + component + '.java': f'''package com.tencent.mm.ui.chatting.component;
            public class {component}{{public void v0(){{}}}}''',
        'com/tencent/mm/ui/chatting/component/' + link + '.java': f'''package com.tencent.mm.ui.chatting.component;
            public class {link}{{public {component} d;}}''',
        'com/tencent/mm/ui/chatting/component/' + click + '.java': f'''package com.tencent.mm.ui.chatting.component;
            public class {click}{{public java.util.List d;public {link} g;
            public void onMMMenuItemSelected(android.view.MenuItem m,int i){{}}}}''',
        'com/tencent/mm/storage/' + message + '.java': f'''package com.tencent.mm.storage;public class {message}{{
            public long field_msgId,field_createTime;public int field_type;public String field_talker;}}''',
        'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;
            public class HostEnvironment{public static void requireWorker(){}}''',
    }
    driver = f'''package com.nice.mm.runtime.host.forward;
        import com.nice.mm.core.host.HostProfile;import java.util.*;
        import com.tencent.mm.ui.chatting.component.*;import com.tencent.mm.storage.{message};
        public class MenuChecks{{static int checks;static void check(boolean b){{checks++;if(!b)throw new AssertionError("check "+checks);}}
        public static void main(String[] args)throws Exception{{
            var context=new com.nice.mm.core.feature.FeatureContext();
            var host=new ForwardHost(HostProfile.{version},MenuChecks.class.getClassLoader());
            var single=new SingleMessageMenuLocator(host);var multi=new MultiSelectMessageMenuLocator(host);
            kotlin.jvm.functions.Function2<String,Throwable,kotlin.Unit> log=(s,t)->kotlin.Unit.INSTANCE;
            check(single.menuCreateMethods(context,log).get(0).getParameterTypes()[0]=={menu}.class);
            check(single.menuClickMethods(context,log).size()==1);
            check(multi.menuCreateMethod(context,log).getDeclaringClass()=={create}.class);
            var callback=multi.menuClickMethod(context,log);check(callback.getDeclaringClass()=={click}.class);
            check(multi.multiSelectExitMethod(context,callback,log).getDeclaringClass()=={component}.class);
            var resolver=new MultiSelectMessageResolver(host);var root=new {click}();root.g=new {link}();root.g.d=new {component}();
            check(resolver.component(root,{component}.class)==root.g.d);check(resolver.component(root,String.class)==null);
            check(resolver.resolve(new Object()).isEmpty());root.d=List.of();check(resolver.resolve(root).isEmpty());
            for(int cycle=0;cycle<40;cycle++){{
                var first=new {message}();first.field_msgId=cycle+1;first.field_talker="room@chatroom";first.field_type=1;first.field_createTime=100;
                var second=new {message}();second.field_msgId=cycle+101;second.field_talker="room@chatroom";second.field_type=34;
                root.d=List.of(first,second);check(resolver.resolve(root).equals(root.d));var captured=resolver.captureForward(root);
                check(captured.size()==2&&captured.get(0).getMessage()==first&&captured.get(1).getId()==second.field_msgId);
                check(resolver.isCurrent(captured.get(0)));first.field_msgId++;check(!resolver.isCurrent(captured.get(0)));
                root.d=Arrays.asList(second,null);check(resolver.resolve(root).isEmpty());
                root.d=List.of(new Object());check(resolver.resolve(root).isEmpty());
                second.field_msgId=0;root.d=List.of(second);check(resolver.resolve(root).isEmpty());
                second.field_msgId=1;root.d=Collections.nCopies(256,second);check(resolver.resolve(root).size()==256);
                root.d=Collections.nCopies(257,second);check(resolver.resolve(root).isEmpty());
            }}
            System.out.println("PASS {version} exact single/multi menu endpoints and captured-list identity/order/40 cycles/256 limit: "+checks+" assertions; ForwardHost boundary double");
        }}}}'''
    with tempfile.TemporaryDirectory(prefix='nice-forward-contracts-') as temp:
        work = Path(temp)
        java = []
        for name, text in fixtures.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            java.append(path)
        stub = work / 'ForwardHost.kt'
        stub.write_text('''package com.nice.mm.runtime.host.forward
internal class ForwardHost(val profile: com.nice.mm.core.host.HostProfile, loader: ClassLoader) {
    val targets = ForwardTargets(null, loader)
}
''')
        # ForwardTargets does not use its context; its boundary permits null only in this test copy.
        targets = work / 'ForwardTargets.kt'
        targets.write_text((HOST / 'ForwardTargets.kt').read_text().replace('context: com.nice.mm.core.feature.FeatureContext,', 'context: com.nice.mm.core.feature.FeatureContext?,'))
        cp = ':'.join([str(work), META['classes_dir'], *DEPS])
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), *map(str, java)], check=True)
        kotlin = [stub, targets, *[HOST / name for name in ('SingleMessageMenuLocator.kt', 'MultiSelectMessageMenuLocator.kt', 'MultiSelectMessageResolver.kt')]]
        subprocess.run(['java', '-Xmx384m', '-cp', LIBS, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-classpath', cp, '-d', str(work), *map(str, kotlin)], check=True)
        path = work / 'MenuChecks.java'
        path.write_text(driver)
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), str(path)], check=True)
        subprocess.run(['java', '-cp', cp, 'com.nice.mm.runtime.host.forward.MenuChecks'], check=True, timeout=30)
