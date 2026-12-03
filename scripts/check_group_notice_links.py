"""Real group URI handlers and shared adapter on explicit Android/3180 ABI doubles.
No ART, real Activity launch, native spans, Gradle or APK acceptance.
The physical partition class is extracted verbatim from current RuntimeServices;
its native backend is an explicit fixture, while both URI callbacks are production.
"""
from pathlib import Path
import subprocess
import tempfile
ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
FIXTURES = {
'android/net/Uri.java': r'''package android.net;
public final class Uri { final java.net.URI value;private Uri(String s){value=java.net.URI.create(s);}
 public static Uri parse(String s){return new Uri(s);}public static String encode(String s){return java.net.URLEncoder.encode(s,java.nio.charset.StandardCharsets.UTF_8).replace("+","%20");}public static String decode(String s){return java.net.URLDecoder.decode(s,java.nio.charset.StandardCharsets.UTF_8);}
 public String getLastPathSegment(){String s=value.getRawPath();return decode(s.substring(s.lastIndexOf('/')+1));}public String getQueryParameter(String key){String q=value.getRawQuery();if(q==null)return null;for(String p:q.split("&")){String[] a=p.split("=",2);if(decode(a[0]).equals(key))return a.length>1?decode(a[1]):"";}return null;}}''',
'android/content/Context.java': r'''package android.content;public class Context {
 public static Intent launched;public String getPackageName(){return "com.tencent.mm";}public void startActivity(Intent i){launched=i;}}''',
'android/content/ContextWrapper.java': 'package android.content;public class ContextWrapper extends Context {public Context getBaseContext(){return null;}}',
'android/content/ComponentName.java': 'package android.content;public class ComponentName {public ComponentName(String p,String c){}}',
'android/content/Intent.java': r'''package android.content;public class Intent {public static final int FLAG_ACTIVITY_NEW_TASK=268435456;private ComponentName component;public java.util.Map<String,Object> extras=new java.util.HashMap<>();public void setComponent(ComponentName c){component=c;}public ComponentName getComponent(){return component;}public Intent setClassName(String p,String c){component=new ComponentName(p,c);return this;}public Intent putExtra(String k,String v){extras.put(k,v);return this;}public Intent putExtra(String k,int v){extras.put(k,v);return this;}public String getStringExtra(String k){return (String)extras.get(k);}public Intent addFlags(int f){return this;}}''',
'android/app/Application.java': 'package android.app;public class Application extends android.content.Context {public ClassLoader getClassLoader(){return getClass().getClassLoader();}}',
'android/app/Activity.java': 'package android.app;public class Activity extends android.content.Context {public android.content.Intent getIntent(){return new android.content.Intent();}}',
'android/view/View.java': 'package android.view;public class View {public android.content.Context getContext(){return new android.app.Activity();}}',
'android/graphics/Color.java': 'package android.graphics;public class Color {public static int parseColor(String c){return 1;}}',
'android/text/Spanned.java': 'package android.text;public interface Spanned extends CharSequence {int SPAN_EXCLUSIVE_EXCLUSIVE=33,SPAN_PRIORITY_SHIFT=16;<T>T[] getSpans(int a,int b,Class<T> t);}',
'android/text/SpannableStringBuilder.java': r'''package android.text;public class SpannableStringBuilder implements CharSequence {private final String s;public SpannableStringBuilder(CharSequence v){s=v.toString();}public int length(){return s.length();}public char charAt(int i){return s.charAt(i);}public CharSequence subSequence(int a,int b){return s.subSequence(a,b);}public String toString(){return s;}public void setSpan(Object o,int a,int b,int flags){}}''',
'android/text/style/ForegroundColorSpan.java': 'package android.text.style;public class ForegroundColorSpan {public ForegroundColorSpan(int c){}}',
'android/widget/TextView.java': 'package android.widget;public class TextView {public enum BufferType{NORMAL}public void setText(CharSequence t,BufferType b){}}',
'com/tencent/mm/storage/e9.java': 'package com.tencent.mm.storage;public class e9 {public String field_talker="fixture@chatroom";}',
'pb5/n3.java': 'package pb5;public class n3 {public com.tencent.mm.storage.e9 p=new com.tencent.mm.storage.e9();public String value;public n3(String v){value=v;}public String e(){return value;}}',
'com/tencent/mm/pluginsdk/ui/span/z.java': 'package com.tencent.mm.pluginsdk.ui.span;public class z {}',
'com/tencent/mm/app/plugin/URISpanHandlerSet.java': r'''package com.tencent.mm.app.plugin;public class URISpanHandlerSet {public static class LuckyMoneyUriSpanHandler {public boolean d(android.view.View v,pb5.n3 s,com.tencent.mm.pluginsdk.ui.span.z z){return false;}public boolean d(Object wrong,pb5.n3 s,com.tencent.mm.pluginsdk.ui.span.z z){return false;}}}''',
'com/nice/mm/runtime/GroupNoticeLinksChecks.java': r'''package com.nice.mm.runtime;
import com.nice.mm.core.feature.*;import com.nice.mm.core.lifecycle.*;
import java.lang.reflect.*;import java.util.*;import java.util.function.Consumer;
public final class GroupNoticeLinksChecks {
 static final String LEAVE="group_leave_monitor",RENAME="group_rename_monitor";
 static final String BASE="weixin://weixinhongbao/nice/";
 static final Class<?> OWNER=com.tencent.mm.app.plugin.URISpanHandlerSet.LuckyMoneyUriSpanHandler.class;
 static final Method CLICK;static int checks,natives;
 static{try{CLICK=OWNER.getDeclaredMethod("d",android.view.View.class,pb5.n3.class,com.tencent.mm.pluginsdk.ui.span.z.class);}catch(Exception e){throw new ExceptionInInitializerError(e);}}
 static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
 static final class Resources implements FeatureResources {
  final FeatureResourcePlan plan=new FeatureResourcePlan(FeatureDefinitions.all());
  final ResourceBudget handles=new ResourceBudget(plan.handlePartitions());
  final RuntimeServices.ModificationTargets targets=new RuntimeServices.ModificationTargets(plan.modifyingPartitions());
  final Map<Executable,FeatureInterceptor> hooks=new HashMap<>();final List<Throwable> errors=new ArrayList<>();
  boolean failInstall,failUnhook;int installs;
  final SharedChatBindings shared=new SharedChatBindings((m,c)->physical(m,"group_notice_link_sharing",c),handles,errors::add,SharedGroupNoticeTargets::accepts,1,SharedGroupNoticeTargets::order);
  AutoCloseable physical(Executable m,String id,FeatureInterceptor c)throws Exception{
   AutoCloseable target=targets.reserve(m,id),permit=null;
   try{permit=handles.reserve(id,1);if(failInstall)throw new IllegalStateException("fixture install");check(hooks.putIfAbsent(m,c)==null,"one physical hook");installs++;}
   catch(Exception e){if(permit!=null)permit.close();target.close();throw e;}
   AutoCloseable charged=permit;return ()->{if(failUnhook)throw new IllegalStateException("fixture unhook");hooks.remove(m);charged.close();target.close();};
  }
  public AutoCloseable modify(Executable m,String id,FeatureInterceptor c)throws Exception{return SharedGroupNoticeTargets.accepts(m,id)?shared.subscribe(m,id,c):physical(m,id,c);}
  public TaskOwner tasks(String id,Consumer<Throwable> e){throw new UnsupportedOperationException();}
  public <K,V>BudgetCache<K,V>cache(String id){throw new UnsupportedOperationException();}
  public AutoCloseable own(String id,AutoCloseable h){return h;}
  public AutoCloseable observe(Executable m,String id,Consumer<Executable> c){throw new UnsupportedOperationException();}
  void released(){check(hooks.isEmpty()&&handles.used()==0,"all URI and text handles released");}
 }
 static final class Session implements AutoCloseable {
  final Resources r=new Resources();final Map<String,Object> values;final FeatureRegistry registry;
  Session(){var defs=FeatureDefinitions.all().stream().filter(d->Set.of(LEAVE,RENAME).contains(d.id())).toList();var schema=FeatureDefinitions.schema(defs);values=new HashMap<>(schema.defaults());registry=new FeatureRegistry(schema,r,"com.tencent.mm",r.errors::add);
   for(var d:defs)registry.register(d,c->{
    if(d.id().equals(LEAVE)){Constructor<?> ctor=Class.forName("com.nice.mm.runtime.host.groupleave.GroupLeaveLinksRuntime").getDeclaredConstructor(FeatureContext.class,android.app.Application.class);ctor.setAccessible(true);ctor.newInstance(c,new android.app.Application());}
    else Class.forName("com.nice.mm.runtime.host.grouprename.GroupRenameLinks").getDeclaredMethod("install",FeatureContext.class,ClassLoader.class).invoke(Class.forName("com.nice.mm.runtime.host.grouprename.GroupRenameLinks").getField("INSTANCE").get(null),c,getClass().getClassLoader());
   });
  }
  void set(String id,boolean enabled){values.put((id.equals(RENAME)?GroupRenameMonitorSettings.NOTICE_ENABLE:GroupLeaveMonitorSettings.ENABLED).id(),enabled);registry.apply(values,3180L);}
  public void close(){registry.close();}
 }
 static Object click(Resources r,String uri,Throwable failure)throws Throwable{
  android.content.Context.launched=null;Object[] args={new android.view.View(),new pb5.n3(uri),new com.tencent.mm.pluginsdk.ui.span.z()};Object receiver=new com.tencent.mm.app.plugin.URISpanHandlerSet.LuckyMoneyUriSpanHandler();
  FeatureInvocation call=new FeatureInvocation(){public Object receiver(){return receiver;}public int argumentCount(){return 3;}public Object argument(int i){return args[i];}public void argument(int i,Object v){args[i]=v;}public Object proceed()throws Throwable{natives++;if(failure!=null)throw failure;return false;}public Object proceedWith(Object o,Object[] a)throws Throwable{return proceed();}};
  return r.hooks.containsKey(CLICK)?r.hooks.get(CLICK).invoke(call):call.proceed();
 }
 static void assertUri(Resources r,String id,boolean enabled)throws Throwable{
  int before=natives;Object result=click(r,BASE+(id.equals(LEAVE)?"group_leave_profile/member":"group_rename_profile/member?room=fixture%40chatroom"),null);
  check(result.equals(enabled),"only current URI owner consumes click");check(natives==before+(enabled?0:1),"host once or intended namespace short circuit");
  if(enabled){var launch=android.content.Context.launched;check(launch!=null&&"member".equals(launch.extras.get("Contact_User"))&&"fixture@chatroom".equals(launch.extras.get("Contact_ChatRoomId")),"real handler preserves member and room navigation extras");}
 }
 public static void main(String[] unused)throws Throwable{
  check(SharedGroupNoticeTargets.accepts(CLICK,LEAVE)&&SharedGroupNoticeTargets.accepts(CLICK,RENAME),"both exact owners");
  check(!SharedGroupNoticeTargets.accepts(CLICK,"other"),"foreign owner rejected");
  check(!SharedGroupNoticeTargets.accepts(OWNER.getDeclaredMethod("d",Object.class,pb5.n3.class,com.tencent.mm.pluginsdk.ui.span.z.class),RENAME),"wrong overload rejected");
  for(int round=0;round<20;round++)for(boolean reverse:new boolean[]{false,true})for(boolean closeFirst:new boolean[]{false,true}){
   try(var s=new Session()){
    String a=reverse?RENAME:LEAVE,b=reverse?LEAVE:RENAME;s.set(a,true);assertUri(s.r,a,true);assertUri(s.r,b,false);s.set(b,true);
    check(s.r.installs==2&&s.r.hooks.size()==2,"one shared URI plus leave text hook");assertUri(s.r,LEAVE,true);assertUri(s.r,RENAME,true);
    int before=natives;check(Boolean.FALSE.equals(click(s.r,"weixin://weixinhongbao/host",null))&&natives==before+1,"unrelated native URI once");
    Exception host=new Exception("native");before=natives;try{click(s.r,"weixin://weixinhongbao/host",host);throw new AssertionError("host failure lost");}catch(Throwable got){check(got==host&&natives==before+1,"host exception preserved");}
    String off=closeFirst?a:b,left=closeFirst?b:a;s.set(off,false);assertUri(s.r,off,false);assertUri(s.r,left,true);s.set(off,true);assertUri(s.r,off,true);s.set(left,false);assertUri(s.r,off,true);s.set(off,false);s.r.released();check(s.r.errors.isEmpty(),"no module errors");
   }
  }
  Resources r=new Resources();r.failInstall=true;try{r.shared.subscribe(CLICK,RENAME,FeatureInvocation::proceed);throw new AssertionError("install failure ignored");}catch(IllegalStateException expected){}r.released();r.failInstall=false;
  AutoCloseable h=r.shared.subscribe(CLICK,RENAME,c->true);r.failUnhook=true;try{h.close();throw new AssertionError("unhook failure ignored");}catch(IllegalStateException expected){}
  check(r.handles.used(RENAME)==1&&r.hooks.size()==1,"failed last cleanup remains charged");try{r.shared.subscribe(CLICK,LEAVE,FeatureInvocation::proceed);throw new AssertionError("reopen bypassed cleanup debt");}catch(java.util.concurrent.RejectedExecutionException expected){}
  int before=natives;check(Boolean.FALSE.equals(click(r,"host",null))&&natives==before+1,"late retired callback bypasses");r.failUnhook=false;h.close();h.close();r.released();
  try(var budget=r.handles.reserve(RENAME,r.plan.budget(RENAME).handles())){try{r.shared.subscribe(CLICK,RENAME,FeatureInvocation::proceed);throw new AssertionError("owner capacity exceeded");}catch(java.util.concurrent.RejectedExecutionException expected){}}r.released();
  System.out.println("PASS real leave/rename URI handlers + SharedChatBindings: "+checks+" assertions, 80 two-enable/two-close rounds, exact owner/signature refusal, native once/exception, failed-install rollback, failed-unhook debt/retry, capacity and stale callback; explicit Android/3180 ABI doubles");
 }
}'''
}
def main():
    with tempfile.TemporaryDirectory(prefix='nice-group-links-') as tmp:
        out=Path(tmp); generated=[]
        for name,text in FIXTURES.items():
            p=out/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);generated.append(p)
        services=(RUNTIME/'RuntimeServices.java').read_text()
        start=services.index('    static final class ModificationTargets {')
        end=services.index('    private static final ResourceBudget paymentTargets', start)
        extracted=out/'com/nice/mm/runtime/RuntimeServices.java'
        extracted.write_text('package com.nice.mm.runtime; import java.lang.reflect.Executable; import com.nice.mm.core.feature.*; class RuntimeServices {'+services[start:end]+'}')
        generated.append(extracted)
        actual=list((ROOT/'core/src/main/java').rglob('*.java'))
        actual += [RUNTIME/name for name in ('SharedChatBindings.java','SharedGroupNoticeTargets.java','host/groupleave/GroupLeaveNoticeText.java','host/groupleave/GroupLeaveLinks.java','host/groupleave/GroupLeaveLinksRuntime.java')]
        subprocess.run(['javac','--release','17','-d',tmp,*map(str,actual+generated)],check=True,timeout=120)
        libs=Path('/tmp/pl-kotlin-libs');cp=str(out)+':'+str(libs/'kotlin-stdlib-2.4.0.jar')
        subprocess.run(['java','-Xmx384m','-cp',':'.join(map(str,libs.glob('*.jar'))),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',cp,'-d',tmp,str(RUNTIME/'host/grouprename/GroupRenameLinks.kt')],check=True,timeout=120)
        subprocess.run(['java','-cp',cp,'com.nice.mm.runtime.GroupNoticeLinksChecks'],check=True,timeout=60)
    # Native production routing remains in RuntimeServices, not replaced by this fixture.
    services=(RUNTIME/'RuntimeServices.java').read_text()
    assert services.count('if (SharedGroupNoticeTargets.accepts(method, feature))')==2
    assert 'handles, errors, SharedGroupNoticeTargets::accepts, 1, SharedGroupNoticeTargets::order' in services
if __name__=='__main__':main()
