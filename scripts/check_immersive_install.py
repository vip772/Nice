"""Native 3180 declaration-driven install/quotas. JVM bodies are doubles, never an ART or pixel test."""
from pathlib import Path
import hashlib
import json
import os
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
fixture_root = root / 'scripts/fixtures/immersive'
inventory_path = root / 'docs/evidence/home-side/immersive-install/host-3180-declarations.json'
inventory = json.loads(inventory_path.read_text())
for path, digest in {(item['dex'], item['sha256']) for item in inventory}:
    assert hashlib.sha256(Path(path).read_bytes()).hexdigest() == digest, path
assert len(inventory) == 82
assert any(item['class'] == 'Lcom/tencent/mm/plugin/taskbar/ui/b0;' and
           any(m['name'] == '<init>' for m in item['methods']) for item in inventory)
print('PASS retained 3180 DEX hashes and 82 native class declarations, including taskbar constructors', flush=True)
# The dynamically found contacts dispatch is inherited all the way to platform ViewGroup.
# ConversationRecyclerView has its own override and must not be mistaken for that target.
by_class = {item['class']: item for item in inventory}
for child, parent in (
        ('Lcom/tencent/mm/view/recyclerview/WxRecyclerView;', 'Lcom/tencent/mm/view/x2c/X2CRecyclerView;'),
        ('Lcom/tencent/mm/view/x2c/X2CRecyclerView;', 'Landroidx/recyclerview/widget/RecyclerView;'),
        ('Landroidx/recyclerview/widget/RecyclerView;', 'Landroid/view/ViewGroup;')):
    assert by_class[child]['super'] == parent
    assert not any(m['name'] == 'dispatchTouchEvent' and m['signature'] == '(Landroid/view/MotionEvent;)Z'
                   for m in by_class[child]['methods'])
conversation = by_class['Lcom/tencent/mm/ui/conversation/recycler/ConversationRecyclerView;']
assert conversation['super'] == 'Lcom/tencent/mm/view/recyclerview/WxRecyclerView;'
assert any(m['name'] == 'dispatchTouchEvent' and m['signature'] == '(Landroid/view/MotionEvent;)Z'
           for m in conversation['methods'])
print('PASS actual contacts inherited ViewGroup dispatch and separate conversation override identities', flush=True)

chat_contracts = json.loads((root / 'docs/evidence/home-side/immersive-runtime/chat-3180-contracts.json').read_text())
assert {(c['class'], c['name'], c['signature']) for c in chat_contracts} == {
    ('Lcom/tencent/mm/ui/chatting/ChattingUIFragment;', 'a1', '()V'),
    ('Lcom/tencent/mm/ui/chatting/ChattingUIFragment;', 'c1', '()V'),
    ('Lcom/tencent/mm/ui/chatting/component/v2;', 'y0', '()V'),
}
for item in chat_contracts:
    assert hashlib.sha256(Path(item['dex']).read_bytes()).hexdigest() == item['sha256']
    assert item['flags'] & 1 and not item['flags'] & (8 | 1024)
print('PASS retained 3180 precise chat enter/exit/background signatures and DEX digests', flush=True)



def run(work):
    sdk = work / 'sdk'
    # Compile current production inputs every run; directory existence is not freshness evidence.
    environment = dict(os.environ, NICE_HOME_WORK=str(work))
    subprocess.run(['python3', str(root / 'scripts/check_home_extension.py')], env=environment, check=True)
    platform = work / 'immersive-platform'
    native = work / 'immersive-native'
    tests = work / 'immersive-tests'
    platform_sources = []
    # Fill actual Android signatures omitted by the broad suite's minimal doubles.
    additions = {
        'android/view/View.java': [
            'public void setBackgroundDrawable(android.graphics.drawable.Drawable value) {}',
            'public void setBackgroundColor(int value) {}',
            'protected void onLayout(boolean changed, int l, int t, int r, int b) {}',
            'protected void onMeasure(int w, int h) {}',
            'public boolean dispatchTouchEvent(android.view.MotionEvent event) { return true; }'],
        'android/widget/ImageView.java': ['public void setImageBitmap(android.graphics.Bitmap value) {}'],
        'android/app/Activity.java': [
            'protected void onCreate(android.os.Bundle value) {}',
            'protected void onDestroy() {}',
            'public void onWindowFocusChanged(boolean value) {}'],
        'android/content/ContentResolver.java': [
            'public java.io.InputStream openInputStream(android.net.Uri uri) { return null; }'],
    }
    import re
    for name, methods in additions.items():
        text = (work / 'fixtures' / name).read_text()
        for declaration in methods:
            name_match = re.search(r' (\w+)\(', declaration).group(1)
            if re.search(r'\b' + name_match + r'\s*\(', text):
                continue
            end = text.rfind('}')
            text = text[:end] + declaration + text[end:]
        path = platform / 'source' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        platform_sources.append(path)
    path = platform / 'source/android/net/Uri.java'
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text('''package android.net;
public class Uri {
    public static Uri parse(String value) { return new Uri(); }
    public Builder buildUpon() { return new Builder(); }
    public static final class Builder {
        public Builder path(String value) { return this; }
        public Builder appendPath(String value) { return this; }
        public Uri build() { return new Uri(); }
    }
}
''')
    platform_sources.append(path)
    android = Path('/usr/lib/android-sdk/platforms/android-36/android.jar')
    api = Path('/tmp/nice-stage2/api102.jar')
    kotlin = Path('/tmp/pl-kotlin-libs/kotlin-stdlib-2.4.0.jar')
    json_jar = Path(os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar'))
    cp = ':'.join(map(str, [work, sdk, api, kotlin, json_jar, android]))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(platform), *map(str, platform_sources)], check=True)
    generator = fixture_root / 'ImmersiveNativeFixtures.java'
    exports = 'java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED'
    subprocess.run(['javac', '--add-exports', exports, '-cp', cp, '-d', str(tests), str(generator)], check=True)
    subprocess.run(['java', '--add-exports', exports, '-cp', str(tests) + ':' + str(platform) + ':' + cp,
                    'ImmersiveNativeFixtures', str(inventory_path), str(native)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(tests),
                    str(fixture_root / 'ImmersiveInstallRegressionChecks.java')], check=True)
    runtime_cp = ':'.join(map(str, [native, platform, tests])) + ':' + cp
    subprocess.run(['java', '-Dnice.install.source=' + str(root / 'scripts/check_custom_balance.py'),
                    '-Dnice.install.files=' + str(work / 'immersive-host-files'), '-cp', runtime_cp,
                    'com.nice.mm.runtime.ImmersiveInstallRegressionChecks'], check=True, timeout=120)



    # Functional Android bodies let the production renderer read real generated PNG bytes,
    # while host declarations and native Hook execution remain explicit JVM fixtures.
    from immersive_runtime_fixtures import extend
    sources = {}
    for path in (work / 'fixtures').rglob('*.java'):
        sources[str(path.relative_to(work / 'fixtures'))] = path.read_text()
    functional = work / 'immersive-functional'
    paths = []
    for name, text in extend(sources).items():
        if text == sources.get(name):
            continue
        path = functional / 'sources' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(str(path))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(functional), *paths], check=True)
    functional_cp = ':'.join(map(str, [functional, tests, work, native, sdk, api, kotlin, json_jar, android]))
    subprocess.run(['javac', '--release', '17', '-cp', functional_cp, '-d', str(tests),
                    str(fixture_root / 'ImmersiveRuntimeRegressionChecks.java'),
                    str(fixture_root / 'ImmersiveWindowOwnershipChecks.java'),
                    str(fixture_root / 'ImmersiveBackgroundResumeChecks.java'),
                    str(fixture_root / 'ViewGroupTouchSharingChecks.java')], check=True)
    subprocess.run(['java', '-Djava.awt.headless=true', '-Dnice.install.source=' + str(root / 'scripts/check_custom_balance.py'),
                    '-Dnice.install.files=' + str(work / 'immersive-runtime-files'), '-cp', functional_cp,
                    'com.nice.mm.runtime.ImmersiveRuntimeRegressionChecks'], check=True, timeout=120)
    subprocess.run(['java', '-cp', functional_cp,
                    'com.nice.mm.runtime.ViewGroupTouchSharingChecks'], check=True, timeout=30)
    subprocess.run(['java', '-Djava.awt.headless=true', '-Dnice.install.source=' + str(root / 'scripts/check_custom_balance.py'),
                    '-Dnice.install.files=' + str(work / 'immersive-resume-files'), '-cp', functional_cp,
                    'com.nice.mm.runtime.ImmersiveBackgroundResumeChecks'], check=True, timeout=120)


if os.environ.get('NICE_HOME_WORK'):
    work = Path(os.environ['NICE_HOME_WORK'])
    work.mkdir(parents=True, exist_ok=True)
    run(work)
else:
    with tempfile.TemporaryDirectory(prefix='nice-immersive-install-') as temporary:
        run(Path(temporary))
