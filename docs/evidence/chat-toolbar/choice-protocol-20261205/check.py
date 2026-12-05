"""Real toolbar choice Activity/HostSession/model checks with explicit Android/Compose doubles.
No Binder, task scheduling, Compose rendering or on-device acceptance is simulated.
"""
from pathlib import Path
import ast
import json
import subprocess
import xml.etree.ElementTree as ET

root = Path('/root/Nice')
work = Path(__file__).resolve().parent
app = root / 'app/src/main/java/com/nice/mm'
source = ast.parse((root / 'scripts/check_choice_ui.py').read_text())
fixtures = {}
for node in source.body:
    if isinstance(node, ast.Assign) and len(node.targets) == 1 and isinstance(node.targets[0], ast.Name):
        if node.targets[0].id in ('java', 'kotlin'):
            fixtures[node.targets[0].id] = ast.literal_eval(node.value)
java, kotlin = fixtures['java'], fixtures['kotlin']
java['android/content/Intent.java'] = java['android/content/Intent.java'].replace(
    'public int getIntExtra(',
    'public byte[] getByteArrayExtra(String k){return (byte[])values.get(k);}public int getIntExtra('
)
kotlin['Overlay.kt'] = '''package com.nice.mm.ui.choice
internal fun CapsuleChoiceOverlay(choices: List<CapsuleChoice>, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
 com.nice.mm.ChoiceUiChecks.renders++
 com.nice.mm.ChoiceUiChecks.options = choices
 com.nice.mm.ChoiceUiChecks.select = onSelect
 com.nice.mm.ChoiceUiChecks.cancel = onDismiss
}
'''
kotlin['Checks.kt'] = r'''package com.nice.mm
import android.content.Intent
import android.os.*
import com.nice.mm.core.feature.ChatToolbarSettings as S
import com.nice.mm.ui.choice.*

internal object ChoiceUiChecks {
 var options = emptyList<CapsuleChoice>()
 var select: (Int) -> Unit = {}
 var cancel: () -> Unit = {}
 var back: () -> Unit = {}
 var renders = 0
 class Reply : ResultReceiver(null) {
  val values = mutableListOf<Int>()
  var dismiss: ResultReceiver? = null
  var handshakes = 0
  var page: android.app.Activity? = null
  var dismissImmediately = false
  override fun onReceiveResult(code: Int, data: Bundle?) {
   if (code == -2) {
    handshakes++
    dismiss = data?.getParcelable("dismiss")
    check(dismiss != null)
    if (dismissImmediately) dismiss!!.send(0, null)
   } else {
    check(page?.isFinishing != false) { "Must close before returning a result" }
    check(data == null) { "Do not return a duplicate payload" }
    values += code
   }
  }
 }
 fun payload(vararg lines: String) = S.saveQuickReplies(lines.toList()).toByteArray(Charsets.UTF_8)
 fun launch(data: Any?, binder: Binder? = Binder(), response: Reply = Reply()): Pair<ChatToolbarChoiceActivity, Reply> {
  options = emptyList(); renders = 0
  val page = ChatToolbarChoiceActivity()
  response.page = page
  page.intent = Intent().putExtra("chat_toolbar_replies", data).putExtra("chat_toolbar_choice", response).also {
   if (binder != null) it.extras.putBinder(HostSession.EXTRA, binder)
  }
  page.onCreate(null)
  return page to response
 }
 fun expectCancelled(data: Any?, binder: Binder? = Binder()) {
  val (page, reply) = launch(data, binder)
  Handler.drain()
  check(page.isFinishing && reply.handshakes == 0 && reply.values == listOf(-1))
  check(renders == 0)
  page.onDestroy(); Handler.drain(); check(reply.values == listOf(-1))
 }
 @JvmStatic fun main(args: Array<String>) {
  val duplicateJson = "[\"  Alpha  \",\"Alpha\",\"\",\"Beta😀\"]".toByteArray(Charsets.UTF_8)
  val expected = listOf("Alpha", "Alpha", "Beta😀")
  for (index in expected.indices) {
   val (page, reply) = launch(duplicateJson)
   check(reply.handshakes == 1 && renders == 1)
   check(options.map { it.value } == expected.indices.toList())
   check(options.map { it.label } == expected)
   val click = select
   click(index); click(index); cancel(); reply.dismiss!!.send(0, null)
   check(reply.values.isEmpty())
   page.onDestroy(); Handler.drain()
   check(reply.values == listOf(index))
   click(index); Handler.drain(); check(reply.values == listOf(index))
  }
  val fullText = "完整回复😀".repeat(2000)
  val (longPage, longReply) = launch(payload(fullText)); check(options.single().label == fullText)
  select(0); longPage.onDestroy(); Handler.drain(); check(longReply.values == listOf(0))
  val all = (0 until S.MAX_QUICK_REPLIES).map { "回复$it" }
  val (manyPage, manyReply) = launch(S.saveQuickReplies(all).toByteArray(Charsets.UTF_8))
  check(options.map { it.label } == all && options.last().value == 255)
  check(options.map { it.containerArgb }.distinct().size == 6)
  check(options[0].containerArgb == CapsuleChoices.mention[0].containerArgb)
  check(options[6].containerArgb == options[0].containerArgb)
  select(255); manyPage.onDestroy(); Handler.drain(); check(manyReply.values == listOf(255))
  println("PASS duplicate-preserving indices, complete Unicode/long labels, 256 options and existing six-color palette")

  for (action in 0..5) {
   val (page, reply) = launch(payload("a", "b"))
   val click = select
   when (action) {
    0 -> cancel()
    1 -> back()
    2 -> reply.dismiss!!.send(0, null)
    3 -> { page.finish(); page.onDestroy() }
    4 -> click(-2)
    else -> click(2)
   }
   click(0); Handler.drain(); page.onDestroy(); Handler.drain()
   check(reply.values == listOf(-1))
  }
  for (route in 0..3) {
   val token = Binder()
   val (page, reply) = launch(payload("a", "b"), token)
   token.die()
   when (route) {
    0 -> select(1)
    1 -> page.onResume()
    2 -> check(page.dispatchTouchEvent(android.view.MotionEvent()))
    else -> check(page.dispatchKeyEvent(android.view.KeyEvent()))
   }
   Handler.drain(); page.onDestroy(); Handler.drain()
   check(page.isFinishing && reply.values == listOf(-1))
  }
  expectCancelled(payload("a"), null)
  expectCancelled(payload("a"), Binder().also { it.die() })
  val immediate = Reply().also { it.dismissImmediately = true }
  val (immediatePage, immediateReply) = launch(payload("a"), response = immediate)
  Handler.drain(); check(renders == 0 && immediateReply.values == listOf(-1)); immediatePage.onDestroy()
  val (old, recreatedReply) = launch(payload("a", "b"))
  val stale = select
  old.onDestroy(); stale(0); Handler.drain(); check(recreatedReply.values.isEmpty())
  val (replacement, sameReply) = launch(payload("a", "b"), response = recreatedReply)
  select(1); replacement.onDestroy(); Handler.drain(); check(sameReply.values == listOf(1))
  Handler.rejecting = true
  val (refused, refusedReply) = launch(payload("a")); select(0)
  check(refused.isFinishing && refusedReply.values == listOf(0)); refused.onDestroy()
  Handler.rejecting = false
  println("PASS blank/back/remote/destroy/range cancellation, missing/dead host, touch/key/resume guards, recreation, late callbacks and post refusal")

  val invalid = listOf<Any?>(
   null, "wrong wire type", byteArrayOf(), ByteArray(S.MAX_QUICK_REPLIES_JSON_BYTES + 1),
   "[]".toByteArray(), "[\"\"]".toByteArray(), "[\"x\"".toByteArray(),
   byteArrayOf(0x5b, 0x22, 0xc3.toByte(), 0x28, 0x22, 0x5d),
   ("[\"" + "x".repeat(S.MAX_REPLY_CHARS + 1) + "\"]").toByteArray(),
   ("[" + List(S.MAX_QUICK_REPLIES + 1) { "\"x\"" }.joinToString(",") + "]").toByteArray(),
  )
  invalid.forEach { expectCancelled(it) }
  val maximumJson = "[" + (List(15) { "\"" + "x".repeat(S.MAX_REPLY_CHARS) + "\"" } +
   ("\"" + "z".repeat(S.MAX_REPLY_CHARS - 49) + "\"")).joinToString(",") + "]"
  val maximum = maximumJson.toByteArray(Charsets.UTF_8)
  check(maximum.size == S.MAX_QUICK_REPLIES_JSON_BYTES)
  val (maximumPage, maximumReply) = launch(maximum)
  check(options.size == 16 && options.first().label.length == S.MAX_REPLY_CHARS)
  select(15); maximumPage.onDestroy(); Handler.drain(); check(maximumReply.values == listOf(15))
  expectCancelled(maximum + byteArrayOf(32))
  val missingReceiver = ChatToolbarChoiceActivity()
  missingReceiver.intent = Intent().putExtra("chat_toolbar_replies", payload("x"))
  missingReceiver.onCreate(null); check(missingReceiver.isFinishing); missingReceiver.onDestroy()
  println("PASS strict UTF-8/wire/JSON validation, empty/over-count/over-length rejection, exact 512KiB admission and one-byte overflow cancellation")
 }
}
'''

sources = []
for name, text in java.items():
    path = work / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)
    sources.append(path)
sources.extend([app / 'HostSession.java', *[root / 'core/src/main/java/com/nice/mm/core' / name for name in (
    'feature/GameEmojiResults.java', 'feature/ChatToolbarSettings.java', 'config/SettingKey.java', 'config/BackupPolicy.java'
)]])
inputs = {p: p.read_bytes() for p in sources if p.is_relative_to(root)}
output = work / 'classes'
output.mkdir(exist_ok=True)
subprocess.run(['javac', '--release', '17', '-d', str(output), *map(str, sources)], check=True)
sources = []
for name, text in kotlin.items():
    path = work / name
    path.write_text(text)
    sources.append(path)
sources.extend([app / 'ui/choice/CapsuleChoices.kt', app / 'ChatToolbarChoiceActivity.kt'])
inputs.update({p: p.read_bytes() for p in sources if p.is_relative_to(root)})
libs = Path('/tmp/pl-kotlin-libs')
cp = ':'.join(map(str, [output, libs / 'kotlin-stdlib-2.4.0.jar']))
subprocess.run(['java', '-Xmx384m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
                '-classpath', cp, '-d', str(output), *map(str, sources)], check=True)
result = subprocess.run(['java', '-cp', cp, 'com.nice.mm.ChoiceUiChecks'], check=True, capture_output=True, text=True)
print(result.stdout, end='')
(work / 'results.log').write_text(result.stdout + result.stderr)
manifest = ET.parse(root / 'app/src/main/AndroidManifest.xml')
android = '{http://schemas.android.com/apk/res/android}'
entry = next(a for a in manifest.findall('application/activity') if a.get(android + 'name') == '.ChatToolbarChoiceActivity')
assert entry.get(android + 'theme') == '@style/Theme.Nice.Choice'
assert entry.get(android + 'exported') == 'true'
assert entry.get(android + 'excludeFromRecents') == 'true'
assert all(p.read_bytes() == data for p, data in inputs.items()), 'Production inputs changed during check'
subprocess.run(['git', 'diff', '--check'], cwd=root, check=True)
(work / 'validation.json').write_text(json.dumps({
    'result': 'PASS', 'production_inputs': [str(p.relative_to(root)) for p in inputs],
    'boundary': 'Real Activity/HostSession/model sources with Android/Compose boundary doubles reused from check_choice_ui.py. No Binder/task/layout/rendering or device acceptance.',
}, ensure_ascii=False, indent=2) + '\n')
print('PASS manifest registration/unchanged inputs/whitespace; evidence: ' + str(work / 'validation.json'))
