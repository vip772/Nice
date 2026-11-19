package com.nice.mm.runtime;

import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import android.app.Activity;
import android.app.Dialog;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.config.*;
import com.nice.mm.runtime.config.AnalysisConfigProtocol;
import com.nice.mm.runtime.host.conversationanalysis.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/** Production layouts/controllers and typed protocol; only Android/host rendering and IPC are doubles. */
public final class AnalysisLayoutChecks {
    static final ClassLoader LOADER=AnalysisLayoutChecks.class.getClassLoader();
    static View find(View view,String label) {
        if(view instanceof TextView text && label.equals(text.getText().toString()))return view;
        if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){var result=find(group.getChildAt(i),label);if(result!=null)return result;}
        return null;
    }
    static java.util.List<EditText> inputs(View view){var result=new java.util.ArrayList<EditText>();if(view instanceof EditText e)result.add(e);if(view instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)result.addAll(inputs(g.getChildAt(i)));return result;}
    static Object singleton(String name)throws Exception{return Class.forName(name).getField("INSTANCE").get(null);}
    static Object invoke(Object owner,String prefix,Object...args)throws Exception{var m=Arrays.stream(owner.getClass().getDeclaredMethods()).filter(x->(x.getName().equals(prefix)||x.getName().equals(prefix+"$main"))&&x.getParameterCount()==args.length).findFirst().orElseThrow();m.setAccessible(true);return m.invoke(owner,args);}
    static void protocol()throws Exception {
        Bundle before=new Bundle(),changes=new Bundle();before.putString(ConversationAnalysisSettings.MODEL_1.id(),"");changes.putString(ConversationAnalysisSettings.MODEL_1.id(),"model");
        Bundle request=new Bundle();request.putBundle("expected",before);request.putBundle("changes",changes);
        var patch=AnalysisConfigProtocol.decode(request);check(patch.changes().size()==1,"single field mutation");
        var committed = new HashMap<String,Object>(ConfigSchema.standard().defaults());
        committed.put(QuickReadSettings.ENABLED.id(), true);
        var saved = AnalysisConfigProtocol.apply(committed, patch);
        check(saved.get(ConversationAnalysisSettings.MODEL_1.id()).equals("model") && saved.get(QuickReadSettings.ENABLED.id()).equals(true), "merge keeps unrelated settings");
        check(committed.get(ConversationAnalysisSettings.MODEL_1.id()).equals(""), "committed input remains immutable");
        committed.put(ConversationAnalysisSettings.MODEL_1.id(), "other-page");
        check(AnalysisConfigProtocol.apply(committed, patch) == null, "concurrent same-field update rejected");

        for(String bad:List.of(ConversationAnalysisSettings.ENABLED.id(),"logging.enabled","auto_transfer.enabled")){
            Bundle x=new Bundle();x.putBoolean(bad,false);Bundle y=new Bundle();y.putBoolean(bad,true);Bundle z=new Bundle();z.putBundle("expected",x);z.putBundle("changes",y);
            try{AnalysisConfigProtocol.decode(z);throw new AssertionError("foreign field accepted");}catch(IllegalArgumentException expected){}
        }
        changes.putString(ConversationAnalysisSettings.MODEL_1.id(),"bad\ncontrol");try{AnalysisConfigProtocol.decode(request);throw new AssertionError("controls accepted");}catch(IllegalArgumentException expected){}
        System.out.println("PASS native AI settings typed field whitelist, foreign/enable/control rejection");
    }
    static void layout()throws Throwable {
        try(var session=new Session(true)) {
            var current=new AtomicReference<FeatureContext>();
            var definition=FeatureDefinitions.all().stream().filter(d->d.id().equals(ConversationAnalysisSettings.ID)).findFirst().orElseThrow();
            session.registry.register(definition,current::set);
            session.values.put(ConversationAnalysisSettings.ENABLED.id(),true);session.apply();
            var feature=current.get();check(feature!=null,"context enabled");
            var hostClass=Class.forName("com.nice.mm.runtime.host.conversationanalysis.AnalysisHostApi");
            var host=hostClass.getConstructors()[0].newInstance(feature,session.app,new com.nice.mm.runtime.host.HostDirectory());
            var requestClass=Class.forName("com.nice.mm.runtime.host.conversationanalysis.AnalysisSettingsRequests");
            var requests=requestClass.getConstructors()[0].newInstance(host,(kotlin.jvm.functions.Function1<java.net.URL,java.net.HttpURLConnection>)(url->new FakeConnection(url)));
            var configClass=Class.forName("com.nice.mm.runtime.host.conversationanalysis.AnalysisSettingsRequests$Config");
            var cfg=configClass.getConstructor(String.class,String.class,String.class).newInstance("https://fixture.invalid/v1","/chat/completions","fixture-secret");
            var received=new AtomicReference<Object>();
            kotlin.jvm.functions.Function1<Object,kotlin.Unit> done=value->{received.set(value);return kotlin.Unit.INSTANCE;};
            requestClass.getMethod("request",configClass,boolean.class,kotlin.jvm.functions.Function1.class).invoke(requests,cfg,true,done);
            session.await();Handler.drain();
            Object response=received.get();check(response!=null,"models callback delivered");
            check(response.getClass().getMethod("getModels").invoke(response).equals(List.of("model-a","model-b")),"models parsed/deduplicated");
            check(FakeConnection.last.getURL().toString().equals("https://fixture.invalid/v1/models")&&FakeConnection.last.getRequestProperty("Authorization").equals("Bearer fixture-secret"),"model endpoint and header retained");
            received.set(null);
            requestClass.getMethod("request",configClass,boolean.class,kotlin.jvm.functions.Function1.class).invoke(requests,cfg,false,done);
            session.await();requestClass.getMethod("cancel").invoke(requests);session.await();Handler.drain();
            check(received.get()==null,"cancel rejects queued settings network callback");
            check(FakeConnection.last.getRequestMethod().equals("POST")&&FakeConnection.last.sent.toString().equals("{}"),"original connection probe body preserved");
            requestClass.getMethod("close").invoke(requests);
            System.out.println("PASS native AI popup model lookup/test endpoint and cancellation; fake connections only");
            var activity=new Activity();
            var report=singleton("com.nice.mm.runtime.host.conversationanalysis.ConversationAnalysisReportDialog");
            onUi(()->invoke(report,"show",activity,"room@chatroom",feature,host));session.await();Handler.drain();
            Dialog main=Dialog.shown.get(Dialog.shown.size()-1);
            var column=(ViewGroup)((ViewGroup)main.content).getChildAt(0);column=(ViewGroup)column.getChildAt(0);
            check(column.getChildCount()==7,"only existing report sections");
            check(find(column.getChildAt(3),"今日")!=null,"period picker unchanged");
            check(find(column.getChildAt(4),"AI 智能总结")!=null,"AI follows time period immediately");
            var rank=(ViewGroup)column.getChildAt(5);check(find(rank,"活跃发言排行")!=null&&rank.getChildAt(1).getVisibility()==View.GONE,"ranking starts collapsed");
            var sectionField=report.getClass().getDeclaredField("active");sectionField.setAccessible(true);
            var map=(Map<?,?>)sectionField.get(report);Object owner=map.get(main);var rf=owner.getClass().getDeclaredField("ranking");rf.setAccessible(true);Object section=rf.get(owner);
            var rowClass=Class.forName("com.nice.mm.runtime.host.conversationanalysis.ConversationRankingRow");
            Object r1=rowClass.getConstructors()[0].newInstance("a",13,"甲"),r2=rowClass.getConstructors()[0].newInstance("b",7,"乙");
            var detailClass=Class.forName("com.nice.mm.runtime.host.conversationanalysis.ConversationAnalysisDetails");
            var details=detailClass.getConstructor(List.class,String.class).newInstance(List.of(r1,r2),null);
            onUi(()->invoke(section,"update",details));
            check(((ViewGroup)rank.getChildAt(1)).getChildCount()==0,"closed rows not inflated");
            onUi(()->rank.getChildAt(0).performClick());session.await();Handler.drain();
            var rows=(ViewGroup)rank.getChildAt(1);check(rows.getVisibility()==View.VISIBLE&&rows.getChildCount()==2,"expands one card per member");
            var first=(ViewGroup)rows.getChildAt(0);var line=(ViewGroup)first.getChildAt(0);
            check(line.getChildAt(1) instanceof ImageView &&find(first,"甲")!=null&&find(first,"13 条")!=null&&first.getBackground()!=null,"avatar/name/count/outlined card");
            check(((ProgressBar)first.getChildAt(1)).getProgress()==1000&&((ProgressBar)((ViewGroup)rows.getChildAt(1)).getChildAt(1)).getProgress()==538,"relative progress 13/13 and 7/13");
            onUi(()->rank.getChildAt(0).performClick());check(rows.getChildCount()==0&&rows.getVisibility()==View.GONE,"collapse clears view rows");
            android.content.Context.launched=null;
            onUi(()->find(main.content,"AI 设置").performClick());
            check(android.content.Context.launched==null&&Dialog.shown.size()>=2,"settings stays in host popup without Activity route");
            Dialog settings=Dialog.shown.get(Dialog.shown.size()-1);check(settings!=main&&settings.isShowing()&&main.isShowing(),"nested settings and report visible");
            var edits=inputs(settings.content);check(edits.size()==6,"five profile fields and sample limit");
            onUi(()->{edits.get(4).setText("saved-model");find(settings.content,"保存").performClick();});session.await();Handler.drain();
            check(!settings.isShowing()&&ConversationAnalysisRuntimeConfig.profile(1,"model","").equals("saved-model"),"save persists and updates current AI snapshot");
            check(android.content.ContentResolver.lastAnalysis.getBundle("changes").keySet().equals(Set.of(ConversationAnalysisSettings.MODEL_1.id())),"only edited field saved");
            onUi(()->find(main.content,"AI 设置").performClick());Dialog cancel=Dialog.shown.get(Dialog.shown.size()-1);
            android.content.ContentResolver.lastAnalysis=null;onUi(()->{inputs(cancel.content).get(4).setText("discarded");find(cancel.content,"取消").performClick();});
            check(android.content.ContentResolver.lastAnalysis==null,"cancel does not persist drafts");
            onUi(()->find(main.content,"AI 设置").performClick());Dialog close=Dialog.shown.get(Dialog.shown.size()-1);
            onUi(()->main.dismiss());check(!close.isShowing(),"main close dismisses AI settings");
            session.await();Handler.drain();
        }
        System.out.println("PASS production report order, default collapse/toggle/member cards/progress; native AI popup/save/cancel and parent close; Android rendering is a fixture");
    }
    static final class FakeConnection extends java.net.HttpURLConnection {
        static FakeConnection last;
        final java.io.ByteArrayOutputStream sent=new java.io.ByteArrayOutputStream();
        FakeConnection(java.net.URL url){super(url);last=this;}
        public void connect(){}public void disconnect(){}public boolean usingProxy(){return false;}
        public int getResponseCode(){return 200;}
        public long getContentLengthLong(){return -1;}
        public java.io.OutputStream getOutputStream(){return sent;}
        public java.io.InputStream getInputStream(){return new java.io.ByteArrayInputStream("{\"data\":[{\"id\":\"model-a\"},{\"id\":\"model-b\"},{\"id\":\"model-a\"}]}".getBytes(java.nio.charset.StandardCharsets.UTF_8));}
    }
    public static void main(String[] args)throws Throwable{protocol();layout();}
}
