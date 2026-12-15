"""Run exact chat-name and beforetransfer shared-hook JVM doubles without Gradle/APK."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
FIXTURE = ROOT / "scripts/fixtures/real_name_tail/ChatNameSharingChecks.java"

HOST = {
    "com/tencent/mm/ui/chatting/viewitems/h0.java": """
package com.tencent.mm.ui.chatting.viewitems;
public class h0 {}
""",
    "com/tencent/mm/ui/chatting/viewitems/b0.java": """
package com.tencent.mm.ui.chatting.viewitems;
public class b0 {
    public void p(h0 holder, gk5.d chat, com.tencent.mm.storage.e9 message, String member) {}
    public void p(h0 holder, wk5.d chat, com.tencent.mm.storage.f9 message, String member) {}
    public void p(h0 holder, wk5.d chat, com.tencent.mm.storage.e9 message, String member) {}
    public void o(h0 holder, gk5.d chat, String member, com.tencent.mm.storage.e9 message) {}
}
""",
    "wk5/d.java": "package wk5; public class d {}",
    "com/tencent/mm/storage/f9.java": "package com.tencent.mm.storage; public class f9 {}",
    "com/tencent/mm/ui/chatting/component/v2.java": """
package com.tencent.mm.ui.chatting.component;
public class v2 { public void w0() {} public void w0(boolean other) {} }
""",
    "gk5/d.java": """
package gk5;
public class d {}
""",
    "com/tencent/mm/storage/e9.java": """
package com.tencent.mm.storage;
public class e9 {}
""",
    "com/tencent/mm/ui/chatting/component/q2.java": """
package com.tencent.mm.ui.chatting.component;
public class q2 { public void w0() {} }
""",
    "com/tencent/mm/network/y0.java": """
package com.tencent.mm.network;
public class y0 {}
""",
    "com/tencent/mm/plugin/remittance/model/i.java": """
package com.tencent.mm.plugin.remittance.model;
public class i {
    public void H(int a, int b, int c, String text, com.tencent.mm.network.y0 request, byte[] bytes) {}
    public void I(com.tencent.mm.network.y0 request) {}
}
""",
}

with tempfile.TemporaryDirectory(prefix="nice-chat-name-sharing-") as temporary:
    work = Path(temporary)
    generated = []
    for relative, content in HOST.items():
        path = work / "src" / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content.strip() + "\n", encoding="utf-8")
        generated.append(path)
    classes = work / "classes"
    classes.mkdir()
    core = sorted((ROOT / "core/src/main/java").rglob("*.java"))
    subprocess.run(
        ["javac", "--release", "17", "-Xlint:all,-try", "-Werror", "-d", str(classes),
         *map(str, core), str(ROOT / "runtime/src/main/java/com/nice/mm/runtime/SharedChatBindings.java"),
          str(ROOT / "runtime/src/main/java/com/nice/mm/runtime/SharedChatNameBindings.java"),
         str(ROOT / "runtime/src/main/java/com/nice/mm/runtime/SharedBeforeTransferQueries.java"),
         str(FIXTURE), *map(str, generated)],
        check=True,
        timeout=120,
    )
    subprocess.run(
        ["java", "-ea", "-cp", str(classes), "com.nice.mm.runtime.ChatNameSharingChecks"],
        check=True,
        timeout=120,
    )
print("PASS exact chat-name/beforetransfer shared-adapter checks; no SDK/ART/device evidence")
