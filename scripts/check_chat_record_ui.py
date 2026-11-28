"""Execute current UI callback bodies using real Compose text data classes, not rendered UI.
All app sources must separately pass the real SDK/Compose check. No Gradle/APK/device use.
"""
from pathlib import Path
import argparse
import subprocess
ROOT = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--sdk', type=Path, required=True)
p.add_argument('--work', type=Path, required=True)
a = p.parse_args()
page = (ROOT / 'app/src/main/java/com/nice/mm/ui/ChatRecordPages.kt').read_text()
gradient = (ROOT / 'app/src/main/java/com/nice/mm/ui/GradientEditor.kt').read_text()
insert = page.split('                                val selection = editor.selection\n', 1)[1].split('\n                            }.padding', 1)[0]
insert = 'val selection = editor.selection\n' + insert
save = gradient.split('                val saved = stops.toMutableList()', 1)[1].split('\n            }, enabled = enabled && validHex)', 1)[0]
save = 'val saved = stops.toMutableList()' + save
assert 'heightIn(min = 52.dp)' in page
assert 'TextButton(onClick = { navigate(S.ROUTE + "/color/" + index) }, enabled = !model.busy)' in page
assert '长按文本、引用或转账消息' not in page and '只修改本机聊天记录' not in page
assert 'InputHintRuntime.configure(configuration)' in (ROOT / 'runtime/src/main/java/com/nice/mm/runtime/HostRuntime.java').read_text()
# This is the exact production expression controlling invalid-draft save admission.
valid = gradient.split('    val validHex = ', 1)[1].split('\n', 1)[0]
source = '''import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.nice.mm.core.feature.InputHintSettings as S
private class Model {
 var value = ""; var writes = 0
 fun update(key: Any, next: String, deferred: Boolean) { value = next; writes++ }
}
private var editor = TextFieldValue("")
private val model = Model()
private fun insert(token: String) { INSERT }
private fun save(stops: List<String>, selected: Int, hex: String, collapseDuplicate: Boolean = false): String {
 var open = true; var output = ""
 fun onSave(value: String) { output = value }
 SAVE
 check(!open)
 return output
}
private fun valid(hex: String): Boolean = VALID
fun main() {
 for (name in S.VARIABLES) {
  val token = "${'$'}{" + name + "}"
  editor = TextFieldValue("ab", TextRange(1)); insert(token)
  check(editor.text == "a" + token + "b" && editor.selection.start == 1 + token.length)
  editor = TextFieldValue("abcd", TextRange(3, 1)); insert(token)
  check(editor.text == "a" + token + "d")
 }
 editor = TextFieldValue("a".repeat(S.MAX_TEMPLATE), TextRange(3))
 val before = editor; val writes = model.writes; insert("${'$'}{totalMsg}")
 check(editor == before && model.writes == writes)
 editor = TextFieldValue("a".repeat(S.MAX_TEMPLATE), TextRange(0, 11)); insert("${'$'}{totalMsg}")
 check(editor.text.length == S.MAX_TEMPLATE)
 val colors = listOf("#FF112233", "#FF445566")
 check(save(colors, 0, "#FFABCDEF") == "#FFABCDEF,#FF445566")
 check(save(colors, 1, "#123456") == "#FF112233,#123456")
 check(save(colors, 0, "#FF445566", true) == "#FF445566")
 check(save(listOf("#FF112233"), 0, "#80123456") == "#80123456")
 check(save(colors + "#FF778899", 1, "#80123456") == "#FF112233,#80123456,#FF778899")
 check(valid("#123456") && valid("#FF123456") && !valid("#12") && !valid("#GG112233"))
 println("PASS current variable insertion/save callback bodies: seven tokens, cursor/reversed selection, exact/over limit, direct hex save, other stop and duplicate preservation; not rendered UI")
}
'''.replace('INSERT', insert).replace('SAVE', save).replace('VALID', valid)
a.work.mkdir(parents=True, exist_ok=False)
kotlin = a.work / 'ChatRecordUiChecks.kt'
kotlin.write_text(source)
libs = Path('/tmp/pl-kotlin-libs')
cp = ':'.join(map(str, [a.sdk, *a.sdk.glob('*.jar'), libs / 'kotlin-stdlib-2.4.0.jar']))
subprocess.run(['java', '-Xmx256m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
                '-classpath', cp, '-d', str(a.work), str(kotlin)], check=True)
subprocess.run(['java', '-ea', '-cp', str(a.work) + ':' + cp, 'ChatRecordUiChecksKt'], check=True)
