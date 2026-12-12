"""Exercise real choice Activities/models with explicit Android/Compose protocol doubles.
The shared overlay is source-checked here and compiled by check_payment_page_sdk.py.
This does not render Compose, emulate Binder/tasks, or provide device/layout acceptance.
"""
from pathlib import Path
import subprocess
import tempfile
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
app = root / 'app/src/main/java/com/nice/mm'
choice = app / 'ui/choice'
overlay = (choice / 'CapsuleChoiceOverlay.kt').read_text()
assert all(token in overlay for token in (
    'FlowRow(', 'maxItemsInEachRow = 3', 'Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)',
    'verticalArrangement = Arrangement.spacedBy(16.dp)', 'safeDrawingPadding()',
    'verticalScroll(rememberScrollState())', 'shape = CircleShape', 'indication = null',
    'onClick = onDismiss', 'onSelect(choice.value)'))
assert not any(token in overlay for token in ('AlertDialog', 'Surface(', 'Card(', '.background(', 'scrim'))
for name in ('GameEmojiActivity.kt', 'EmojiChoiceActivity.kt'):
    text = (app / name).read_text()
    assert 'CapsuleChoiceOverlay(' in text and 'BackHandler' in text
    assert 'import androidx.compose.material3.AlertDialog' not in text
for folder in ('values', 'values-night'):
    tree = ET.parse(root / f'app/src/main/res/{folder}/themes.xml')
    style = next(s for s in tree.findall('style') if s.get('name') == 'Theme.Nice.Choice')
    values = {i.get('name'): i.text for i in style.findall('item')}
    assert values['android:windowIsTranslucent'] == 'true'
    assert values['android:windowBackground'] == '@android:color/transparent'
    assert values['android:backgroundDimEnabled'] == 'false'
manifest = ET.parse(root / 'app/src/main/AndroidManifest.xml')
android = '{http://schemas.android.com/apk/res/android}'
for name in ('.GameEmojiActivity', '.EmojiChoiceActivity'):
    node = next(a for a in manifest.findall('application/activity') if a.get(android + 'name') == name)
    assert node.get(android + 'theme') == '@style/Theme.Nice.Choice'
picker = (app / 'EmojiMemberPicker.kt').read_text()
assert all(token in picker for token in ('VisibleEmojiMembers = 6', 'LazyColumn(', 'OutlinedTextField(',
    'remember(labels, initial)', 'if (!saveOnly) OutlinedButton', 'enabled = ready && selected.isEmpty()',
    'enabled = ready && (saveOnly || selected.isNotEmpty())', 'avatar?.invoke(index)',
    'imePadding()', 'toggleable(', 'Text("全体")', 'Text(if (saveOnly) "保存" else "发送")'))
settings = (app / 'ui/GameEmojiPage.kt').read_text()
assert 'PaymentChoiceRow(' in settings and 'RadioButton' not in settings
print('PASS source guards: shared overlay consumers, spaced/wrapping capsules, transparent day/night themes and existing settings dropdown', flush=True)

java = {
'android/annotation/SuppressLint.java': 'package android.annotation; public @interface SuppressLint {String[] value();}',
'android/R.java': 'package android; public final class R {public static final class color {public static final int transparent=0;}}',
'android/os/RemoteException.java': 'package android.os; public class RemoteException extends Exception {}',
'android/os/IBinder.java': '''package android.os; public interface IBinder {interface DeathRecipient {void binderDied();}
 void linkToDeath(DeathRecipient d,int flags)throws RemoteException; boolean unlinkToDeath(DeathRecipient d,int flags);boolean isBinderAlive();}''',
'android/os/Binder.java': '''package android.os; public class Binder implements IBinder {public boolean alive=true;private DeathRecipient death;
 public void linkToDeath(DeathRecipient d,int f)throws RemoteException{if(!alive)throw new RemoteException();death=d;}
 public boolean unlinkToDeath(DeathRecipient d,int f){if(death==d)death=null;return true;}
 public boolean isBinderAlive(){return alive;} public void die(){alive=false;if(death!=null)death.binderDied();}}''',
'android/os/Looper.java': 'package android.os; public class Looper {private static final Looper MAIN=new Looper();public static Looper getMainLooper(){return MAIN;}}',
'android/os/Handler.java': '''package android.os; public class Handler {
 private record Task(Handler owner,Runnable action){} private static final java.util.List<Task> tasks=new java.util.ArrayList<>();
 public static boolean rejecting;public Handler(Looper l){}public boolean post(Runnable r){if(rejecting)return false;tasks.add(new Task(this,r));return true;}
 public void removeCallbacksAndMessages(Object o){tasks.removeIf(t->t.owner()==this);}
 public static void drain(){while(!tasks.isEmpty())tasks.remove(0).action().run();}}''',
'android/os/Bundle.java': '''package android.os; public class Bundle {private final java.util.Map<String,Object> values=new java.util.HashMap<>();
 public IBinder getBinder(String k){return (IBinder)values.get(k);}public void putBinder(String k,IBinder v){values.put(k,v);}
 public void putStringArray(String k,String[] v){values.put(k,v);} public String[] getStringArray(String k){return (String[])values.get(k);}
 public void putIntArray(String k,int[] v){values.put(k,v);} public int[] getIntArray(String k){return (int[])values.get(k);}
 public void putParcelable(String k,Object v){values.put(k,v);}@SuppressWarnings("unchecked")public <T>T getParcelable(String k){return (T)values.get(k);}}''',
'android/os/ResultReceiver.java': '''package android.os; public class ResultReceiver {public ResultReceiver(Handler h){}
 protected void onReceiveResult(int c,Bundle b){}public void send(int c,Bundle b){onReceiveResult(c,b);}}''',
'android/content/Intent.java': '''package android.content; public class Intent {private final android.os.Bundle extras=new android.os.Bundle();
 private final java.util.Map<String,Object> values=new java.util.HashMap<>();public android.os.Bundle getExtras(){return extras;}
 public Intent putExtra(String k,Object v){values.put(k,v);return this;}public int getIntExtra(String k,int d){Object v=values.get(k);return v instanceof Integer?(Integer)v:d;}
 public boolean getBooleanExtra(String k,boolean d){Object v=values.get(k);return v instanceof Boolean?(Boolean)v:d;}
 @SuppressWarnings("unchecked")public <T>T getParcelableExtra(String k){return (T)values.get(k);}}''',
'android/view/Window.java': 'package android.view;public class Window {public void setBackgroundDrawableResource(int id){}}',
'android/view/MotionEvent.java': 'package android.view;public class MotionEvent {}',
'android/view/KeyEvent.java': 'package android.view;public class KeyEvent {}',
'android/app/Activity.java': '''package android.app;public class Activity {private android.content.Intent intent=new android.content.Intent();
 private final android.view.Window window=new android.view.Window();public boolean finishing;public int finishes;
 public android.content.Intent getIntent(){return intent;}public void setIntent(android.content.Intent i){intent=i;}
 public android.view.Window getWindow(){return window;}public android.os.Looper getMainLooper(){return android.os.Looper.getMainLooper();}
 public boolean isTaskRoot(){return false;}public boolean isFinishing(){return finishing;}public void finishAndRemoveTask(){finish();}
 public void finish(){finishing=true;finishes++;}public void onCreate(android.os.Bundle b){}public void onResume(){}public void onDestroy(){}
 public boolean dispatchTouchEvent(android.view.MotionEvent e){return false;}public boolean dispatchKeyEvent(android.view.KeyEvent e){return false;}}''',
'androidx/activity/ComponentActivity.java': 'package androidx.activity;public class ComponentActivity extends android.app.Activity {}',
'com/nice/mm/runtime/host/monet/MonetUiTheme.java': '''package com.nice.mm.runtime.host.monet;public final class MonetUiTheme {
 public static final class Snapshot {} public static Snapshot fromIntent(android.content.Intent intent){return null;}
}''',
'com/nice/mm/runtime/config/ReceiverTransport.java': '''package com.nice.mm.runtime.config;public class ReceiverTransport {
 public static android.os.ResultReceiver remote(android.os.ResultReceiver receiver){return receiver;}}''',
}
kotlin = {
'Runtime.kt': '''package androidx.compose.runtime
import kotlin.reflect.KProperty
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.TYPE) annotation class Composable
class MutableState<T>(var value: T)
fun <T> mutableStateOf(value: T) = MutableState(value)
operator fun <T> MutableState<T>.getValue(owner: Any?, property: KProperty<*>): T = value
operator fun <T> MutableState<T>.setValue(owner: Any?, property: KProperty<*>, newValue: T) { value = newValue }
''',
'ActivityCompose.kt': '''package androidx.activity.compose
fun androidx.activity.ComponentActivity.setContent(content: () -> Unit) { com.nice.mm.ChoiceUiChecks.render = content; content() }
fun BackHandler(onBack: () -> Unit) { com.nice.mm.ChoiceUiChecks.back = onBack }
''',
'Theme.kt': 'package com.nice.mm.ui.theme\nfun NiceTheme(snapshot: com.nice.mm.runtime.host.monet.MonetUiTheme.Snapshot? = null, content: () -> Unit) { content() }\n',
'Overlay.kt': '''package com.nice.mm.ui.choice
internal fun CapsuleChoiceOverlay(choices: List<CapsuleChoice>, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
 com.nice.mm.ChoiceUiChecks.options = choices
 com.nice.mm.ChoiceUiChecks.select = onSelect
 com.nice.mm.ChoiceUiChecks.cancel = onDismiss
}
''',
'MemberPicker.kt': '''package com.nice.mm
internal class ForwardAvatarLoader {
 var closed = false
 fun close() { check(!closed); closed = true; ChoiceUiChecks.closedLoaders++ }
}
internal fun PickedMemberAvatar(url: String, loader: ForwardAvatarLoader) { check(!loader.closed); ChoiceUiChecks.avatarUrl = url }
internal fun EmojiMemberPicker(labels: Array<String>?, aliases: Array<String>?, failed: Boolean,
    onAll: () -> Unit, onSend: (IntArray) -> Unit, onDismiss: () -> Unit, saveOnly: Boolean = false,
    initial: IntArray? = null, avatar: (@androidx.compose.runtime.Composable (Int) -> Unit)? = null) {
 ChoiceUiChecks.avatar = avatar
 ChoiceUiChecks.saveOnly = saveOnly
 ChoiceUiChecks.initial = initial
 ChoiceUiChecks.labels = labels
 ChoiceUiChecks.pickerFailed = failed
 ChoiceUiChecks.all = onAll
 ChoiceUiChecks.send = onSend
}
''',
'Checks.kt': '''package com.nice.mm
import android.content.Intent
import android.os.*
import com.nice.mm.ui.choice.*
import com.nice.mm.runtime.config.EmojiChoiceProtocol as P

internal object ChoiceUiChecks {
 var options = emptyList<CapsuleChoice>()
 var select: (Int) -> Unit = {}
 var cancel: () -> Unit = {}
 var back: () -> Unit = {}
 var render: () -> Unit = {}
 var labels: Array<String>? = null
 var avatar: ((Int) -> Unit)? = null
 var avatarUrl = ""
 var closedLoaders = 0
 var pickerFailed = false
 var saveOnly = false
 var initial: IntArray? = null
 var all: () -> Unit = {}
 var send: (IntArray) -> Unit = {}
 class Reply : ResultReceiver(null) {
  val values = mutableListOf<Int>()
  var dismiss: ResultReceiver? = null
  var page: android.app.Activity? = null
  override fun onReceiveResult(code: Int, data: Bundle?) {
   if (code == 100 || code == 2 && data != null) dismiss = data?.getParcelable("dismiss")
   else { check(page?.isFinishing != false) { "Game result must follow finish" }; values += code }
  }
 }
 fun launch(type: Int, binder: Binder = Binder()): Pair<GameEmojiActivity, Reply> {
  val reply = Reply()
  val page = GameEmojiActivity()
  reply.page = page
  page.intent = Intent().putExtra("game_type", type).putExtra("game_reply", reply).also {
   it.extras.putBinder(HostSession.EXTRA, binder)
  }
  page.onCreate(null)
  return page to reply
 }
 @JvmStatic fun main(args: Array<String>) {
  val dice = CapsuleChoices.game(2)
  check(dice.map { it.label } == listOf("1", "2", "3", "4", "5", "6"))
  check(dice.map { it.value } == (1..6).toList())
  check(dice.map { it.containerArgb }.distinct().size == 6)
  val rps = CapsuleChoices.game(1)
  check(rps.map { it.label } == listOf("剪刀", "石头", "布"))
  check(rps.map { it.value } == listOf(1, 2, 3))
  check(rps.map { it.containerArgb }.distinct().size == 3)
  check(CapsuleChoices.mention.map { it.value to it.label } == listOf(0 to "普通", 1 to "艾特"))
  for (type in 1..2) for (option in CapsuleChoices.game(type)) {
   val (page, reply) = launch(type)
   check(options == CapsuleChoices.game(type) && reply.dismiss != null)
   val click = select
   click(option.value); click(option.value)
   check(page.isFinishing && reply.values.isEmpty())
   page.onDestroy(); Handler.drain()
   check(reply.values == listOf(option.value))
   reply.dismiss!!.send(0, null); Handler.drain()
   check(reply.values.size == 1)
  }
  println("PASS real option model: six numeric colors/three RPS colors/mention codes; both production Activities retain distinct protocols")
  for (action in 0..3) {
   val (page, reply) = launch(2)
   when(action) { 0 -> cancel(); 1 -> back(); 2 -> reply.dismiss!!.send(0,null); else -> {page.finish();page.onDestroy()} }
   Handler.drain(); check(reply.values == listOf(-1))
   page.onDestroy(); Handler.drain(); check(reply.values.size == 1)
  }
  for (deadBefore in listOf(false, true)) {
   val binder = Binder()
   if (deadBefore) binder.die()
   val (page, reply) = launch(2, binder)
   if (!deadBefore) { val click = select; binder.die(); click(6); Handler.drain() }
   check(page.isFinishing && reply.values.isEmpty())
   page.onDestroy()
  }
  for(type in listOf(0,3)) {
   val (page, reply) = launch(type)
   check(page.isFinishing && reply.dismiss == null && reply.values.isEmpty()); page.onDestroy()
  }
  val (missing, reply) = launch(1)
  missing.onDestroy() // configuration recreation is not a cancellation
  Handler.drain(); check(reply.values.isEmpty())
  val (recreated, next) = launch(1); select(3); Handler.drain(); check(next.values == listOf(3)); recreated.onDestroy()
  Handler.rejecting = true
  val (rejected, rejectedReply) = launch(2); select(6)
  check(rejectedReply.values == listOf(6)); rejected.onDestroy(); Handler.rejecting = false
  println("PASS all nine selected values once, blank/back/remote/destroy cancellation, dead token, invalid type, recreation and dispatch-refusal fallback")
  for (code in 0..1) {
   val page = EmojiChoiceActivity()
   val response = object : ResultReceiver(null) {val values=mutableListOf<Int>();var dismiss:ResultReceiver?=null
    override fun onReceiveResult(c:Int,b:Bundle?){if(c==2)dismiss=b?.getParcelable("dismiss") else values+=c}}
   page.intent=Intent().putExtra("choice",response).also {it.extras.putBinder(HostSession.EXTRA,Binder())}
   page.onCreate(null);check(options==CapsuleChoices.mention && response.dismiss!=null)
   val click=select;click(code);click(code);page.onDestroy();check(response.values==listOf(code))
  }
  for(action in 0..2){
   val page=EmojiChoiceActivity();val values=mutableListOf<Int>();var dismiss:ResultReceiver?=null
   val response=object:ResultReceiver(null){override fun onReceiveResult(c:Int,b:Bundle?){if(c==2)dismiss=b?.getParcelable("dismiss")else values+=c}}
   page.intent=Intent().putExtra("choice",response).also{it.extras.putBinder(HostSession.EXTRA,Binder())};page.onCreate(null)
   when(action){0->cancel();1->back();else->dismiss!!.send(0,null)};page.onDestroy();check(values==listOf(-1))
  }
  println("PASS existing mention 0/1 values, handshake 2, duplicate suppression and blank/back/remote cancellation")
  for(action in 0..3) {
   val page=EmojiChoiceActivity()
   val values=mutableListOf<Int>(); var dismiss:ResultReceiver?=null; var picked:IntArray?=null
   val reply=object:ResultReceiver(null){override fun onReceiveResult(c:Int,b:Bundle?) {
    if(c==P.ATTACHED)dismiss=b?.getParcelable("dismiss") else {values+=c; picked=b?.getIntArray(P.INDEXES)}
   }}
   page.intent=Intent().putExtra("choice",reply).putExtra(P.VERSION_EXTRA,P.VERSION).also {it.extras.putBinder(HostSession.EXTRA,Binder())}
   page.onCreate(null); val choose=select; choose(P.SELECTED); choose(P.SELECTED); render()
   check(values==listOf(P.LOAD)&&!page.isFinishing&&labels==null)
   all();send(intArrayOf(1));check(values==listOf(P.LOAD))
   val names=Array(8){"member $it"}; val aliases=Array(8){if(it==7) "群备注" else ""}
   if(action==3) dismiss!!.send(P.LOAD_FAILED,null) else dismiss!!.send(P.ROSTER,Bundle().apply {
    putStringArray(P.LABELS,names);putStringArray(P.ALIASES,aliases)
    if(action != 2) putStringArray(P.AVATARS,Array(8){"https://example.invalid/avatar/$it"})
   });render()
   if(action==3) {check(pickerFailed&&labels==null); all(); send(intArrayOf(1)); check(values.size==1); back()}
   else {
    check(labels!!.contentEquals(names)&&!pickerFailed)
    if(action != 2) { check(avatar != null); avatar!!.invoke(7); check(avatarUrl=="https://example.invalid/avatar/7") }
    else check(avatar == null) // A pre-avatar host still provides a usable roster.
    check(P.matchingRows(names,aliases,"群备注")==listOf(7)&&P.matchingRows(names,aliases,"MEMBER 1")==listOf(1))
    when(action){0-> {all();all()}; 1-> {send(intArrayOf());send(intArrayOf(7,1));send(intArrayOf(0))}; else->back()}
   }
   val closedBefore = closedLoaders
   page.onDestroy();check(closedLoaders == closedBefore + 1)
   check(values==listOf(P.LOAD, when(action){0->P.ALL;1->P.SELECTED;else->P.CANCEL}))
   if(action==1)check(picked!!.contentEquals(intArrayOf(7,1)))else check(picked==null)
  }
  for (selection in listOf(intArrayOf(), intArrayOf(1, 0))) {
   val page = EmojiChoiceActivity()
   val codes = mutableListOf<Int>()
   var picked: IntArray? = null
   var channel: ResultReceiver? = null
   val reply=object:ResultReceiver(null){override fun onReceiveResult(c:Int,b:Bundle?) {
    if (c == P.ATTACHED) channel=b?.getParcelable("dismiss") else {codes+=c;picked=b?.getIntArray(P.INDEXES)}
   }}
   page.intent=Intent().putExtra("choice",reply).putExtra(P.VERSION_EXTRA,P.VERSION).putExtra(P.SPECIFIED,true).also {it.extras.putBinder(HostSession.EXTRA,Binder())}
   page.onCreate(null)
   check(saveOnly && codes==listOf(P.LOAD) && labels==null)
   channel!!.send(P.ROSTER,Bundle().apply {
    putStringArray(P.LABELS,arrayOf("one","two"));putStringArray(P.ALIASES,arrayOf("", ""))
    putStringArray(P.AVATARS,arrayOf("", ""));putIntArray(P.INITIAL,intArrayOf(1))
   });render()
   check(initial!!.contentEquals(intArrayOf(1)))
   all();check(codes==listOf(P.LOAD))
   send(selection);send(intArrayOf(0));page.onDestroy()
   check(codes==listOf(P.LOAD,P.SAVE_SPECIFIED)&&picked!!.contentEquals(selection))
  }
  println("PASS specified picker opens directly, restores selection, saves/clears without an emoji result")
  check(P.validAvatars(arrayOf("", "https://example.invalid/a"), 2))
  check(!P.validAvatars(arrayOf("x".repeat(P.AVATAR_CHARS+1)), 1))
  check(!P.validAvatars(arrayOf(""), 2))
  check(P.displayText("\u200B".repeat(14)).isEmpty())
  println("PASS emoji avatars follow roster indexes, legacy roster without avatars remains usable, window loader closes; malformed avatar arrays rejected")
  println("PASS member request on At only; search, distinct all/selection, once-only, cancel and load failure")
 }
}
'''
}
with tempfile.TemporaryDirectory(prefix='nice-choice-ui-') as temporary:
    work = Path(temporary)
    sources = []
    for name, text in java.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    sources.extend([app / 'HostSession.java', root / 'core/src/main/java/com/nice/mm/core/feature/GameEmojiResults.java',
                    root / 'core/src/main/java/com/nice/mm/core/feature/MentionPolicy.java',
                    root / 'runtime/src/main/java/com/nice/mm/runtime/config/EmojiChoiceProtocol.java'])
    output = work / 'classes'
    output.mkdir()
    subprocess.run(['javac', '--release', '17', '-d', str(output), *map(str, sources)], check=True)
    sources = []
    for name, text in kotlin.items():
        path = work / name
        path.write_text(text)
        sources.append(path)
    sources.extend([choice / 'CapsuleChoices.kt', app / 'GameEmojiActivity.kt', app / 'EmojiChoiceActivity.kt'])
    libs = Path('/tmp/pl-kotlin-libs')
    cp = ':'.join(map(str, [output, libs / 'kotlin-stdlib-2.4.0.jar']))
    subprocess.run(['java', '-Xmx384m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
                    '-classpath', cp, '-d', str(output), *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', cp, 'com.nice.mm.ChoiceUiChecks'], check=True)
print('PASS choice Activity/model JVM checks; Android, Compose rendering, layout, Binder and task scheduling remain device boundaries')
