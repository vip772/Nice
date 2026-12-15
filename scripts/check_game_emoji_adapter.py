"""Small game-adapter contract regression; real core/adapter, explicit Android/DEX boundary doubles.
No Gradle, APK, full SDK compilation or device/ART acceptance.
"""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
FIXTURES = {
    'android/app/Application.java': '''package android.app; public class Application {
        public ClassLoader getClassLoader(){return getClass().getClassLoader();} }''',
    'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;
        public final class HostEnvironment { public static void requireWorker(){} }''',
    'com/nice/mm/runtime/host/HostDomains.java': '''package com.nice.mm.runtime.host;
        public final class HostDomains {
        public static final com.nice.mm.core.host.CapabilityKey<com.nice.mm.core.host.DexLocator> DEX =
        new com.nice.mm.core.host.CapabilityKey<>("host.dex.v1",com.nice.mm.core.host.DexLocator.class); }''',
    'com/tencent/mm/storage/emotion/Base.java': '''package com.tencent.mm.storage.emotion;
        public class Base {
        public String field_md5,field_content,field_name,field_svrid,field_groupId,field_designerID,field_thumbUrl;
        public int field_size,field_catalog,field_reserved3,field_reserved4,field_source; }''',
    'com/tencent/mm/storage/emotion/EmojiInfo.java': '''package com.tencent.mm.storage.emotion;
        public final class EmojiInfo extends Base {}''',
    'com/tencent/mm/storage/e9.java': 'package com.tencent.mm.storage; public final class e9 {}',
    'com/tencent/mm/plugin/msg/MsgIdTalker.java': 'package com.tencent.mm.plugin.msg; public final class MsgIdTalker {}',
    'p95/d.java': 'package p95; public interface d {}',
    'com/tencent/mm/feature/emoji/b0.java': '''package com.tencent.mm.feature.emoji;
        public class b0 {
        public void sj(String t,com.tencent.mm.storage.emotion.EmojiInfo e,com.tencent.mm.storage.e9 m,
            com.tencent.mm.plugin.msg.MsgIdTalker i,p95.d d,int f){}
        public void sj(String t,com.tencent.mm.storage.emotion.EmojiInfo e){}
        public static void other(String t,com.tencent.mm.storage.emotion.EmojiInfo e,com.tencent.mm.storage.e9 m,
            com.tencent.mm.plugin.msg.MsgIdTalker i,p95.d d,int f){} }''',
}


def run():
    with tempfile.TemporaryDirectory(prefix='nice-game-adapter-') as temporary:
        work = Path(temporary)
        sources = list((ROOT / 'core/src/main/java').rglob('*.java'))
        sources.extend(ROOT / 'runtime/src/main/java/com/nice/mm/runtime' / name for name in (
            'SharedGameEmojiTargets.java', 'host/gameemoji/GameEmojiHost.java',
            'host/gameemoji/GameEmojiReplay.java', 'host/versions/v8080/GameEmojiDispatch.java',
            'host/versions/v8078/GameEmojiAdapter.java'))
        for name, text in FIXTURES.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            sources.append(path)
        sources.append(ROOT / 'scripts/fixtures/host-adaptation/GameEmojiAdapterChecks.java')
        subprocess.run(['javac', '--release', '17', '-d', str(work), *map(str, sources)], check=True)
        subprocess.run(['java', '-cp', str(work), 'com.nice.mm.runtime.GameEmojiAdapterChecks'], check=True, timeout=30)


if __name__ == '__main__':
    run()
