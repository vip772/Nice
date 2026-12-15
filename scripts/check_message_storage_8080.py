"""Actual MessageStorage reflection with exact 3180/3220 service boundaries."""
from pathlib import Path
import subprocess
import tempfile
root = Path(__file__).resolve().parents[1]
for modern in (False, True):
    contract = 'gp3' if modern else 'tn3'
    kernel = 'zp0' if modern else 'gp0'
    base = 'eq0' if modern else 'lp0'
    storage = 'g9' if modern else 'f9'
    getter = 'Oj' if modern else 'lj'
    profile = 'V8080_3220' if modern else 'V8078_3180'
    fixtures = {
      base+'/a.java': f'package {base}; public interface a {{}}',
      contract+'/c4.java': f'package {contract}; public interface c4 extends {base}.a {{}}',
      'com/tencent/mm/storage/'+storage+'.java': f'package com.tencent.mm.storage;public class {storage} {{}}',
      'com/tencent/mm/plugin/messenger/foundation/h2.java': f'''package com.tencent.mm.plugin.messenger.foundation;
       public class h2 implements {contract}.c4 {{public static boolean empty;public static int calls;
       public com.tencent.mm.storage.{storage} {getter}(){{calls++;return empty?null:new com.tencent.mm.storage.{storage}();}}}}''',
      kernel+'/j1.java': f'''package {kernel};public class j1 {{public static boolean empty;public static int calls;public static Class<?> key;
       public static {base}.a v(Class<?> type) {{calls++;key=type;return empty?null:new com.tencent.mm.plugin.messenger.foundation.h2();}}}}''',
      'Checks.java': f'''import com.nice.mm.runtime.platform.MessageStorage;import com.nice.mm.core.host.HostProfile;
       public class Checks {{static void check(boolean v){{if(!v)throw new AssertionError();}}
       public static void main(String[] a)throws Exception {{var loader=Checks.class.getClassLoader();var store=new MessageStorage(loader,HostProfile.{profile});
       check(store.get() instanceof com.tencent.mm.storage.{storage});check(store.get() instanceof com.tencent.mm.storage.{storage});
       check({kernel}.j1.calls==2&&{kernel}.j1.key=={contract}.c4.class&&com.tencent.mm.plugin.messenger.foundation.h2.calls==2);
       {kernel}.j1.empty=true;try{{store.get();throw new AssertionError();}}catch(IllegalStateException expected){{}}
       {kernel}.j1.empty=false;com.tencent.mm.plugin.messenger.foundation.h2.empty=true;
       try{{store.get();throw new AssertionError();}}catch(IllegalStateException expected){{}}
       try{{new MessageStorage(loader,HostProfile.UNKNOWN);throw new AssertionError();}}catch(UnsupportedOperationException expected){{}}
       System.out.println("PASS {profile} actual storage profile, exact service key, fresh lookup, null service/storage and unknown profile rejection");}}}}'''
    }
    with tempfile.TemporaryDirectory(prefix='nice-message-storage8080-') as temp:
        out = Path(temp)
        java = []
        for name, text in fixtures.items():
            path = out / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            java.append(path)
        java += list((root / 'core/src/main/java').rglob('*.java'))
        java += [root / 'runtime/src/main/java/com/nice/mm/runtime/platform/MessageStorage.java']
        subprocess.run(['javac', '--release', '17', '-d', temp, *map(str, java)], check=True, timeout=90)
        subprocess.run(['java', '-cp', temp, 'Checks'], check=True, timeout=30)
