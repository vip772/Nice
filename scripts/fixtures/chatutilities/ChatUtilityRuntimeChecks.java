package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.ForwardSharedChecks.*;
import android.content.Intent;
import android.os.Handler;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.quickread.QuickReadFeature;
import com.nice.mm.runtime.features.restrictions.RemoveRestrictionsFeature;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Production installers/registry/resource manager; native and Android method bodies are doubles. */
public final class ChatUtilityRuntimeChecks {
    static final ClassLoader LOADER=ChatUtilityRuntimeChecks.class.getClassLoader();
    static void add(Session s) {
        for (var definition : FeatureDefinitions.all()) {
            if (definition.id().equals(RemoveRestrictionsSettings.ID))
                s.registry.register(definition,c->RemoveRestrictionsFeature.install(c,LOADER));
            else if (definition.id().equals(QuickReadSettings.ID))
                s.registry.register(definition,c->QuickReadFeature.install(c,s.app));
        }
    }
    static void healthy(Session s,String id) {
        check(s.registry.states().get(id).equals("ENABLED"),id+" enabled "+s.registry.states()+" "+s.errors);
        check(s.errors.isEmpty(),"No unexpected errors "+s.errors);
    }
    static Object fire(Method m,Object receiver,Object[] args,Body body)throws Throwable {
        if(nativeHooks.containsKey(m))return dispatch(m,receiver,args,body);
        return body.run(args);
    }
    static Method typing()throws Exception{return com.tencent.mm.ui.chatting.component.cn.class.getMethod("u0",int.class);}
    static Method limit()throws Exception{return com.tencent.mm.ui.transmit.SelectConversationUI.class.getMethod("s8",boolean.class);}
    static Method guard()throws Exception{return com.tencent.mm.ui.chatting.viewitems.nq.class.getMethod("g",gk5.d.class,com.tencent.mm.storage.e9.class,com.tencent.mm.plugin.msgquote.model.MsgQuoteItem.class);}
    static Method event()throws Exception{return com.tencent.mm.sdk.event.IEvent.class.getMethod("e");}
    static Method occupy()throws Exception{return pq.b.class.getMethod("v",android.content.Context.class);}
    static void switches()throws Throwable {
        for(int mask=0;mask<8;mask++)try(var s=new Session(true)) {
            add(s);var keys=RemoveRestrictionsSettings.SWITCHES;
            for(int i=0;i<3;i++)s.values.put(keys.get(i).id(),(mask&(1<<i))!=0);
            s.apply();s.await();
            if(mask!=0)healthy(s,RemoveRestrictionsSettings.ID);
            check(nativeHooks.size()==(((mask&1)!=0?1:0)+((mask&2)!=0?11:0)+((mask&4)!=0?3:0)),"Only selected targets installed");
            var calls=new AtomicInteger();
            fire(typing(),new com.tencent.mm.ui.chatting.component.cn(),new Object[]{1},a->{calls.incrementAndGet();return null;});
            check(calls.get()==((mask&1)!=0?0:1),"Typing short circuit matches switch");
            Object value=fire(limit(),new com.tencent.mm.ui.transmit.SelectConversationUI(),new Object[]{true},a->true);
            check(value.equals((mask&4)==0),"Native limit matches switch");
            value=fire(occupy(),null,new Object[]{s.app},a->true);
            check(value.equals((mask&2)==0),"Device guard matches switch");
            if((mask&2)!=0) {
                var ev=new com.tencent.mm.autogen.events.VoipCheckIsDeviceUsingEvent();
                fire(event(),ev,new Object[0],a->true);
                check(ev.g.a&&ev.g.b&&ev.g.c,"Event outside voice scope retained");
                fire(guard(),null,new Object[]{null,null,null},a->{fire(event(),ev,new Object[0],v->true);return true;});
                check(!ev.g.a&&!ev.g.b&&!ev.g.c&&ev.g.d.equals("original"),"Only boolean voice usage fields cleared");
                var expected=new IllegalStateException("fixture");
                try {fire(guard(),null,new Object[]{null,null,null},a->{throw expected;});throw new AssertionError("Must throw");}
                catch(Throwable actual){check(actual==expected,"Voice exception propagated");}
                var later=new com.tencent.mm.autogen.events.VoipCheckIsDeviceUsingEvent();
                fire(event(),later,new Object[0],a->true);
                check(later.g.a&&later.g.b&&later.g.c,"Voice nesting unwound after exception");
            }
        }
        System.out.println("PASS 8 independent restriction switch states, exact selected targets, typing/native limits, scoped voice fields and exception unwind");
    }
    static void forwarding()throws Throwable {
        try(var s=new Session(true)) {
            add(s);s.values.put(RemoveRestrictionsSettings.FORWARD.id(),true);s.apply();s.await();healthy(s,RemoveRestrictionsSettings.ID);
            var entry=sr5.d5.class.getMethod("F7");
            for(int source=0;source<5;source++)for(int cap:new int[]{-1,5,9,12}) {
                var ui=new sr5.d5();var i=ui.getIntent().putExtra("max_limit_num",cap).putExtra("too_many_member_tip_string","tip");
                if(source==1)i.putExtra("list_type",14);if(source==2)i.putExtra("ForwardParams_ForwardByUIC",true);
                if(source==3)i.putExtra("Retr_Msg_Id",19L);if(source==4)i.putExtra("Retr_Msg_view_model",true);
                var n=new AtomicInteger();fire(entry,ui,new Object[0],a->{n.incrementAndGet();return new of5.a();});
                boolean changed=source>0&&cap==9;
                check(i.getIntExtra("max_limit_num",-1)==(changed?Integer.MAX_VALUE:cap),"Only default forward limit rewritten");
                check(i.hasExtra("too_many_member_tip_string")!=changed,"Tip removed only for owned rewrite");check(n.get()==1,"Host configuration once");
            }
            var page=new com.tencent.mm.ui.mvvm.MvvmContactListUI();page.setIntent(new Intent().putExtra("max_limit_num",9).putExtra("list_type",14));
            fire(page.getClass().getMethod("onCreate",android.os.Bundle.class),page,new Object[]{null},a->null);
            check(page.getIntent().getIntExtra("max_limit_num",0)==Integer.MAX_VALUE,"Contact-page entry rewritten before host");
        }
        System.out.println("PASS 20 forwarding-source/limit combinations and native full-contact page; unrelated/custom caps preserved");
    }
    static void independent()throws Throwable {
        for(boolean quickFirst:new boolean[]{false,true})for(boolean quickCloses:new boolean[]{false,true})try(var s=new Session(true)) {
            add(s);
            s.values.put(quickFirst?QuickReadSettings.ENABLED.id():RemoveRestrictionsSettings.TYPING.id(),true);s.apply();s.await();
            s.values.put(quickFirst?RemoveRestrictionsSettings.TYPING.id():QuickReadSettings.ENABLED.id(),true);s.apply();s.await();
            healthy(s,QuickReadSettings.ID);healthy(s,RemoveRestrictionsSettings.ID);
            check(nativeHooks.size()==2,"Independent two targets");
            s.values.put(quickCloses?QuickReadSettings.ENABLED.id():RemoveRestrictionsSettings.TYPING.id(),false);s.apply();s.await();Handler.drain();s.apply();s.await();
            check(nativeHooks.size()==1,"Surviving independent target");
            for(int cycle=0;cycle<20;cycle++) {
                s.values.put(QuickReadSettings.ENABLED.id(),false);s.values.put(RemoveRestrictionsSettings.TYPING.id(),false);s.apply();s.await();Handler.drain();s.apply();s.await();
                s.values.put(QuickReadSettings.ENABLED.id(),true);s.values.put(RemoveRestrictionsSettings.TYPING.id(),true);s.apply();s.await();
                healthy(s,QuickReadSettings.ID);healthy(s,RemoveRestrictionsSettings.ID);
            }
        }
        System.out.println("PASS both feature enable/close orders, independent survivors and 80 repeat enable/disable cycles with main cleanup");
    }
    static void failRollback()throws Throwable {
        for(int position=1;position<=15;position++)try(var s=new Session(true)) {
            add(s);for(var key:RemoveRestrictionsSettings.SWITCHES)s.values.put(key.id(),true);
            attempts=0;failAt=position;s.apply();s.await();failAt=-1;
            check(s.registry.states().get(RemoveRestrictionsSettings.ID).equals("FAILED"),"Install failure explicit");
            check(nativeHooks.isEmpty(),"Partial restriction hooks rolled back");
            s.errors.clear();s.apply();s.await();healthy(s,RemoveRestrictionsSettings.ID);
        } finally {failAt=-1;}
        System.out.println("PASS all 15 restriction installation failure positions roll back and reopen");
    }
    static void drag()throws Throwable {
        try(var s=new Session(true)) {
            add(s);s.values.put(QuickReadSettings.ENABLED.id(),true);s.apply();s.await();healthy(s,QuickReadSettings.ID);
            var activity=new com.tencent.mm.ui.LauncherUI();
            var root=new android.view.ViewGroup(activity);root.width=400;root.height=800;activity.window.decor=root;
            var bar=new com.tencent.mm.ui.LauncherUIBottomTabView(activity);bar.width=400;bar.height=100;bar.top=700;root.addView(bar);
            var label=new android.widget.TextView(activity);label.setText("微信");label.width=50;label.height=25;label.left=20;label.top=740;bar.addView(label);
            var badge=new android.view.View(activity);badge.width=12;badge.height=12;badge.left=55;badge.top=710;badge.setBackground(new android.graphics.drawable.GradientDrawable());bar.addView(badge);
            Method touch=activity.getClass().getMethod("dispatchTouchEvent",android.view.MotionEvent.class);
            kh5.z.reader=(sql,args)->(android.database.Cursor)Proxy.newProxyInstance(LOADER,new Class[]{android.database.Cursor.class},(o,m,a)->switch(m.getName()){
                case "moveToNext","moveToFirst"->false;case "close"->null;default->throw new AssertionError(m.getName());});
            var calls=new AtomicInteger();
            onUi(()->fire(touch,activity,new Object[]{new android.view.MotionEvent(0,0,60,715)},a->{calls.incrementAndGet();return false;}));
            check(calls.get()==1,"Down preserved native tab behavior");
            onUi(()->fire(touch,activity,new Object[]{new android.view.MotionEvent(2,10,60,692)},a->{throw new AssertionError("Drag move reached native");}));
            check(badge.getAlpha()==0f&&root.getOverlay().views.size()==1,"Drag hides only source and adds one ghost");
            onUi(()->fire(touch,activity,new Object[]{new android.view.MotionEvent(3,20,60,692)},a->{throw new AssertionError("Cancel reached native");}));
            check(badge.getAlpha()==1f&&root.getOverlay().views.isEmpty(),"Cancel restores badge and ghost");
            var cover=new android.view.View(activity);
            cover.width=400;cover.height=100;cover.top=700;cover.setClickable(true);root.addView(cover);
            var coveredCalls=new AtomicInteger();
            onUi(()->fire(touch,activity,new Object[]{new android.view.MotionEvent(0,21,60,715)},a->{coveredCalls.incrementAndGet();return false;}));
            onUi(()->fire(touch,activity,new Object[]{new android.view.MotionEvent(2,24,60,692)},a->{coveredCalls.incrementAndGet();return false;}));
            check(coveredCalls.get()==2&&badge.getAlpha()==1f&&root.getOverlay().views.isEmpty(),
                    "Later clickable sibling at equal Z blocks the tab");
            onUi(()->fire(touch,activity,new Object[]{new android.view.MotionEvent(3,26,60,692)},a->false));
            bar.setElevation(2f);
            onUi(()->fire(touch,activity,new Object[]{new android.view.MotionEvent(0,30,60,715)},a->false));
            onUi(()->fire(touch,activity,new Object[]{new android.view.MotionEvent(2,40,60,650)},a->false));
            check(badge.getAlpha()==0f&&root.getOverlay().views.size()==1,
                    "Higher Z overrides child index even with a later clickable sibling");
            s.values.put(QuickReadSettings.ENABLED.id(),false);s.apply();s.await();Handler.drain();s.apply();s.await();
            check(badge.getAlpha()==1f&&root.getOverlay().views.isEmpty(),"Disable during drag restores source");
            check(nativeHooks.isEmpty(),"QuickRead no plus-menu/native observer residue");
        }finally{kh5.z.reader=null;}
        var klass=Class.forName("com.nice.mm.runtime.host.quickread.QuickReadOperation");var companion=klass.getField("Companion").get(null);
        var played=Arrays.stream(companion.getClass().getDeclaredMethods()).filter(m->m.getName().startsWith("playedVoiceContent")).findFirst().orElseThrow();played.setAccessible(true);
        for(String[] pair:new String[][]{{"voice:3200:0","voice:3200:1"},{"voice:3200:0:\n","voice:3200:1:\n"},{"u:\nvoice:3200:0\r\n","u:\nvoice:3200:1\r\n"}})
            check(pair[1].equals(played.invoke(companion,pair[0])),"Voice marker/line ending preserved");
        for(String bad:new String[]{"","abc","voice:x:0","voice:3200:1","voice:3200:00"})check(played.invoke(companion,bad)==null,"Non-voice or already played rejected");
        System.out.println("PASS production badge drag thresholds, native down, cancel/disable restores all views, no plus hook and source voice marker transformations");
    }
    static android.database.Cursor cursor(Object[]... rows) {
        int[] index={-1};
        return (android.database.Cursor)Proxy.newProxyInstance(LOADER,new Class[]{android.database.Cursor.class},(o,m,a)->switch(m.getName()) {
            case "moveToFirst"->{index[0]=0;yield rows.length>0;}
            case "moveToNext"->++index[0]<rows.length;
            case "close"->null;
            case "isNull"->rows[index[0]][(int)a[0]]==null;
            case "getString"->rows[index[0]][(int)a[0]]==null?null:rows[index[0]][(int)a[0]].toString();
            case "getInt"->rows[index[0]][(int)a[0]]==null?0:((Number)rows[index[0]][(int)a[0]]).intValue();
            case "getLong"->rows[index[0]][(int)a[0]]==null?0L:((Number)rows[index[0]][(int)a[0]]).longValue();
            default->throw new AssertionError(m.getName());
        });
    }
    static void operation()throws Throwable {
        try(var s=new Session(true)) {
            add(s);s.values.put(QuickReadSettings.ENABLED.id(),true);s.apply();s.await();healthy(s,QuickReadSettings.ID);
            var registry=FeatureDefinitions.all().stream().filter(d->d.id().equals(QuickReadSettings.ID)).findFirst().orElseThrow();
            java.util.concurrent.atomic.AtomicReference<FeatureContext> context=new java.util.concurrent.atomic.AtomicReference<>();
            // Reopen only the read feature with the actual operation factory, retaining its production context.
            s.values.put(QuickReadSettings.ENABLED.id(),false);s.apply();Handler.drain();s.apply();s.await();
            var services=s.services;var schema=com.nice.mm.core.config.ConfigSchema.standard();
            var ownRegistry=new FeatureRegistry(schema,services,"com.tencent.mm",s.errors::add);
            ownRegistry.register(registry,c->context.set(c));
            var values=new HashMap<String,Object>(schema.defaults());values.put(QuickReadSettings.ENABLED.id(),true);ownRegistry.apply(values,3180);
            var opClass=Class.forName("com.nice.mm.runtime.host.quickread.QuickReadOperation");
            var op=opClass.getConstructor(FeatureContext.class,com.nice.mm.runtime.host.HostDirectory.class,ClassLoader.class).newInstance(context.get(),new com.nice.mm.runtime.host.HostDirectory(),LOADER);
            var mark=opClass.getDeclaredMethod("markAllRead",android.content.Context.class);mark.setAccessible(true);
            com.tencent.mm.storage.l4.marked.clear();
            var writes=new AtomicInteger();
            com.tencent.wcdb.compat.SQLiteDatabase.updateCheck=v->{writes.incrementAndGet();return (v.containsKey("hbMarkRed")&&v.getAsInteger("hbMarkRed")==0&&v.getAsInteger("attrflag")==128)||"voice:3200:1".equals(v.getAsString("content"));};
            kh5.z.reader=(sql,args)-> {
                if(sql.startsWith("SELECT username"))return cursor(new Object[]{"a",1,0,0,0,0,1,0,null},new Object[]{"b",0,0,0,1,0x01000080,1,0,null},new Object[]{"c",0,0,0,0,0,34,0,"voice:3200:0"});
                if(sql.startsWith("SELECT attrflag"))return cursor(new Object[]{0x01000080});
                if(sql.startsWith("SELECT msgId,msgSvrId"))return cursor(new Object[]{7L,0L,34,0,"voice:3200:0"});
                throw new AssertionError(sql);
            };
            var result=context.get().submit(()->{try{returnValue.set(mark.invoke(op,s.app));}catch(Exception e){throw new RuntimeException(e);}});result.get();
            check(com.tencent.mm.storage.l4.marked.equals(List.of("a","b","c")),"All native targets marked once");
            check(writes.get()==3,"Red packet/group flags/message voice/conversation writes preserve source paths");
            Object value=returnValue.get();check(value.getClass().getMethod("getSuccess").invoke(value).equals(true),"Unread operation reports success");
            ownRegistry.close();s.await();
        }finally{kh5.z.reader=null;com.tencent.wcdb.compat.SQLiteDatabase.updateCheck=null;}
        System.out.println("PASS actual unread operation: native mark once per target, packet/collection masks, voice fallback CAS and conversation update");
    }
    static final java.util.concurrent.atomic.AtomicReference<Object> returnValue=new java.util.concurrent.atomic.AtomicReference<>();
    static void forwardCoexistence()throws Throwable {
        for(boolean utilitiesFirst:new boolean[]{false,true})for(boolean utilitiesClose:new boolean[]{false,true})try(var s=new Session(true)) {
            add(s);
            if(utilitiesFirst){s.values.put(QuickReadSettings.ENABLED.id(),true);for(var k:RemoveRestrictionsSettings.SWITCHES)s.values.put(k.id(),true);s.apply();s.await();}
            s.enable();s.await();
            if(!utilitiesFirst){s.values.put(QuickReadSettings.ENABLED.id(),true);for(var k:RemoveRestrictionsSettings.SWITCHES)s.values.put(k.id(),true);s.apply();s.await();}
            s.healthy();healthy(s,QuickReadSettings.ID);healthy(s,RemoveRestrictionsSettings.ID);
            check(nativeHooks.size()==20,"Four N-forward targets and sixteen independent utility targets");
            if(utilitiesClose){s.values.put(QuickReadSettings.ENABLED.id(),false);for(var k:RemoveRestrictionsSettings.SWITCHES)s.values.put(k.id(),false);}
            else s.values.put(MessageForwardSettings.CHAT_ENABLED.id(),false);
            s.apply();s.await();Handler.drain();s.apply();s.await();
            check(nativeHooks.size()==(utilitiesClose?4:16),"Unrelated N-forward/utility native targets survive");
        }
        System.out.println("PASS actual N-forward plus both chat utilities: both enable/close orders and independent target survival");
    }
    public static void main(String[] args)throws Throwable {switches();forwarding();independent();failRollback();drag();operation();forwardCoexistence();}



}
