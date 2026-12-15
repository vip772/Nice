"""Explicit notification/Android ABI doubles; production installers, managers and owners stay real."""
from pathlib import Path
import re
from avatar_runtime_fixtures import build as avatar_build
ROOT = Path(__file__).resolve().parents[1]


def build(base):
    out = avatar_build(base)
    out['android/content/ComponentName.java'] = (ROOT / 'scripts/fixtures/plugin/android/content/ComponentName.java').read_text()
    # File-backed action/notification ABI doubles override these common declarations last.
    # Keep all avatar ABI gates/counters, and add the APIs used by notification-owned bounded decoding.
    out['android/graphics/BitmapFactory.java'] = out['android/graphics/BitmapFactory.java'].replace(
        'public boolean inJustDecodeBounds;', 'public int inSampleSize=1;public boolean inJustDecodeBounds;').replace(
        'public static Bitmap decodeStream', '''public static Bitmap decodeByteArray(byte[] b,int o,int n,Options opts){
          opts.outWidth=opts.outHeight=4;return opts.inJustDecodeBounds?null:new Bitmap(4,4,0);}
          public static Bitmap decodeStream''')
    out['android/graphics/drawable/Icon.java'] = out['android/graphics/drawable/Icon.java'].replace(
        'public android.graphics.Bitmap bitmap;', 'public android.graphics.Bitmap bitmap;public android.graphics.Bitmap getBitmap(){return bitmap;}')
    # Preserve Android's single logical Bundle store for BaseBundle.get and Bundle parcelable methods.
    out['android/os/Bundle.java'] = out['android/os/Bundle.java'].replace(
        'private final java.util.Map<String,Object> extra=',
        'public Object get(String key){return extra.containsKey(key)?extra.get(key):super.get(key);}'
        'private final java.util.Map<String,Object> extra=')
    out.update(PLATFORM)
    fixture_root = ROOT/'scripts/fixtures/custom-notification/platform'
    for p in sorted(fixture_root.rglob('*.java')):
        out[p.relative_to(fixture_root).as_posix()] = p.read_text()
    return out


def profile_sources(base, modern):
    """Compile the same checks separately; only synthetic Java types vary between builds."""
    sources = build(base)
    root = ROOT / 'scripts/fixtures/custom-notification'
    for name in ('NotificationJvmBridge', 'NotificationActionFixture', 'CustomNotificationActionChecks',
                 'CustomNotificationNativeChecks', 'CustomNotificationChecks'):
        sources[name + '.java'] = (root / (name + '.java')).read_text()
    # The avatar-only payload has no detail fields; use the full notification payload.
    sources.pop('wm/a.java')
    if not modern:
        return sources
    # One pass: 3180 storage.f9 is a store, 3220 storage.f9 is a message.
    names = {'im': 'lm', 'c8': 'd8', 'e9': 'f9', 'f9': 'g9', 'y3': 'z3', 'j4': 'k4', 'l4': 'm4',
             'tm': 'wm', 'vm': 'ym', 'gp0': 'zp0', 'lp0': 'eq0', 'tn3': 'gp3', 'b41': 'w41',
             'd2': 'e2', 'y1': 'z1', 'pc5': 'gd5', 'p35': 'e55', 'q16': 'q26', 'dx0': 'xx0',
             'v51': 'q61', 'r0': 's0', 'm1': 'n1', 'r1': 's1'}
    token = re.compile(r'\b(' + '|'.join(names) + r')\b')

    def adapt(text):
        return token.sub(lambda m: names[m[0]], text)

    result = {}
    for name, text in sources.items():
        if name.startswith(('android/', 'io/github/', 'kotlin/')):
            result[name] = text
            continue
        if name.endswith('/foundation/h2.java'):
            text = text.replace(' lj(', ' Oj(').replace(' cj(', ' Fj(').replace(' ej(', ' Hj(')
        elif name.endswith('/storage/f9.java'):
            text = text.replace(' Za(', ' mb(').replace(' O3(', ' U3(').replace(' Ic(', ' Qd(')
            text = text.replace('message){com.nice.mm.runtime.NotificationActionFixture.voiceSaved',
                                'message){if(!message.o)throw new AssertionError("dirty content required");'
                                'com.nice.mm.runtime.NotificationActionFixture.voiceSaved')
        elif name == 'im/c8.java':
            text = text.replace('class c8{', 'class c8{public boolean o;')
        elif name.endswith('/storage/e9.java'):
            text = text.replace('extends im.c8{}', 'extends im.c8{public void a1(String value){field_content=value;o=true;}}')
        elif name.endswith('/model/app/k0.java'):
            text = text.replace('Pair M(', 'Pair O(')
        elif name.endswith('/ChattingUIFragment.java'):
            text = text.replace('void a1()', 'void Z0()').replace('void c1()', 'void b1(){}public void c1()')
        target = adapt(name)
        assert target not in result, 'Duplicate synthetic class ' + target
        result[target] = adapt(text)
    return result


PLATFORM = {
'android/app/Activity.java': '''package android.app;public class Activity extends android.content.Context{public boolean finishing,destroyed;public android.content.Intent intent=new android.content.Intent();public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}public android.content.Intent getIntent(){return intent;}}''',
'com/tencent/mm/ui/chatting/ChattingUIFragment.java': '''package com.tencent.mm.ui.chatting;public class ChattingUIFragment{public String talker="friend";public String getStringExtra(String key){return talker;}public void a1(){}public void c1(){}}''',
'com/tencent/mm/ui/chatting/ChattingUI.java': '''package com.tencent.mm.ui.chatting;public class ChattingUI extends android.app.Activity{}''',
'android/os/SystemClock.java': '''package android.os;public final class SystemClock{public static volatile long now=100000;public static long elapsedRealtime(){return now;}public static long uptimeMillis(){return now;}public static void advance(long delta){now+=delta;}}''',
'android/os/Handler.java': '''package android.os;public final class Handler{
 private record Job(Handler owner,Runnable action,long when){}private static final java.util.List<Job> queue=new java.util.ArrayList<>();public static boolean rejecting;
 public Handler(){}public Handler(Looper l){}public boolean post(Runnable r){return postDelayed(r,0);}public boolean postDelayed(Runnable r,long delay){synchronized(queue){if(rejecting)return false;queue.add(new Job(this,r,SystemClock.now+delay));return true;}}
 public void removeCallbacks(Runnable r){synchronized(queue){queue.removeIf(j->j.owner==this&&j.action==r);}}public void removeCallbacksAndMessages(Object token){synchronized(queue){queue.removeIf(j->j.owner==this);}}
 public static int pending(){synchronized(queue){return queue.size();}}public static int due(){synchronized(queue){return (int)queue.stream().filter(j->j.when<=SystemClock.now).count();}}
 public static void drain(){int n=0;while(true){Job next=null;synchronized(queue){for(Job j:queue)if(j.when<=SystemClock.now){next=j;break;}if(next!=null)queue.remove(next);}if(next==null)return;if(++n>10000)throw new AssertionError("unbounded main work");Looper.onMain(next.action);}}
 public static void reset(){synchronized(queue){if(!queue.isEmpty())throw new AssertionError("reset cannot hide callback leak");}rejecting=false;}}
''',
'android/os/BaseBundle.java': '''package android.os;public class BaseBundle{protected final java.util.Map<String,Object> values=new java.util.HashMap<>();
 public void remove(String k){values.remove(k);}
 public Object get(String k){return values.get(k);}public boolean containsKey(String k){return values.containsKey(k);}public void clear(){values.clear();}public int size(){return values.size();}public boolean isEmpty(){return values.isEmpty();}public java.util.Set<String> keySet(){return values.keySet();}
 public void putString(String k,String v){values.put(k,v);}public String getString(String k){return (String)values.get(k);}public String getString(String k,String d){String v=getString(k);return v==null?d:v;}
 public void putInt(String k,int v){values.put(k,v);}public int getInt(String k){return getInt(k,0);}public int getInt(String k,int d){Object v=values.get(k);return v instanceof Number n?n.intValue():d;}
 public void putLong(String k,long v){values.put(k,v);}public long getLong(String k){return getLong(k,0);}public long getLong(String k,long d){Object v=values.get(k);return v instanceof Number n?n.longValue():d;}
 public void putBoolean(String k,boolean v){values.put(k,v);}public boolean getBoolean(String k){return getBoolean(k,false);}public boolean getBoolean(String k,boolean d){return values.containsKey(k)?Boolean.TRUE.equals(values.get(k)):d;}}
''',
'android/os/Bundle.java': '''package android.os;public class Bundle extends BaseBundle implements Parcelable{public Bundle(){}public Bundle(Bundle b){values.putAll(b.values);}public void putAll(Bundle b){values.putAll(b.values);}public void putParcelable(String k,Parcelable v){values.put(k,v);}public Parcelable getParcelable(String k){return (Parcelable)values.get(k);}public void putCharSequence(String k,CharSequence v){values.put(k,v);}public CharSequence getCharSequence(String k){return (CharSequence)values.get(k);}public void putCharSequenceArray(String k,CharSequence[] v){values.put(k,v);}public CharSequence[] getCharSequenceArray(String k){return (CharSequence[])values.get(k);}public void putByteArray(String k,byte[] v){values.put(k,v);}public byte[] getByteArray(String k){return (byte[])values.get(k);}public void putBundle(String k,Bundle v){values.put(k,v);}public Bundle getBundle(String k){return (Bundle)values.get(k);}public void putStringArrayList(String k,java.util.ArrayList<String> v){values.put(k,v);}public java.util.ArrayList<String> getStringArrayList(String k){return (java.util.ArrayList<String>)values.get(k);}public void writeToParcel(Parcel p,int f){}public int describeContents(){return 0;}}
''',
'android/content/Intent.java': '''package android.content;public class Intent implements android.os.Parcelable{
 public static final String EXTRA_SHORTCUT_ICON="android.intent.extra.shortcut.ICON";public static final int FLAG_ACTIVITY_NEW_TASK=268435456,FLAG_ACTIVITY_CLEAR_TOP=67108864,FLAG_ACTIVITY_SINGLE_TOP=536870912,FLAG_RECEIVER_FOREGROUND=268435456;
 public final android.os.Bundle extras=new android.os.Bundle();private String action;public Intent(){}public Intent(String s){action=s;}public Intent setAction(String s){action=s;return this;}public String getAction(){return action;}public Intent setPackage(String s){return this;}public Intent setComponent(ComponentName n){return this;}public Intent setClassName(String a,String b){return this;}public Intent addFlags(int f){return this;}
 public Intent putExtra(String k,String v){extras.putString(k,v);return this;}public Intent putExtra(String k,int v){extras.putInt(k,v);return this;}public Intent putExtra(String k,long v){extras.putLong(k,v);return this;}public Intent putExtra(String k,boolean v){extras.putBoolean(k,v);return this;}public Intent putExtra(String k,android.os.Parcelable v){extras.putParcelable(k,v);return this;}
 public android.os.Parcelable getParcelableExtra(String k){return extras.getParcelable(k);}public String getStringExtra(String k){return extras.getString(k);}public int getIntExtra(String k,int d){return extras.getInt(k,d);}public long getLongExtra(String k,long d){return extras.getLong(k,d);}public boolean getBooleanExtra(String k,boolean d){return extras.getBoolean(k,d);}public boolean hasExtra(String k){return extras.containsKey(k);}public void writeToParcel(android.os.Parcel p,int f){}public int describeContents(){return 0;}}
''',
'android/content/IntentFilter.java': '''package android.content;public class IntentFilter{public final java.util.Set<String> actions=new java.util.HashSet<>();public IntentFilter(){}public IntentFilter(String a){actions.add(a);}public void addAction(String a){actions.add(a);}}''',
'android/content/BroadcastReceiver.java': '''package android.content;public abstract class BroadcastReceiver{public abstract void onReceive(Context c,Intent i);public PendingResult goAsync(){return new PendingResult();}public static class PendingResult{public void finish(){}}}''',
'android/content/Context.java': '''package android.content;public class Context{
 public static final String NOTIFICATION_SERVICE="notification",ACTIVITY_SERVICE="activity";public static final int RECEIVER_NOT_EXPORTED=4;
 public static final android.app.NotificationManager notifications=new android.app.NotificationManager();public static final java.util.Set<BroadcastReceiver> receivers=java.util.concurrent.ConcurrentHashMap.newKeySet();public static boolean failRegister,failUnregister;public static Intent launched;
 public Object getSystemService(String s){return s.equals(NOTIFICATION_SERVICE)?notifications:s.equals(ACTIVITY_SERVICE)?new android.app.ActivityManager():null;}
 public Intent registerReceiver(BroadcastReceiver r,IntentFilter f){if(failRegister)throw new IllegalStateException("fixture receiver refusal");receivers.add(r);return null;}public Intent registerReceiver(BroadcastReceiver r,IntentFilter f,int flags){return registerReceiver(r,f);}public void unregisterReceiver(BroadcastReceiver r){if(failUnregister)throw new IllegalStateException("fixture unregister refusal");if(!receivers.remove(r))throw new IllegalArgumentException("receiver not owned");}
 public Context getApplicationContext(){return this;}public ContentResolver getContentResolver(){return new ContentResolver();}public java.io.File getFilesDir(){return new java.io.File(System.getProperty("nice.install.files"));}public java.io.File getCacheDir(){return getFilesDir();}public java.io.File getDatabasePath(String n){return new java.io.File(getFilesDir(),n);}public String getPackageName(){return "com.tencent.mm";}public ClassLoader getClassLoader(){return getClass().getClassLoader();}public android.content.pm.PackageManager getPackageManager(){return new android.content.pm.PackageManager();}public android.content.pm.ApplicationInfo getApplicationInfo(){return new android.content.pm.ApplicationInfo();}public android.content.res.Resources getResources(){return new android.content.res.Resources();}public void startActivity(Intent i){launched=i;}}
''',
'android/content/pm/ApplicationInfo.java': '''package android.content.pm;public class ApplicationInfo{public String sourceDir=System.getProperty("nice.install.source");public String[] splitSourceDirs;public int icon=1;}''',
'android/app/ActivityManager.java': '''package android.app;public class ActivityManager{public static boolean visible=false;public static class RunningAppProcessInfo{public static final int IMPORTANCE_FOREGROUND=100,IMPORTANCE_VISIBLE=200;public int pid=1;public int importance=visible?100:400;}public java.util.List<RunningAppProcessInfo> getRunningAppProcesses(){return java.util.List.of(new RunningAppProcessInfo());}}''',
'android/os/Process.java': '''package android.os;public class Process{public static int myPid(){return 1;}}''',
'android/app/PendingIntent.java': '''package android.app;public class PendingIntent{public static final int FLAG_UPDATE_CURRENT=1,FLAG_IMMUTABLE=2,FLAG_MUTABLE=4;public final int code;public final android.content.Intent intent;public boolean cancelled;private PendingIntent(int c,android.content.Intent i){code=c;intent=i;}public static PendingIntent getActivities(android.content.Context c,int n,android.content.Intent[] i,int f){return new PendingIntent(n,i[i.length-1]);}public static PendingIntent getBroadcast(android.content.Context c,int n,android.content.Intent i,int f){return new PendingIntent(n,i);}public void cancel(){cancelled=true;}}''',
'android/app/RemoteInput.java': '''package android.app;public class RemoteInput{public static android.os.Bundle getResultsFromIntent(android.content.Intent i){return i.extras.getBundle("results");}public static class Builder{public Builder(String s){}public Builder setLabel(CharSequence s){return this;}public Builder setAllowFreeFormInput(boolean b){return this;}public RemoteInput build(){return new RemoteInput();}}}''',
'android/app/NotificationChannel.java': '''package android.app;public class NotificationChannel{private final String id;public boolean vibrate;public long[] pattern;public NotificationChannel(String id,CharSequence n,int importance){this.id=id;}public String getId(){return id;}public void setSound(android.net.Uri u,android.media.AudioAttributes a){}public void enableVibration(boolean v){vibrate=v;}public void setVibrationPattern(long[] p){pattern=p;}}''',
'android/app/Notification.java': '''package android.app;public class Notification implements Cloneable,android.os.Parcelable{
 public static final int DEFAULT_SOUND=1,DEFAULT_VIBRATE=2,PRIORITY_HIGH=1;public static final String CATEGORY_MESSAGE="msg",EXTRA_LARGE_ICON="android.largeIcon",EXTRA_TITLE="android.title",EXTRA_TEXT="android.text",EXTRA_BIG_TEXT="android.bigText",EXTRA_TEXT_LINES="android.textLines",EXTRA_SUMMARY_TEXT="android.summaryText",EXTRA_SHOW_WHEN="android.showWhen",EXTRA_SHOW_CHRONOMETER="android.showChronometer";
 public android.graphics.Bitmap largeIcon;public android.graphics.drawable.Icon mLargeIcon;public android.os.Bundle extras=new android.os.Bundle();public String fixtureContent="native",channelId;public long when;public CharSequence tickerText;public PendingIntent contentIntent;public int number,defaults,flags;public Action[] actions;public boolean onlyOnce;public long[] vibrate;
 public String getChannelId(){return channelId;}public Notification clone(){Notification n=new Notification();n.largeIcon=largeIcon;n.mLargeIcon=mLargeIcon;n.extras=new android.os.Bundle(extras);n.fixtureContent=fixtureContent;n.channelId=channelId;n.when=when;n.tickerText=tickerText;n.contentIntent=contentIntent;n.number=number;n.defaults=defaults;n.actions=actions;return n;}
 public static class Style{}public static class InboxStyle extends Style{public InboxStyle setBigContentTitle(CharSequence s){return this;}public InboxStyle setSummaryText(CharSequence s){return this;}public InboxStyle addLine(CharSequence s){return this;}}public static class BigTextStyle extends Style{public BigTextStyle bigText(CharSequence s){return this;}public BigTextStyle setBigContentTitle(CharSequence s){return this;}}
 public static class Action{public final CharSequence title;public final PendingIntent actionIntent;Action(CharSequence s,PendingIntent i){title=s;actionIntent=i;}public static final int SEMANTIC_ACTION_REPLY=1;public static class Builder{private final CharSequence title;private final PendingIntent intent;public Builder(int icon,CharSequence t,PendingIntent i){title=t;intent=i;}public Builder addRemoteInput(RemoteInput r){return this;}public Builder setAllowGeneratedReplies(boolean b){return this;}public Builder setSemanticAction(int n){return this;}public Action build(){return new Action(title,intent);}}}
 public static class Builder{private final Notification n;private final java.util.List<Action> actions=new java.util.ArrayList<>();public Builder(android.content.Context c){n=new Notification();}public Builder(android.content.Context c,String channel){this(c);n.channelId=channel;}private Builder(Notification o){n=o.clone();}public static Builder recoverBuilder(android.content.Context c,Notification n){return new Builder(n);}
 public Builder setSmallIcon(int v){return this;}public Builder setContentTitle(CharSequence v){n.extras.putCharSequence(EXTRA_TITLE,v);return this;}public Builder setContentText(CharSequence v){n.extras.putCharSequence(EXTRA_TEXT,v);return this;}public Builder setTicker(CharSequence v){n.tickerText=v;return this;}public Builder setNumber(int v){n.number=v;return this;}public Builder setWhen(long v){n.when=v;return this;}public Builder setShowWhen(boolean v){return this;}public Builder setUsesChronometer(boolean v){return this;}public Builder setAutoCancel(boolean v){return this;}public Builder setOnlyAlertOnce(boolean v){n.onlyOnce=v;return this;}public Builder setCategory(String v){return this;}public Builder setPriority(int v){return this;}public Builder setContentIntent(PendingIntent v){n.contentIntent=v;return this;}public Builder setDefaults(int v){n.defaults=v;return this;}public Builder setSound(android.net.Uri v){return this;}public Builder setVibrate(long[] v){n.vibrate=v;return this;}public Builder setStyle(Style v){return this;}public Builder setExtras(android.os.Bundle v){n.extras.putAll(v);return this;}public Builder addAction(Action a){actions.add(a);return this;}public Builder setRemoteInputHistory(CharSequence[] a){return this;}
 public Builder setLargeIcon(android.graphics.Bitmap b){return (Builder)com.nice.mm.runtime.NotificationJvmBridge.call(this,"setLargeIcon",new Class[]{android.graphics.Bitmap.class},new Object[]{b},a->{n.largeIcon=(android.graphics.Bitmap)a[0];return this;});}public Builder setLargeIcon(android.graphics.drawable.Icon i){n.mLargeIcon=i;return this;}public Notification build(){n.actions=actions.toArray(new Action[0]);return n;}}
 public void writeToParcel(android.os.Parcel p,int f){}public int describeContents(){return 0;}}
''',
'android/service/notification/StatusBarNotification.java': '''package android.service.notification;public class StatusBarNotification{private final String tag;private final int id;private final android.app.Notification n;public StatusBarNotification(String t,int i,android.app.Notification n){tag=t;id=i;this.n=n;}public String getTag(){return tag;}public int getId(){return id;}public android.app.Notification getNotification(){return n;}public long getPostTime(){return n.when;}}''',
'android/app/NotificationManager.java': '''package android.app;public class NotificationManager{
 public static final int IMPORTANCE_HIGH=4;public static final java.util.List<Notification> delivered=new java.util.concurrent.CopyOnWriteArrayList<>();public record Key(String tag,int id){}public final java.util.Map<Key,Notification> active=new java.util.concurrent.ConcurrentHashMap<>();public final java.util.Map<String,NotificationChannel> channels=new java.util.concurrent.ConcurrentHashMap<>();public boolean failNotify,failCancel;public Runnable duringNotify;
 public void notify(int id,Notification n){com.nice.mm.runtime.NotificationJvmBridge.call(this,"notify",new Class[]{int.class,Notification.class},new Object[]{id,n},a->{commit(null,(Integer)a[0],(Notification)a[1]);return null;});}
 public void notify(String tag,int id,Notification n){com.nice.mm.runtime.NotificationJvmBridge.call(this,"notify",new Class[]{String.class,int.class,Notification.class},new Object[]{tag,id,n},a->{commit((String)a[0],(Integer)a[1],(Notification)a[2]);return null;});}
 private void commit(String tag,int id,Notification n){active.put(new Key(tag,id),n);delivered.add(n);if(duringNotify!=null)duringNotify.run();if(failNotify)throw new IllegalStateException("fixture committed notify failure");}
 public volatile Runnable duringCancel;
 public void cancel(String tag,int id){if(duringCancel!=null)duringCancel.run();if(failCancel)throw new IllegalStateException("fixture cancel failure");active.remove(new Key(tag,id));}public void cancel(int id){cancel(null,id);}public boolean areNotificationsEnabled(){return true;}public android.service.notification.StatusBarNotification[] getActiveNotifications(){return active.entrySet().stream().map(e->new android.service.notification.StatusBarNotification(e.getKey().tag,e.getKey().id,e.getValue())).toArray(android.service.notification.StatusBarNotification[]::new);}
 public void createNotificationChannel(NotificationChannel c){channels.putIfAbsent(c.getId(),c);}public java.util.List<NotificationChannel> getNotificationChannels(){return new java.util.ArrayList<>(channels.values());}public void deleteNotificationChannel(String s){channels.remove(s);}public void reset(){if(!active.isEmpty())throw new AssertionError("fixture cannot erase active notifications");delivered.clear();channels.clear();failNotify=failCancel=false;duringNotify=null;}}
''',
'android/media/Ringtone.java': '''package android.media;public class Ringtone{public static int plays,stops;public static boolean failStop;public void setStreamType(int n){}public void play(){plays++;}public void stop(){if(failStop)throw new IllegalStateException("fixture stop refusal");stops++;}public boolean isPlaying(){return false;}}''',
'android/media/RingtoneManager.java': '''package android.media;public class RingtoneManager{public static final int TYPE_NOTIFICATION=2;public static android.net.Uri getDefaultUri(int n){return android.net.Uri.parse("default:notification");}public static Ringtone getRingtone(android.content.Context c,android.net.Uri u){if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("ringtone I/O on main");return new Ringtone();}}''',
'com/tencent/mm/booter/notification/NotificationItem.java': '''package com.tencent.mm.booter.notification;public class NotificationItem{public String h;public android.app.Notification f;public long i;public int m;public final void a(android.content.Context c){}}''',
'com/tencent/mm/booter/notification/m0.java': '''package com.tencent.mm.booter.notification;public class m0{public void a(com.tencent.mm.storage.e9 m,long id,boolean sound,boolean vibrate,String content,int type,String talker,String custom,android.content.Intent i,boolean revoke){}}''',
'com/tencent/mm/booter/notification/i0.java': '''package com.tencent.mm.booter.notification;public class i0{public void b(){}}''',
'com/tencent/mm/booter/notification/x.java': '''package com.tencent.mm.booter.notification;public class x{public static void d(x x,String talker,String text,int a,int b,boolean flag){}}''',
'vm/o.java': '''package vm;public class o{public synchronized void a(String s,boolean a,boolean b){}}''',
'vm/x.java': '''package vm;public class x{public synchronized void a(String s,boolean a,boolean b){}}''',
'com/nice/mm/runtime/host/HostDirectory.java': '''package com.nice.mm.runtime.host;public final class HostDirectory implements AutoCloseable{
 public static volatile Db current=new Db();public static final java.util.Map<String,Boolean> dnd=new java.util.concurrent.ConcurrentHashMap<>();public static java.util.concurrent.CountDownLatch queryEntered,queryRelease;
 public static class Db{public android.database.Cursor B(String sql,String[] args)throws Exception{
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("notification DB work on UI");
  if(queryEntered!=null){var e=queryEntered;queryEntered=null;e.countDown();if(!queryRelease.await(5,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("DB fixture gate timeout");}
  java.util.List<Object[]> rows=new java.util.ArrayList<>();String id=args.length==0?"":args[0];
  if(sql.contains("userinfo"))rows.add(new Object[]{b41.y1.account});
  else if(sql.contains("lvbuff")){Boolean mute=dnd.get(id);if(mute!=null){java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();var b=new java.io.DataOutputStream(bytes);b.writeByte(123);b.writeInt(0);b.writeInt(0);b.writeShort(0);b.writeLong(0);b.writeInt(0);b.writeShort(0);b.writeShort(0);b.writeInt(0);b.writeInt(0);b.writeShort(0);b.writeShort(0);b.writeInt(mute?0:1);b.writeInt(0);b.writeShort(0);b.writeShort(0);b.writeShort(0);b.writeByte(125);rows.add(new Object[]{bytes.toByteArray()});}}
  else if(sql.contains("msgSvrId")){long local=Long.parseLong(args[0]);for(var m:com.nice.mm.runtime.NotificationJvmBridge.messages.values())if(m.field_msgId==local&&m.field_talker.equals(args[1])){rows.add(new Object[]{m.field_msgSvrId});break;}}
  else if(sql.contains("rcontact")&&!sql.contains("img_flag")){if(args.length==0){rows.add(new Object[]{"friend"});rows.add(new Object[]{"room@chatroom"});}else if(!id.equals("missing"))rows.add(new Object[]{id});}
  int[] pos={-1};return(android.database.Cursor)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{android.database.Cursor.class},(p,m,a)->switch(m.getName()){
   case "moveToFirst"->{pos[0]=0;yield!rows.isEmpty();}case "moveToNext"->++pos[0]<rows.size();case "getString"->{Object v=rows.get(pos[0])[(Integer)a[0]];yield v==null?null:v.toString();}case "getLong"->((Number)rows.get(pos[0])[(Integer)a[0]]).longValue();case "getInt"->((Number)rows.get(pos[0])[(Integer)a[0]]).intValue();case "getBlob"->(byte[])rows.get(pos[0])[(Integer)a[0]];case "isNull"->rows.get(pos[0])[(Integer)a[0]]==null;case "getCount"->rows.size();case "getColumnIndexOrThrow","getColumnIndex"->0;case "close"->null;default->throw new AssertionError(m);});}}
 public Object databaseIdentity(){return current;}public Object writeDatabaseIdentity(){return current;}public String account(){return b41.y1.account;}public String displayName(String id){return id;}public String memberDisplayName(String room,String id){return id;}public String avatarUrl(String id){return "";}public void close(){}}
''',
'com/tencent/mm/storage/j4.java': '''package com.tencent.mm.storage;public class j4{public y3 n(String id,boolean cached){Boolean mute=com.nice.mm.runtime.host.HostDirectory.dnd.get(id);if(mute==null)return null;var c=new y3();c.muted=mute;return c;}}''',
'lp0/a.java': '''package lp0;public interface a{}''',
'tm/a.java': '''package tm;public class a{public String o,e="",f="",g="";}''',
'gp0/j1.java': '''package gp0;public class j1{public static boolean ready=true;public static boolean a(){return ready;}public static lp0.a v(Class<?> c){return new com.tencent.mm.plugin.messenger.foundation.h2();}public static com.tencent.mm.modelbase.r1 e(){com.nice.mm.runtime.NotificationActionFixture.boundary("network-queue");return new com.tencent.mm.modelbase.r1();}}''',
'b41/y1.java': '''package b41;public class y1{public static String account="fixture-account";public static String u(){return account;}}''',
'b41/d2.java': '''package b41;public class d2{public static boolean S(com.tencent.mm.storage.y3 c){return c.muted;}}''',
'com/tencent/mm/storage/y3.java': '''package com.tencent.mm.storage;public class y3{public boolean muted;}''',
'com/tencent/mm/storage/e9.java': '''package com.tencent.mm.storage;public class e9 extends im.c8{}''',
'im/c8.java': '''package im;public class c8{public String field_talker="friend",field_content="text",G="";public long field_msgId=1,field_msgSvrId=1,field_createTime=System.currentTimeMillis();public int field_type=1,field_isSend=0;}''',
'com/tencent/mm/modelbase/q0.java': '''package com.tencent.mm.modelbase;public class q0{public final com.tencent.mm.storage.e9 a;public q0(com.tencent.mm.storage.e9 m){a=m;}}''',
'com/tencent/mm/storage/f9.java': '''package com.tencent.mm.storage;public class f9{public String Za(String id){return "message";}public e9 O3(String id,long server){return com.nice.mm.runtime.NotificationJvmBridge.messages.get(server);}public long Bb(e9 m,boolean n){return m.field_msgId;}}''',
'tn3/c4.java': '''package tn3;public interface c4 extends lp0.a{}''',
'com/tencent/mm/plugin/messenger/foundation/h2.java': '''package com.tencent.mm.plugin.messenger.foundation;public class h2 implements tn3.c4{public com.tencent.mm.storage.f9 lj(){return new com.tencent.mm.storage.f9();}public com.tencent.mm.storage.j4 cj(){return new com.tencent.mm.storage.j4();}}''',
}
