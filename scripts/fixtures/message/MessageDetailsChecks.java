package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import android.app.Application;
import android.os.*;
import android.view.*;
import android.widget.*;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.runtime.features.message.MessageDetailsFeature;
import com.nice.mm.runtime.features.mention.MentionExtensionFeature;
import com.nice.mm.runtime.features.antirecall.AntiRecallFeature;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;

/** Real feature installers, registry, bridge, task and ownership managers. Android/host bodies are fixtures. */
public final class MessageDetailsChecks {
    private static final Application APP = new Application();
    private static final String ID = MessageDetailsSettings.ID;
    private static final List<String> RELATED = List.of("mention_extension", "anti_recall", "chat_time_style");
    private static void check(boolean value, String label) { if (!value) throw new AssertionError(label); }
    private static class Session implements AutoCloseable {
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final ConfigSchema schema = ConfigSchema.standard();
        final Map<String,Object> values = new HashMap<>(schema.defaults());
        final FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
        FeatureContext context;
        Session() throws Exception {
            var capabilities=(HostCapabilities)field(services,RuntimeServices.class,"capabilities");
            capabilities.register(HostDomains.DIRECTORY,()->HostDirectory.class.getDeclaredConstructor().newInstance());
            for(var definition:FeatureDefinitions.all()) switch(definition.id()) {
                case "message_details" -> registry.register(definition,c->{
                    context=c;MessageDetailsFeature.install(c,APP);
                });
                case "chat_time_style" -> registry.register(definition,c->com.nice.mm.runtime.features.chattime.ChatTimeStyleFeature.install(c,APP));
                case "mention_extension" -> registry.register(definition,c->MentionExtensionFeature.install(c,APP));
                case "anti_recall" -> registry.register(definition,c->AntiRecallFeature.install(c,APP));
            }
        }
        void set(String id, boolean enabled) throws Exception {
            if(id.equals("chat_time_style")) {
                values.put(ChatTimeStyleSettings.ENABLED.id(),enabled);
                values.put(ChatTimeStyleSettings.MODE.id(), enabled ? "custom" : "original");
            }
            if(id.equals(ID))values.put(MessageDetailsSettings.ENABLED.id(),enabled);
            if(id.equals("mention_extension")) {
                values.put(MentionExtensionSettings.ENABLED.id(),enabled);
                for(var key:List.of(MentionExtensionSettings.ALL,MentionExtensionSettings.HIDDEN,MentionExtensionSettings.HIGHLIGHT,MentionExtensionSettings.AVATAR,MentionExtensionSettings.NOTICE))values.put(key.id(),enabled);
            }
            if(id.equals("anti_recall")) {
                values.put(AntiRecallSettings.ENABLED.id(),enabled);values.put(AntiRecallSettings.NOTICE_MARKER.id(),true);
            }
            apply();
        }
        void await() throws Exception {
            var tasks=(com.nice.mm.core.lifecycle.SharedTasks)field(services,RuntimeServices.class,"tasks");
            long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            while(true) {
                List<com.nice.mm.core.lifecycle.TaskOwner> owners;
                synchronized(tasks){owners=((Map<?,?>)field(tasks,tasks.getClass(),"owners")).values().stream().map(v->(com.nice.mm.core.lifecycle.TaskOwner)v).toList();}
                if(owners.stream().allMatch(v->v.size()==0))return;
                check(System.nanoTime()<end,"Managed worker completes");Thread.sleep(1);
            }
        }
        void apply() throws Exception {registry.apply(values,3180);await();Handler.drain();registry.apply(values,3180);await();Handler.drain();}
        void healthy() {
            for(var error:errors)error.printStackTrace();
            check(errors.isEmpty(),"Unexpected errors "+errors+" states="+registry.states());
            for(String id:List.of(ID,"mention_extension","anti_recall","chat_time_style")) {
                var d=FeatureDefinitions.all().stream().filter(v->v.id().equals(id)).findFirst().orElseThrow();
                check(registry.states().get(id).equals(d.enabledIn(values)?"ENABLED":"DISABLED"),"State "+id+registry.states());
            }
        }
        public void close() throws Exception {
            registry.close();await();Handler.drain();registry.close();Handler.drain();registry.close();services.close();released(services);
            check(budget(services,RuntimeServices.class,"cacheBytes")==0,"Cache bytes released");
            check(Handler.pending()==0,"Queued callbacks released");check(APP.callbacks()==0,"App callbacks released");
        }
    }
    private static void lifecycle() throws Exception {
        for(String related:RELATED) for(boolean detailsFirst:new boolean[]{false,true}) for(boolean detailsCloseFirst:new boolean[]{false,true}) {
            try(var s=new Session()) {
                s.apply();s.healthy();check(nativeHooks.isEmpty(),"Default off");
                s.set(detailsFirst?ID:related,true);s.healthy();var existing=new HashMap<>(nativeHooks);
                s.set(detailsFirst?related:ID,true);s.healthy();existing.forEach((method,hook)->check(nativeHooks.get(method)==hook,"Retain shared native handle"));
                var combined=new HashMap<>(nativeHooks);int installed=attempts;
                s.values.put(ConfigSchema.LOGGING_ENABLED.id(),true);s.apply();s.healthy();check(attempts==installed,"Unrelated config does not reinstall");
                s.set(detailsCloseFirst?ID:related,false);s.healthy();check(!nativeHooks.isEmpty(),"Other side survives close");
                s.set(detailsCloseFirst?related:ID,false);s.healthy();check(nativeHooks.isEmpty(),"Both sides clean");
                for(int cycle=0;cycle<20;cycle++){s.set(ID,true);s.healthy();s.set(ID,false);s.healthy();check(nativeHooks.isEmpty(),"Reopen clears hooks");}
            }
        }
        try(var s=new Session()) {
            s.values.put(MessageDetailsSettings.FORMAT.id(),"${time} | ${type}");s.set(ID,true);s.set("mention_extension",true);s.set("anti_recall",true);s.healthy();
            check(nativeHooks.keySet().stream().filter(v->SharedChatBindings.accepts(v,ID)).count()==3,"Three physical chat targets even with all direct owners");
            s.values.put(MessageDetailsSettings.TEXT_SIZE.id(),14);s.apply();s.healthy();
            s.set(ID,false);s.healthy();check(nativeHooks.containsKey(xl5.g.class.getMethod("h",vv5.s0.class,vv5.c.class,int.class,int.class,boolean.class,List.class)),"Recall native bind survives details reconfiguration/close");
        }
        System.out.println("PASS real message/mention/recall installers, single and combined, both enable/close orders, config reinstall, 240 message reopen cycles and zero managed residue");
    }
    private static void rollback() throws Exception {
        for(int position=1;position<=5;position++)try(var s=new Session()) {
            s.values.put(MessageDetailsSettings.FORMAT.id(),"${time} | ${type}");
            s.values.put(MessageDetailsSettings.ENABLED.id(),true);attempts=0;failAt=position;
            try{s.registry.apply(s.values,3180);s.await();Handler.drain();}finally{failAt=-1;}
            check(s.registry.states().get(ID).equals("FAILED"),"Each bind/touch/record install failure surfaced "+position);
            s.registry.close();Handler.drain();s.registry.close();check(nativeHooks.isEmpty(),"Atomic failed install rollback");
            s.errors.clear();s.apply();s.healthy();check(nativeHooks.size()==5,"Explicit retry installs full type path");
        }finally{failAt=-1;}
        for(String related:RELATED)try(var s=new Session()) {
            s.set(related,true);s.healthy();var old=new HashMap<>(nativeHooks);
            failTarget=android.view.ViewGroup.class.getMethod("dispatchTouchEvent",android.view.MotionEvent.class);
            s.values.put(MessageDetailsSettings.ENABLED.id(),true);
            try{s.registry.apply(s.values,3180);s.await();Handler.drain();}finally{failTarget=null;}
            check(s.registry.states().get(ID).equals("FAILED"),"Failure with existing owner");check(nativeHooks.equals(old),"Rollback preserves existing related feature");
            s.errors.clear();s.apply();s.healthy();
        }finally{failTarget=null;}
        System.out.println("PASS all five physical installation failures roll back, preserve pre-existing owners and recover on explicit retry");
    }
    private interface NativeBody {Object run() throws Throwable;}
    private static Object invoke(Method method,Object receiver,Object[] args,NativeBody body) throws Throwable {
        var hook=nativeHooks.get(method);check(hook!=null,"Installed target "+method);
        int[] calls={0};
        var chain=(io.github.libxposed.api.XposedInterface.Chain)Proxy.newProxyInstance(MessageDetailsChecks.class.getClassLoader(),new Class<?>[]{io.github.libxposed.api.XposedInterface.Chain.class},(self,event,values)->switch(event.getName()) {
            case "getArgs" -> Arrays.asList(args);
            case "getThisObject" -> receiver;
            case "proceed","proceedWith" -> {check(++calls[0]==1,"Native bind at most once");yield body.run();}
            default -> throw new AssertionError(event);
        });
        return hook.intercept(chain);
    }
    private static void mainThread(NativeBody body) {
        Looper.onMain(()->{try{body.run();}catch(Throwable error){throw new AssertionError(error);}});
    }
    private static final class Row {
        final RelativeLayout root=new RelativeLayout(APP);
        final com.tencent.mm.ui.chatting.viewitems.h0 holder;
        final vv5.s0 adapterHolder=new vv5.s0();
        final com.tencent.mm.storage.e9 message=new com.tencent.mm.storage.e9();
        Row() { this(new com.tencent.mm.ui.chatting.viewitems.h0()); }
        Row(com.tencent.mm.ui.chatting.viewitems.h0 holder) {
            this.holder=holder;
            holder.timeTV=new TextView(APP);holder.clickArea=new View(APP);holder.convertView=root;
            root.addView(holder.timeTV,new RelativeLayout.LayoutParams(50,10));root.addView(holder.clickArea,new RelativeLayout.LayoutParams(120,30));
            root.setTag(holder);adapterHolder.itemView=root;
            message.field_msgId=91;message.field_msgSvrId=103;message.field_type=1;message.field_content="wxid_test:\nhello raw";message.field_talker="room@chatroom";message.field_createTime=1700000000123L;
        }
        List<TextView> labels(){var found=new ArrayList<TextView>();for(int i=0;i<root.getChildCount();i++)if(root.getChildAt(i) instanceof TextView t&&t!=holder.timeTV)found.add(t);return found;}
    }
    private static am5.d positionItem(long messageId) {
        var message=new com.tencent.mm.storage.e9();
        message.field_msgId=messageId;message.field_msgSvrId=messageId+100;message.field_type=1;
        message.field_content="position message "+messageId;message.field_talker="room@chatroom";message.field_createTime=1700000000123L;
        var item=new am5.d();item.d=new hn5.a();item.d.b=message;return item;
    }
    private static void positionAdapterFallbacks() throws Exception {
        try(var s=new Session()) {
            s.values.put(MessageDetailsSettings.FORMAT.id(),"${msgId}");s.set(ID,true);s.healthy();
            var adapter=new com.tencent.mm.ui.chatting.adapter.k();
            for(long id:new long[]{201,202,203,204})adapter.data.add(positionItem(id));
            var full=adapter.getClass().getMethod("E0",vv5.s0.class,int.class);
            Row[] rows={new Row(),new Row(),new Row(),new Row()};
            for(int index=0;index<rows.length;index++) {
                var row=rows[index];int position=index;
                int before=adapter.getItemCalls;
                adapter.nullAt=position==1||position==3?position:-1;
                adapter.throwAt=position==2?position:-1;
                mainThread(()->invoke(full,adapter,new Object[]{row.adapterHolder,position},()->null));
                check(adapter.getItemCalls-before==1,"Each cached getter is invoked at most once for position "+position);
                check(row.labels().size()==1&&row.labels().get(0).getText().toString().equals(Long.toString(201+position)),
                        "Cached null position getter falls back to adapter data at "+position);
            }
            adapter.nullAt=-1;adapter.throwAt=-1;
            s.set(ID,false);s.healthy();
            for(Row row:rows)check(row.labels().isEmpty(),"Position fallback row cleans up");
        }
        System.out.println("PASS cached position getters: normal, null and throwing paths preserve ordered data-list fallback with one call");
    }
    private static void plainRowRecycling() throws Exception {
        try (var s = new Session()) {
            s.values.put(MessageDetailsSettings.FORMAT.id(), "${msgId}"); s.set(ID, true); s.healthy();
            var row = new Row(new kn5.c3());
            var adapter = new com.tencent.mm.ui.chatting.adapter.k();
            var target = adapter.getClass().getMethod("E0", vv5.s0.class, int.class);
            Object[] args = {row.adapterHolder, 0};
            adapter.data.add(positionItem(201));
            mainThread(() -> invoke(target, adapter, args, () -> null));
            var label = row.labels().get(0);
            var callback = label.mListenerInfo.mOnClickListener;
            adapter.data.set(0, positionItem(202));
            mainThread(() -> invoke(target, adapter, args, () -> null));
            check(row.labels().equals(List.of(label)) && "202".contentEquals(label.getText()),
                    "plain recycled bottom row reuses exactly one mounted label with the new identity; labels="
                            + row.labels().size() + ", retained=" + row.labels().contains(label)
                            + ", prior text=" + label.getText() + ", current label="
                            + (row.labels().isEmpty() ? "none" : row.labels().get(0).getText())
                            + ", params=" + label.getLayoutParams().getClass().getName());
            check(label.mListenerInfo.mOnClickListener == callback, "row reuse keeps a single current-binding click listener");
            mainThread(() -> { callback.onClick(label); return null; });
            ResultReceiver bridge = android.content.Context.launched.getParcelableExtra("details");
            var reply = new Reply(); request(bridge, 0, reply, new Reply());
            check(reply.data.get(0).getString("raw").equals("position message 202"), "retained listener opens the new native message");
            var nativeFailure = new IllegalStateException("fixture native bind failed");
            mainThread(() -> {
                try { invoke(target, adapter, args, () -> { throw nativeFailure; }); }
                catch (IllegalStateException failure) { check(failure == nativeFailure, "unchanged native failure"); return null; }
                throw new AssertionError("native painter error must propagate");
            });
            check(row.labels().isEmpty() && !label.isClickable(), "failed bind removes the retained label and handlers");
            mainThread(() -> invoke(target, adapter, args, () -> null));
            check(row.labels().size() == 1, "next successful bind recovers");
            s.set(ID, false); s.healthy();
            check(row.labels().isEmpty(), "disable retires the recovered label");
        }
        System.out.println("PASS regular bottom-label reuse, new click identity, native failure propagation and close");
    }
    private static void bindings() throws Exception {
        try(var s=new Session()) {
            s.values.put(MessageDetailsSettings.FORMAT.id(),"${createTime}|${type}|${direction}|${msgId}");s.set(ID,true);s.healthy();
            var row=new Row();var item=new am5.d();item.d=new hn5.a();item.d.b=row.message;
            var adapter=new com.tencent.mm.ui.chatting.adapter.k();adapter.data.add(item);
            Method full=adapter.getClass().getMethod("E0",vv5.s0.class,int.class);
            Method bind=xl5.g.class.getMethod("h",vv5.s0.class,vv5.c.class,int.class,int.class,boolean.class,List.class);
            Method payload=com.tencent.mm.view.recyclerview.WxRecyclerAdapter.class.getMethod("F0",vv5.s0.class,int.class,List.class);
            mainThread(()->invoke(full,adapter,new Object[]{row.adapterHolder,0},()->invoke(bind,new xl5.g(),new Object[]{row.adapterHolder,item,0,0,false,List.of()},()->null)));
            s.healthy();check(row.labels().size()==1,"Nested full/item bind mounts exactly one label; children="+row.root.getChildCount());
            check(row.labels().get(0).getText().toString().equals("1700000000123|文字|收到|91"),"Real fields produce template time/type/direction/id: "+row.labels().get(0).getText());
            mainThread(()->{row.labels().get(0).mListenerInfo.mOnClickListener.onClick(row.labels().get(0));return null;});
            ResultReceiver remote=android.content.Context.launched.getParcelableExtra("details");var reply=new Reply();request(remote,0,reply,new Reply());
            check(reply.data.get(0).getString("raw").equals("hello raw"),"Click obtains full original content and strips group sender only");
            row.message.field_content="changed";
            for(int i=0;i<25;i++)mainThread(()->invoke(payload,adapter,new Object[]{row.adapterHolder,0,List.of()},()->null));
            check(row.labels().size()==1,"Payload rebind never duplicates label");
            s.set(ID,false);check(row.labels().isEmpty(),"Disable removes mounted labels");
            check(row.root.attaches.isEmpty()&&row.root.getViewTreeObserver().global.isEmpty()&&row.root.getViewTreeObserver().pre.isEmpty(),"Disable removes row observers");s.healthy();
        }
        try(var s=new Session()) {
            s.values.put(MessageDetailsSettings.FORMAT.id(),"${type}");s.set(ID,true);s.healthy();
            var ui=new com.tencent.mm.plugin.record.ui.RecordMsgDetailUI();var row=new LinearLayout(ui);row.setOrientation(LinearLayout.HORIZONTAL);
            var body=new LinearLayout(ui);body.setOrientation(LinearLayout.VERTICAL);body.addView(new TextView(ui));body.addView(new ImageView(ui),new LinearLayout.LayoutParams(-1,1));row.addView(body);
            var adapter=new com.tencent.mm.plugin.record.ui.h0();var model=(pc5.rq0)adapter.item;model.I=2;
            Method target=adapter.getClass().getMethod("getView",int.class,View.class,ViewGroup.class);
            mainThread(()->invoke(target,adapter,new Object[]{0,row,new LinearLayout(ui)},()->row));
            check(body.getChildCount()==3&&body.getChildAt(1) instanceof TextView,"Record type inserted before separator");
            check(((TextView)body.getChildAt(1)).getText().toString().contains("图片"),"Record uses independent dataitem type enum");
            model.I=1;mainThread(()->invoke(target,adapter,new Object[]{0,row,new LinearLayout(ui)},()->row));
            check(body.getChildCount()==3&&((TextView)body.getChildAt(1)).getText().toString().contains("文字"),"Recycled record updates without duplicate");
            s.values.put(MessageDetailsSettings.ENABLED.id(),false);ViewGroup.failRemove=true;
            try{s.registry.apply(s.values,3180);Handler.drain();s.registry.apply(s.values,3180);check(s.registry.states().get(ID).equals("FAILED"),"Failed UI cleanup retained for retry");}finally{ViewGroup.failRemove=false;}
            s.errors.clear();s.apply();s.healthy();check(body.getChildCount()==2,"Retry removes only owned record label");
        }
        System.out.println("PASS production nested full/item/payload binding, original time/type/content click, recycled rows, record enum/placement, disable and failed UI cleanup retry; Android geometry is a fixture");
    }
    private static Object findOwnedMessageRuntime(Object value, Set<Object> visited, int depth) throws Exception {
        if (value == null || depth > 12 || !visited.add(value)) return null;
        Class<?> type = value.getClass();
        if (type.getName().equals("com.nice.mm.runtime.host.message.MessageDetailsRuntime")) return value;
        if (value instanceof Iterable<?> items) {
            for (Object item : items) {
                Object found = findOwnedMessageRuntime(item, visited, depth + 1);
                if (found != null) return found;
            }
            return null;
        }
        if (!type.getName().startsWith("com.nice.mm.")) return null;
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                try {
                    field.setAccessible(true);
                    Object found = findOwnedMessageRuntime(field.get(value), visited, depth + 1);
                    if (found != null) return found;
                } catch (ReflectiveOperationException | RuntimeException ignored) { }
            }
        }
        return null;
    }
    private static void finderCleanup() throws Exception {
        try (var s = new Session()) {
            s.set(ID, true);
            s.healthy();
            Object session = field(s.context, FeatureContext.class, "session");
            Object scope = field(session, com.nice.mm.core.feature.FeatureController.Session.class, "resources");
            Object runtime = findOwnedMessageRuntime(
                    field(scope, com.nice.mm.core.lifecycle.ResourceScope.class, "resources"),
                    Collections.newSetFromMap(new IdentityHashMap<>()), 0);
            check(runtime != null, "Locate the installed generation's production message runtime");
            Method cleanup = runtime.getClass().getDeclaredMethod(
                    "removeTaggedMessageDetailsViews", View.class, View.class);
            cleanup.setAccessible(true);
            Class<?> columns = Class.forName("com.nice.mm.runtime.host.message.MessageDetailsFinderColumn");
            Object companion = columns.getField("Companion").get(null);
            Method wrap = companion.getClass().getMethod("wrap", View.class);
            for (int cycle = 0; cycle < 20; cycle++) {
                final int round = cycle;
                mainThread(() -> {
                    var host = new LinearLayout(APP);
                    var card = new View(APP);
                    var params = new LinearLayout.LayoutParams(320, 180);
                    host.addView(card, params);
                    ViewGroup column = (ViewGroup) wrap.invoke(companion, card);
                    var label = new TextView(APP);
                    label.setTag("nice_message_details_view");
                    column.addView(label, new LinearLayout.LayoutParams(-1, -2));
                    cleanup.invoke(runtime, host, label);
                    check(label.getParent() == column && card.getParent() == column && column.getChildCount() == 2,
                            "Production keep-label cleanup preserves the wrapped card, cycle " + round);
                    cleanup.invoke(runtime, host, null);
                    check(host.getChildCount() == 1 && host.getChildAt(0) == card,
                            "Production cleanup restores Finder card at its native slot, cycle " + round);
                    check(card.getParent() == host && card.getLayoutParams() == params,
                            "Production cleanup preserves native card identity and parameters, cycle " + round);
                    check(label.getParent() == null && column.getChildCount() == 0 && column.getParent() == null,
                            "Production cleanup removes label and detached Finder column, cycle " + round);
                    cleanup.invoke(runtime, host, null);
                    check(host.getChildCount() == 1 && host.getChildAt(0) == card,
                            "Repeated production cleanup remains harmless, cycle " + round);
                    return null;
                });
            }
            s.healthy();
        }
        System.out.println("PASS installed production MessageDetailsRuntime cleanup: Finder label removal restores card, safely skips the invalidated child index, preserves slot/params, and remains idempotent across 20 cycles");
    }
    private static Object call(Object target,String name,Class<?>[] args,Object... values) throws Exception {
        try{return target.getClass().getMethod(name,args).invoke(target,values);}catch(InvocationTargetException failure){if(failure.getCause() instanceof Exception e)throw e;throw new AssertionError(failure.getCause());}
    }
    private static final class Reply extends ResultReceiver {
        final List<Integer> codes=new CopyOnWriteArrayList<>();final List<Bundle> data=new CopyOnWriteArrayList<>();
        Reply(){super(null);}protected void onReceiveResult(int code,Bundle value){codes.add(code);if(value!=null)data.add(value);}
    }
    private static Object bridge(Session s) throws Exception {
        var resources=new com.nice.mm.runtime.host.message.MessageResources(s.context);
        var type=Class.forName("com.nice.mm.runtime.host.message.MessageContentBridge");
        return type.getConstructor(FeatureContext.class,Application.class,com.nice.mm.runtime.host.message.MessageResources.class).newInstance(s.context,APP,resources);
    }
    private static ResultReceiver show(Object bridge,String raw,String display,Reply dismiss) throws Exception {
        Looper.onMain(()->{try{call(bridge,"show",new Class<?>[]{android.content.Context.class,String.class,String.class,String.class,String.class,List.class},APP,"room@chatroom","消息详情",raw,display,List.of("wxid_test"));}catch(Exception error){throw new RuntimeException(error);}});
        return android.content.Context.launched.getParcelableExtra("details");
    }
    private static void request(ResultReceiver remote,int index,Reply reply,Reply dismiss) {
        Bundle data=new Bundle();data.putInt("index",index);data.putParcelable("reply",reply);if(dismiss!=null)data.putParcelable("dismiss",dismiss);remote.send(1,data);Handler.drain();
    }
    private static void send(ResultReceiver remote,String text,Reply reply){Bundle data=new Bundle();data.putString("text",text);data.putParcelable("reply",reply);remote.send(2,data);Handler.drain();}
    private static void bridgeCases() throws Exception {
        try(var s=new Session()) {
            s.set(ID,true);s.healthy();Object bridge=bridge(s);Reply dismiss=new Reply();
            String raw="甲".repeat(70000),display="乙".repeat(100000);var remote=show(bridge,raw,display,dismiss);var reply=new Reply();
            request(remote,0,reply,dismiss);check(reply.data.size()==1&&reply.data.get(0).getInt("count")==4,"Pull delivers one bounded chunk");
            request(remote,1,reply,null);request(remote,2,reply,null);request(remote,3,reply,null);
            check(reply.data.stream().map(v->v.getString("raw")).reduce("",String::concat).equals(raw),"Raw chunk reconstruction");
            check(reply.data.stream().map(v->v.getString("initial")).reduce("",String::concat).equals(display),"Formatted chunk reconstruction");
            check(field(bridge,bridge.getClass(),"snapshot")==null,"Snapshot released after final chunk");
            var old=remote;var newer=show(bridge,"new","new",new Reply());var late=new Reply();request(old,0,late,null);check(late.codes.equals(List.of(-1)),"Old content callback rejected");
            var sent=new Reply();send(newer,"worker text",sent);s.await();check(sent.codes.equals(List.of(1)),"Text enqueued on managed worker");
            check(com.tencent.mm.modelbase.r1.sent.size()==1,"Exactly one text request");
            var xmlReply=new Reply();send(newer,"<appmsg><type>5</type></appmsg>",xmlReply);s.await();
            check(xmlReply.codes.equals(List.of(1))&&com.tencent.mm.pluginsdk.model.app.k0.xmlSent==1,"AppMsg sent via production worker XML sender");
            remote=show(bridge,"x","x",new Reply());var second=new Reply();
            com.tencent.mm.modelbase.r1.entered=new CountDownLatch(1);com.tencent.mm.modelbase.r1.release=new CountDownLatch(1);
            send(remote,"first in flight",second);check(com.tencent.mm.modelbase.r1.entered.await(3,TimeUnit.SECONDS),"Native send entered");
            var duplicate=new Reply();send(remote,"duplicate",duplicate);check(duplicate.codes.equals(List.of(0)),"Concurrent send rejected");
            var replacement=show(bridge,"next","next",new Reply());send(replacement,"other window duplicate",duplicate);check(duplicate.codes.size()==2&&duplicate.codes.get(1)==0,"Cross-window send remains reserved");
            com.tencent.mm.modelbase.r1.release.countDown();s.await();check(second.codes.isEmpty(),"Late old-window send result is inert");
            com.tencent.mm.modelbase.r1.entered=null;com.tencent.mm.modelbase.r1.release=null;
            int count=com.tencent.mm.modelbase.r1.sent.size();b41.y1.current="different-account";send(replacement,"wrong account",new Reply());s.await();Handler.drain();check(com.tencent.mm.modelbase.r1.sent.size()==count,"Account replacement refuses sending");b41.y1.current="fixture-account";
            ((AutoCloseable)bridge).close();
        }finally{com.tencent.mm.modelbase.r1.entered=null;com.tencent.mm.modelbase.r1.release=null;b41.y1.current="fixture-account";}
        try(var s=new Session()) {
            s.set(ID,true);Object bridge=bridge(s);var remote=show(bridge,"expires","expires",new Reply());Handler.expire();var reply=new Reply();request(remote,0,reply,null);check(reply.codes.equals(List.of(-1)),"Unclaimed snapshot expires");((AutoCloseable)bridge).close();
        }
        System.out.println("PASS real content bridge pull chunks, raw preservation, old windows, native worker send, cross-window duplicate refusal, account replacement and timeout release; Binder transport is a JVM boundary");
    }
    private static void cardLayoutWork() {
        class Row extends FrameLayout {
            Runnable pending;
            boolean reject;
            int posts;
            Row() { super(APP); }
            @Override public boolean post(Runnable task) {
                posts++;
                if (reject) return false;
                check(pending == null, "One pending card check");
                pending = task;
                return true;
            }
            @Override public boolean removeCallbacks(Runnable task) {
                if (task == pending) pending = null;
                return true;
            }
            void request() { getViewTreeObserver().global.forEach(listener -> listener.onGlobalLayout()); }
            void draw() {
                new java.util.ArrayList<>(getViewTreeObserver().pre).forEach(listener ->
                        check(listener.onPreDraw(), "Card must never block drawing"));
            }
            void layoutFrame() { request(); draw(); }
            void deliver() { Runnable task = pending; pending = null; task.run(); }
        }
        var observer = new com.nice.mm.runtime.host.message.MessageDetailsLayoutObserver();
        Row row = new Row();
        var inner = new FrameLayout(APP);
        var label = new TextView(APP);
        row.addView(inner); inner.addView(label);
        int[] callbacks = {0};
        observer.observe(row, label, (view, text) -> {
            check(view == row && text == label, "Current row and label");
            callbacks[0]++; return kotlin.Unit.INSTANCE;
        });
        Runnable first = row.pending;
        row.deliver();
        int initial = row.posts;
        for (int i = 0; i < 120; i++) {
            row.request(); row.request(); row.draw();
            if (row.pending != null) row.deliver();
        }
        System.out.println("Card layout stable frames=120 post attempts=" + (row.posts - initial));
        check(callbacks[0] == 1 && initial == 1 && row.posts == initial, "Stable layouts must not post card work");
        inner.layout(5, 0, 100, 90); row.layoutFrame();
        check(row.pending == first, "Reuse task within one attachment");
        row.deliver();
        row.request(); label.setAlpha(0.25f); row.draw(); row.deliver();
        check(callbacks[0] == 3, "Nested change and late label alpha despite stable row bounds");
        label.setVisibility(View.GONE);
        row.reject = true; row.layoutFrame(); row.reject = false;
        check(row.pending == null, "Rejected post keeps geometry uncommitted");
        row.layoutFrame(); row.deliver();
        check(callbacks[0] == 4, "Rejected card post recovers on the next real layout");
        label.setVisibility(View.VISIBLE); row.layoutFrame();
        label.setVisibility(View.GONE); row.layoutFrame(); row.deliver();
        check(callbacks[0] == 4, "Reverted geometry must not rebind");
        label.setVisibility(View.VISIBLE); row.layoutFrame();
        row.attaches.forEach(listener -> listener.onViewDetachedFromWindow(row));
        check(row.pending == null && row.getViewTreeObserver().global.isEmpty()
                && row.getViewTreeObserver().pre.isEmpty(), "Detach cancels card work");
        row.attaches.forEach(listener -> listener.onViewAttachedToWindow(row));
        first.run();
        check(callbacks[0] == 4 && row.pending != null, "Stale callback cannot drain a new attachment");
        row.deliver();
        check(callbacks[0] == 5, "Reattached card revalidated");
        // Reach the 256-node walk boundary with the label beyond the last recorded node.
        row.removeView(inner);
        for (int i = 0; i < 256; i++) row.addView(new FrameLayout(APP));
        row.addView(inner); row.layoutFrame(); row.deliver();
        row.getChildAt(254).layout(0, 0, 11, 10); row.layoutFrame(); row.deliver();
        row.getChildAt(255).layout(0, 0, 22, 20); row.layoutFrame();
        check(callbacks[0] == 7 && row.pending == null, "Geometry stops at 256 nodes");
        label.setAlpha(0.75f); row.layoutFrame(); row.deliver();
        check(callbacks[0] == 8, "Label beyond the bounded subtree remains observed");
        row.removeViewAt(0); row.layoutFrame();
        Runnable retired = row.pending;
        observer.clear(); retired.run();
        check(row.pending == null && row.attaches.isEmpty() && row.getViewTreeObserver().global.isEmpty()
                && row.getViewTreeObserver().pre.isEmpty() && callbacks[0] == 8, "Close releases pending card work");
        var rows = new java.util.ArrayList<Row>();
        for (int index = 0; index < 256; index++) {
            var next = new Row();
            var nextLabel = new TextView(APP);
            next.addView(nextLabel);
            rows.add(next);
            observer.observe(next, nextLabel, (view, text) -> kotlin.Unit.INSTANCE);
            next.deliver();
        }
        try {
            observer.observe(row, label, (view, text) -> kotlin.Unit.INSTANCE);
            throw new AssertionError("257th card admitted");
        } catch (java.util.concurrent.RejectedExecutionException expected) {
            check(row.attaches.isEmpty() && row.getViewTreeObserver().pre.isEmpty()
                    && row.getViewTreeObserver().global.isEmpty() && row.pending == null, "No rejected card residue");
        }
        observer.cancel(rows.get(0));
        observer.observe(row, label, (view, text) -> kotlin.Unit.INSTANCE);
        check(row.pending != null, "Card slot reusable after cancel");
        rows.add(row);
        observer.clear();
        for (var next : rows) check(next.attaches.isEmpty() && next.getViewTreeObserver().pre.isEmpty()
                && next.getViewTreeObserver().global.isEmpty() && next.pending == null, "Card capacity fully released");
        System.out.println("PASS stable card, nested geometry, rejected post, late callback, 256-node edge and close");
    }
    public static void main(String[] args) throws Exception { cardLayoutWork();finderCleanup();lifecycle();rollback();bindings();positionAdapterFallbacks();plainRowRecycling();bridgeCases();}
}
