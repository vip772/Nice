package com.nice.mm.runtime;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import android.app.Application;
import android.content.ContentResolver;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.RelativeLayout;
import android.widget.TextView;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.config.*;
import com.nice.mm.runtime.features.bubble.MessageBubbleFeature;
import com.nice.mm.runtime.features.textcolor.MessageTextColorFeature;
import com.nice.mm.runtime.host.bubble.*;
import com.nice.mm.runtime.host.monet.MonetUiTheme;
import io.github.libxposed.api.XposedInterface;
import java.io.*;
import java.lang.ref.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
/** Actual production sources; media/bitmap/widget/native ABI are deliberate JVM doubles. */
public final class MessageBubbleChecks {
    static final Application APP=new Application();
    static final String ID=MessageBubbleSettings.ID;
    static final int ORIGINAL=0xffeeeeee;
    static void check(boolean value,String label){if(!value)throw new AssertionError(label);}
    interface Work{void run()throws Exception;}
    static void rejects(Work work)throws Exception{try{work.run();throw new AssertionError("Expected capacity refusal");}catch(RejectedExecutionException|IllegalStateException|IOException expected){}}
    static Object field(Object target,String name)throws Exception{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
    static Method item()throws Exception{return xl5.g.class.getMethod("h",vv5.s0.class,vv5.c.class,int.class,int.class,boolean.class,List.class);}
    static Method full()throws Exception{return com.tencent.mm.ui.chatting.adapter.k.class.getMethod("E0",vv5.s0.class,int.class);}
    static String reference(byte[] bytes)throws Exception{
        String id=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))+".image";
        ContentResolver.media.put(id,bytes);return "nice-media:"+id;
    }
    static int id(String name){return APP.getResources().getIdentifier(name,"id","com.tencent.mm");}
    public static class FaultText extends TextView {
        boolean failAfterBackground,failRestore,failText;
        Drawable nativeBackground;
        FaultText(){super(APP);}
        @Override public void setBackground(Drawable value){
            if(failRestore&&value==nativeBackground)throw new IllegalStateException("fixture restore refusal");
            super.setBackground(value);
            if(failAfterBackground){failAfterBackground=false;super.setPadding(44,45,46,47);throw new IllegalStateException("fixture background after write");}
        }
        @Override public void setTextColor(int color){super.setTextColor(color);if(failText){failText=false;throw new IllegalStateException("fixture text after write");}}
    }
    static final class Row {
        final RelativeLayout root=new RelativeLayout(APP);
        final FaultText text=new FaultText();
        final Drawable background=new Drawable();
        final vv5.s0 holder=new vv5.s0();
        final com.tencent.mm.ui.chatting.viewitems.BubbleHolder nativeHolder=new com.tencent.mm.ui.chatting.viewitems.BubbleHolder();
        final com.tencent.mm.storage.e9 message=new com.tencent.mm.storage.e9();
        final com.tencent.mm.ui.chatting.adapter.k adapter=new com.tencent.mm.ui.chatting.adapter.k();
        Row(){
            text.setId(id("bkl"));text.setText("hello body");text.setTextColor(ORIGINAL);
            text.nativeBackground=background;text.setBackground(background);text.setPadding(2,3,8,9);
            root.addView(text);root.setTag(nativeHolder);holder.itemView=root;nativeHolder.clickArea=text;nativeHolder.body=text;
            message.field_msgId=1;message.field_msgSvrId=2;message.field_type=1;message.field_content="hello body";message.field_talker="room@chatroom";
            adapter.data.add(message);
        }
    }
    static final class Run implements AutoCloseable {
        final List<Throwable> errors=new ArrayList<>();
        final RuntimeServices services=new RuntimeServices(api(),errors::add);
        final ConfigSchema schema=ConfigSchema.standard();
        final Map<String,Object> values=new HashMap<>(schema.defaults());
        final FeatureRegistry registry=new FeatureRegistry(schema,services,"com.tencent.mm",errors::add);
        final List<BubbleImageOwner> generations=new ArrayList<>();
        Run()throws Exception {
            new File(System.getProperty("nice.install.files")).mkdirs();
            register(ID,context->{MessageBubbleFeature.install(context,APP);Object renderer=currentBubble();generations.add((BubbleImageOwner)field(renderer,"images"));});
            register(MessageTextColorSettings.ID,context->MessageTextColorFeature.install(context,APP));
            String ref=reference(new byte[]{1,2,3});
            for(var slot:MessageBubbleSettings.Slot.values())values.put(slot.setting().id(),ref);
            for(var key:List.of(MessageTextColorSettings.LEFT_LIGHT,MessageTextColorSettings.RIGHT_LIGHT,MessageTextColorSettings.LEFT_DARK,MessageTextColorSettings.RIGHT_DARK))values.put(key.id(),"#FF315579");
        }
        void register(String id,FeatureRegistry.Installer installer){registry.register(FeatureDefinitions.all().stream().filter(d->d.id().equals(id)).findFirst().orElseThrow(),installer);}
        Object currentBubble()throws Exception{Field f=BubbleTextHandoff.class.getDeclaredField("bubble");f.setAccessible(true);return ((WeakReference<?>)f.get(null)).get();}
        void apply(boolean enabled){values.put(MessageBubbleSettings.ENABLED.id(),enabled);flush();}
        void flush(){for(int n=0;n<3;n++){registry.apply(values,3180);Handler.drain();}}
        Object invoke(Method method,Object receiver,Object[] args,Callable<Object> nativeBody)throws Throwable{
            var hook=nativeHooks.get(method);check(hook!=null,"native hook installed "+method);
            int[] calls={0};Throwable[] failure={null};Object[] result={null};
            var chain=(XposedInterface.Chain)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{XposedInterface.Chain.class},(self,m,a)->switch(m.getName()){
                case "getThisObject"->receiver;case "getArgs"->Arrays.asList(args);
                case "proceed","proceedWith"->{check(++calls[0]==1,"native at most once");yield nativeBody.call();}
                default->throw new AssertionError(m);
            });
            Looper.onMain(()->{try{result[0]=hook.intercept(chain);}catch(Throwable e){failure[0]=e;}});
            check(calls[0]==1,"native exactly once");if(failure[0]!=null)throw failure[0];return result[0];
        }
        void bind(Row row)throws Throwable{bind(row,()->null);}
        void bind(Row row,Callable<Object> body)throws Throwable{invoke(item(),new xl5.g(),new Object[]{row.holder,new BubbleItem(row.message),0,0,false,List.of()},body);}
        void fullBind(Row row)throws Throwable{invoke(full(),row.adapter,new Object[]{row.holder,0},()->{try{bind(row);}catch(Throwable t){throw new RuntimeException(t);}return null;});}
        void healthy(){if(!errors.isEmpty())for(var e:errors)e.printStackTrace();check(errors.isEmpty(),"no unexpected production failures");check(registry.states().get(ID).equals("ENABLED"),"bubble enabled");}
        /** Deterministic reachability double: after checking live aliases retain debt, model their collection.
         * No System.gc, no claim about real Bitmap/render-cache collection or device retirement latency. */
        void collectFixtureAliases()throws Exception{for(var owner:generations)for(Object value:(List<?>)field(owner,"retired"))((Reference<?>)value).clear();}
        @Override public void close()throws Exception{
            values.put(MessageBubbleSettings.ENABLED.id(),false);values.put(MessageTextColorSettings.ENABLED.id(),false);flush();
            collectFixtureAliases();flush();registry.close();Handler.drain();registry.close();services.close();released(services);
            check(budget(services,RuntimeServices.class,"cacheBytes")==0,"all image/state reservation debt released after fixture alias exit");
            check(Handler.pending()==0,"owned callbacks drained");
        }
    }
    static MessageBubbleImage.Asset asset(Bitmap bitmap){return new MessageBubbleImage.Asset(bitmap,null,null,0xff000000);}
    static void imageOwners()throws Exception {
        var bitmaps=new ArrayList<Bitmap>();AtomicInteger loads=new AtomicInteger();
        var owner=new BubbleImageOwner(()->true,(ref,active)->{loads.incrementAndGet();Bitmap b=new Bitmap(4,4,0xffffffff);bitmaps.add(b);return asset(b);});
        var refs=new EnumMap<MessageBubbleSettings.Slot,String>(MessageBubbleSettings.Slot.class);
        for(var slot:MessageBubbleSettings.Slot.values())refs.put(slot,"nice-media:"+"a".repeat(63)+Integer.toHexString(slot.ordinal())+".image");
        owner.prepare(refs);check(loads.get()==14,"all 14 original slots can coexist");owner.close();check(owner.cleanupComplete(),"unpublished image close complete without GC");
        check(bitmaps.stream().allMatch(Bitmap::isRecycled),"all unpublished outputs recycled");
        bitmaps.clear();loads.set(0);
        owner=new BubbleImageOwner(()->true,(ref,active)->{loads.incrementAndGet();Bitmap b=new Bitmap(4,4,0xffffffff);bitmaps.add(b);return asset(b);});
        refs.replaceAll((slot,ref)->"nice-media:"+"a".repeat(64)+".image");owner.prepare(refs);check(loads.get()==1,"same immutable attachment deduplicated");
        var aliases=new ArrayList<Drawable>();for(int i=0;i<512;i++)aliases.add(owner.choose(MessageBubbleSettings.Kind.GENERAL,false,false,false).getDrawable());
        BubbleImageOwner bounded=owner;rejects(()->bounded.choose(MessageBubbleSettings.Kind.GENERAL,false,false,false));
        owner.close();check(!owner.cleanupComplete()&&!bitmaps.get(0).isRecycled(),"published aliases retain budget and are never explicitly recycled");
        AtomicBoolean active=new AtomicBoolean(true);bitmaps.clear();
        var cancelled=new BubbleImageOwner(active::get,(ref,gate)->{Bitmap b=new Bitmap(4,4,0xffffffff);bitmaps.add(b);active.set(false);return asset(b);});
        rejects(()->cancelled.prepare(refs));check(cancelled.cleanupComplete()&&bitmaps.get(0).isRecycled(),"cancelled unreceived output released");
        Bitmap over=new Bitmap(4,4,0xffffffff);over.fixtureAllocation=8*1024*1024+1;
        var oversized=new BubbleImageOwner(()->true,(ref,gate)->asset(over));rejects(()->oversized.prepare(refs));check(over.isRecycled()&&oversized.cleanupComplete(),"allocation stride capacity refusal returns unpublished output");
        System.out.println("PASS production image owner: 14 slots, dedup, 512/513 aliases, unpublished recycle, published debt, cancellation and allocation refusal");
    }
    static void binding()throws Throwable{
        try(var run=new Run()){
            run.apply(true);Row row=new Row();int reads=ContentResolver.opens;run.bind(row);run.healthy();
            check(row.text.getBackground()!=row.background,"actual item installer applies image");
            check(row.text.getPaddingLeft()==5&&row.text.getPaddingRight()==5,"source symmetric ordinary image padding");
            check(row.text.getCurrentTextColor()==0xff000000,"source contrast threshold on white image");
            Drawable alias=row.text.getBackground();
            for(int i=0;i<20;i++)run.bind(row,()->{check(row.text.getBackground()==row.background,"restore before native rebind");return null;});
            check(ContentResolver.opens==reads,"main binds never reopen media");
            var nativeFailure=new IllegalArgumentException("native identity fixture");
            try{run.bind(row,()->{throw nativeFailure;});throw new AssertionError("native failure lost");}catch(IllegalArgumentException e){check(e==nativeFailure,"native failure preserved exactly");}
            check(row.text.getBackground()==row.background,"no apply after native failure");
            run.bind(row);row.text.setTextColor(0xff765432);Drawable later=new Drawable();row.text.setBackground(later);row.text.setPadding(7,8,9,10);run.apply(false);
            check(row.text.getBackground()==later&&row.text.getCurrentTextColor()==0xff765432,"host writes not overwritten");
            check(row.text.getPaddingLeft()==7,"native padding write preserved");
            check(budget(run.services,RuntimeServices.class,"cacheBytes")==120L*1024*1024,"published external alias keeps image envelope charged after renderer exit");
            check(alias!=null,"alias retained for reachability assertion");
        }
        for(boolean outgoing:new boolean[]{false,true})for(boolean dark:new boolean[]{false,true})for(boolean separate:new boolean[]{false,true})try(var run=new Run()){
            run.values.put(MessageBubbleSettings.SEPARATE_DARK_MODE.id(),separate);
            android.content.res.Resources.mode=dark?32:0;run.apply(true);Row row=new Row();row.message.field_isSend=outgoing?1:0;run.bind(row);run.healthy();
            check(row.text.getBackground()!=row.background,"all source direction/day combinations");
        }finally{android.content.res.Resources.mode=0;}
        for(int type:new int[]{1,34,50,1000052,1000053,10000,64,570425393,603979825,889192497,922746929,-1879048191,1077936177})try(var run=new Run()){
            run.apply(true);Row row=new Row();row.message.field_type=type;run.bind(row);run.healthy();check(row.text.getBackground()!=row.background,"source type "+type);
        }
        try (var run = new Run()) {
            run.apply(true);
            Row row = new Row();
            row.message.field_type = 3;
            row.message.field_content = "hongbao solitaire".repeat(1024);
            run.bind(row);
            check(row.text.getBackground() == row.background, "non-app plain body cannot enable image bubbles");
            for (String body : List.of("<APPMSG><TYPE>2001</TYPE></APPMSG>",
                    "<WCPAYINFO><transferid>x</transferid></WCPAYINFO>")) {
                row.message.field_content = body;
                run.bind(row);
                check(row.text.getBackground() != row.background, "mixed-case XML fallback on non-app type");
            }
            row.message.field_type = 49;
            row.message.field_content = "receivehongbao";
            run.bind(row);
            check(row.text.getBackground() != row.background, "app payload without markup still classified");
            run.healthy();
        }
        for(String appType:new String[]{"57","53","2001","2000","2011"})try(var run=new Run()){
            run.apply(true);Row row=new Row();row.message.field_type=49;row.message.field_content="<appmsg><type>"+appType+"</type><title>hello body</title></appmsg>";run.bind(row);run.healthy();check(row.text.getBackground()!=row.background,"source app kind "+appType);
        }
        try(var run=new Run()){
            run.apply(true);Row row=new Row();for(int type:new int[]{3,43,47}){row.message.field_type=type;run.bind(row);check(row.text.getBackground()==row.background,"unsupported card not restyled");}
            row.message.field_type=49;row.message.field_content="<appmsg><type>19</type><refermsg>x</refermsg></appmsg>";run.bind(row);check(row.text.getBackground()==row.background,"chat record not treated as quote bubble");run.healthy();
        }
        System.out.println("PASS production exact item binding/source types, 8 day/direction modes, native-once/failure, rebind, comparison restore and no bind I/O");
    }
    static Row fallbackRow() {
        Row row = new Row();
        row.nativeHolder.clickArea = null;
        row.nativeHolder.body = null;
        return row;
    }
    static void fallbackLookup() throws Throwable {
        try (var run = new Run()) {
            run.apply(true);
            Row row = fallbackRow();
            // bkl is the first lookup. The later brp lookup must still prefer the first DFS hit.
            RelativeLayout branch = new RelativeLayout(APP);
            TextView nested = new TextView(APP), sibling = new TextView(APP);
            Drawable first = new Drawable(), second = new Drawable();
            nested.setId(id("brp"));
            sibling.setId(id("brp"));
            nested.setBackground(first);
            sibling.setBackground(second);
            branch.addView(nested);
            row.root.addView(branch);
            row.root.addView(sibling);
            run.bind(row);
            run.healthy();
            check(row.text.getBackground() != row.background, "text via tree fallback");
            check(nested.getBackground() != first && sibling.getBackground() == second,
                    "indexed lookup keeps first DFS hit ahead of shallower sibling");
            run.bind(row, () -> {
                check(nested.getBackground() == first && row.text.getBackground() == row.background,
                        "restore both fallback targets before native reuse");
                branch.removeView(nested);
                return null;
            });
            run.healthy();
            check(nested.getBackground() == first && sibling.getBackground() != second,
                    "reused root resolves the surviving sibling");
            run.apply(false);
            check(sibling.getBackground() == second && row.text.getBackground() == row.background,
                    "restore current fallback targets on disable");
        }
        for (boolean deep : new boolean[]{true, false}) {
            try (var run = new Run()) {
                run.apply(true);
                Row row = fallbackRow();
                RelativeLayout parent = row.root;
                if (deep) {
                    for (int i = 0; i < 32; i++) {
                        RelativeLayout next = new RelativeLayout(APP);
                        parent.addView(next);
                        parent = next;
                    }
                } else {
                    // Root and bkl already count. The first child has pending siblings.
                    RelativeLayout branch = new RelativeLayout(APP);
                    row.root.addView(branch, 0);
                    for (int i = 3; i < 2048; i++) row.root.addView(new View(APP));
                    parent = branch;
                }
                run.bind(row);
                run.healthy();
                check(row.text.getBackground() != row.background, "exact tree limit accepted");
                parent.addView(new View(APP));
                run.bind(row);
                Handler.drain();
                check(run.errors.stream().anyMatch(e -> "Bubble tree capacity".equals(e.getMessage())),
                        "tree overflow rejected at " + (deep ? "depth 33" : "node 2049"));
                check(row.text.getBackground() == row.background, "overflow leaves native background intact");
            }
        }
        System.out.println("PASS bubble fallback DFS, duplicate IDs, row reuse, restore, depth 32/33 and nodes 2048/2049");
    }
    static void extraBoundaries()throws Throwable {
        try(var run=new Run()) {
            run.apply(true);Row row=new Row();run.bind(row);row.text.setPadding(17,18,19,20);run.apply(false);
            check(row.text.getPaddingLeft()==17&&row.text.getPaddingTop()==18,"padding-only native write preserved while image still installed");
        }
        try(var run=new Run()) {
            run.values.put(MessageBubbleSettings.Slot.RED_PACKET_LEFT_LIGHT.setting().id(), "");
            run.values.put(MessageBubbleSettings.Slot.RED_PACKET_LEFT_DARK.setting().id(), "");
            run.apply(true);Row row=new Row();row.message.field_type=49;row.message.field_content="<appmsg><type>2001</type></appmsg>";run.bind(row);
            check(row.text.getBackground()==row.background,"missing redpacket never substitutes ordinary bubble");run.healthy();
        }
        try(var run=new Run()) {
            run.values.put(MessageBubbleSettings.SEPARATE_DARK_MODE.id(),true);
            run.values.put(MessageBubbleSettings.Slot.LEFT_DARK.setting().id(), "");
            android.content.res.Resources.mode=32;run.apply(true);Row row=new Row();run.bind(row);check(row.text.getBackground()!=row.background,"missing dark falls back to same-kind light");run.healthy();
        }finally{android.content.res.Resources.mode=0;}
        try(var run=new Run()) {
            run.apply(true);var rows=new ArrayList<Row>();for(int i=0;i<256;i++){Row row=new Row();rows.add(row);run.bind(row);}
            run.healthy();check(rows.stream().allMatch(row->row.text.getBackground()!=row.background),"256-row exact restoration boundary");
            Row refused=new Row();run.bind(refused);Handler.drain();check(!run.errors.isEmpty(),"257th live row refuses without eviction");
            check(rows.stream().allMatch(row->row.text.getBackground()==row.background)&&refused.text.getBackground()==refused.background,"capacity failure restores all previous obligations");
        }
        try(var run=new Run()) {
            // Force image reservation refusal before decode, without relaxing any production quota.
            var extra=new FeatureRegistry(run.schema,run.services,"com.tencent.mm",run.errors::add);
            var def=FeatureDefinitions.all().stream().filter(d->d.id().equals(ID)).findFirst().orElseThrow();
            extra.register(def,context->{context.<String,Object>cache().put("occupied",new Object(),128L*1024*1024);MessageBubbleFeature.install(context,APP);});
            run.values.put(MessageBubbleSettings.ENABLED.id(),true);int before=ContentResolver.opens;
            extra.apply(run.values,3180);Handler.drain();check(!run.errors.isEmpty()&&ContentResolver.opens==before,"weighted refusal occurs before attachment open/decode");
            extra.close();Handler.drain();extra.close();check(budget(run.services,RuntimeServices.class,"cacheBytes")==0,"refused image envelope returns unaccepted resources");
        }
        System.out.println("PASS padding-only host writes, missing category/native fallback, dark fallback, 256/257 row boundary and pre-I/O weighted refusal");
    }
    static void sources()throws Exception {
        var source=new BubbleImageSource(APP);String good=reference(new byte[]{40,41});
        Bitmap decoded=new Bitmap(4,4,0xffffffff);BitmapFactory.fixture=decoded;
        AtomicInteger checks=new AtomicInteger();rejects(()->source.load(good,()->checks.incrementAndGet()<5));
        check(decoded.isRecycled(),"cancel after decode returns unreceived bitmap");BitmapFactory.fixture=null;source.close();check(source.cleanupComplete(),"cancel cleanup complete");
        var corrupt=new BubbleImageSource(APP);String fake="f".repeat(64)+".image";ContentResolver.media.put(fake,new byte[]{50});
        rejects(()->corrupt.load("nice-media:"+fake,()->true));corrupt.close();check(corrupt.cleanupComplete(),"digest refusal leaves no scratch debt");
        var mainAbort=new BubbleImageSource(APP);Looper.onMain(mainAbort::close);check(mainAbort.cleanupComplete(),"main close is flag-only without a file");
        class RefusingFile extends File { boolean refuse=true;RefusingFile(){super(APP.getCacheDir(),"fixture-unremoved");}@Override public boolean exists(){return refuse;}@Override public boolean delete(){return !refuse;} }
        var failed=new BubbleImageSource(APP);RefusingFile file=new RefusingFile();Field temp=BubbleImageSource.class.getDeclaredField("temporary");temp.setAccessible(true);temp.set(failed,file);
        rejects(failed::close);check(!failed.cleanupComplete(),"failed scratch deletion remains owned");file.refuse=false;failed.close();check(failed.cleanupComplete(),"subsequent control retries scratch cleanup");
        System.out.println("PASS actual source digest validation, post-decode cancellation recycle, main flag-only close and scratch deletion debt/retry");
    }
    static void failures()throws Throwable{
        for(boolean failText:new boolean[]{false,true})try(var run=new Run()){
            run.apply(true);Row row=new Row();if(failText)row.text.failText=true;else row.text.failAfterBackground=true;run.bind(row);Handler.drain();
            check(!run.errors.isEmpty(),"partial setter failure reported");check(row.text.getBackground()==row.background,"post-write failure rolls back background");check(row.text.getCurrentTextColor()==ORIGINAL,"post-write text failure restored");
        }
        try(var run=new Run()){
            run.apply(true);Row row=new Row();run.bind(row);row.text.failRestore=true;run.apply(false);
            check(budget(run.services,RuntimeServices.class,"cacheBytes")==128L*1024*1024,"failed restoration retains both image and state debt");
            row.text.failRestore=false;run.flush();check(row.text.getBackground()==row.background,"explicit control retries failed restoration");
        }
        try(var run=new Run()){
            failTarget=item();run.apply(true);failTarget=null;check(!run.errors.isEmpty()&&nativeHooks.isEmpty(),"native install failure rolls back owned outputs");
            run.apply(false);run.apply(true);Row row=new Row();run.bind(row);check(row.text.getBackground()!=row.background,"explicit retry succeeds");
        }finally{failTarget=null;}
        try(var run=new Run()){
            run.values.put(MessageBubbleSettings.Slot.LEFT_LIGHT.setting().id(),"nice-media:"+"f".repeat(64)+".image");run.apply(true);
            check(!run.errors.isEmpty()&&nativeHooks.isEmpty(),"missing attachment fails closed before installing hook");
        }
        System.out.println("PASS production partial background/text failures, retained restoration debt/control retry, install rollback and absent-media failure");
    }
    static void coexistence()throws Throwable{
        for(boolean textFirst:new boolean[]{false,true})for(boolean textClosesFirst:new boolean[]{false,true})for(int cycle=0;cycle<20;cycle++)try(var run=new Run()){
            Row row=new Row();
            if(textFirst){run.values.put(MessageTextColorSettings.ENABLED.id(),true);run.flush();run.apply(true);}else{run.apply(true);run.bind(row);run.values.put(MessageTextColorSettings.ENABLED.id(),true);run.flush();}
            run.fullBind(row);run.healthy();check(row.text.getCurrentTextColor()==0xff315579,"explicit message color priority and native baseline handoff");
            if(textClosesFirst){
                run.values.put(MessageTextColorSettings.ENABLED.id(),false);run.flush();check(row.text.getCurrentTextColor()==0xff000000,"bubble contrast reclaims after explicit color close");
                check(row.text.getBackground()!=row.background,"bubble survives message close");run.apply(false);check(row.text.getCurrentTextColor()==ORIGINAL,"no temporary bubble baseline leakage");
            }else{
                run.apply(false);check(row.text.getCurrentTextColor()==0xff315579,"message color survives bubble close");
                run.values.put(MessageTextColorSettings.ENABLED.id(),false);run.flush();check(row.text.getCurrentTextColor()==ORIGINAL,"message close restores real native color");
            }
            check(!MonetUiTheme.isForegroundProtected(row.text),"foreign foreground protection not leaked");
        }
        for(boolean bubbleFirst:new boolean[]{false,true})for(boolean bubbleClosesFirst:new boolean[]{false,true})for(int cycle=0;cycle<20;cycle++)try(var run=new Run()){
            var calls=new ArrayList<String>();AutoCloseable details;
            if(bubbleFirst){run.apply(true);details=run.services.modify(item(),"message_details",call->{calls.add("pre");Object r=call.proceed();calls.add("post");return r;});}
            else{details=run.services.modify(item(),"message_details",call->{calls.add("pre");Object r=call.proceed();calls.add("post");return r;});run.apply(true);}
            AtomicInteger recalled=new AtomicInteger(),time=new AtomicInteger();
            var a=run.services.after(item(),"anti_recall",call->recalled.incrementAndGet());var b=run.services.after(item(),"chat_time_style",call->time.incrementAndGet());
            Row row=new Row();run.bind(row);check(nativeHooks.size()==1&&calls.equals(List.of("pre","post"))&&recalled.get()==1&&time.get()==1,"one exact physical item, all direct owners");
            if(bubbleClosesFirst){run.apply(false);check(nativeHooks.size()==1,"details/observers survive bubble close");details.close();}
            else{details.close();run.bind(row);check(row.text.getBackground()!=row.background,"bubble survives details close");run.apply(false);}
            a.close();b.close();check(nativeHooks.isEmpty(),"last exact item owner releases physical hook");check(run.errors.isEmpty(),"no shared item errors");
        }
        System.out.println("PASS actual bubble/message-color 80 enable/close-order cycles, nested full/item and explicit native-baseline handoff; all exact shared item owners");
    }
    static void mediaArchive()throws Exception{
        ConfigSchema schema=ConfigSchema.standard();var values=new HashMap<String,Object>(schema.defaults());var files=new TreeMap<String,File>();
        PaymentMediaStore store=new PaymentMediaStore(APP);
        for(var slot:MessageBubbleSettings.Slot.values()){
            String ref=reference(new byte[]{(byte)(slot.ordinal()+12)});String id=ref.substring(PaymentMediaStore.PREFIX.length());
            File f=new File(System.getProperty("nice.install.files"),id);Files.write(f.toPath(),ContentResolver.media.get(id));files.put(id,f);values.put(slot.setting().id(),ref);
        }
        var bytes=new ByteArrayOutputStream();PaymentBackupArchive.write(schema,values,files,bytes);
        File staging=Files.createTempDirectory("bubble-archive-").toFile();
        try{
            var restored=PaymentBackupArchive.read(schema,new ByteArrayInputStream(bytes.toByteArray()),staging);
            check(restored.attachments().size()==14,"all 14 images actually transported");BubbleMediaValidation.validateReferences(restored.configuration(),restored.attachments());
            for(var e:restored.attachments().entrySet())store.verify(e.getKey(),e.getValue());
            var missing=new HashMap<>(restored.attachments());missing.remove(missing.keySet().iterator().next());rejects(()->BubbleMediaValidation.validateReferences(restored.configuration(),missing));
        }finally{for(File f:staging.listFiles())f.delete();staging.delete();}
        // New media owners may increase the archive ceiling, but must not displace legacy or bubble capacity.
        int bubbleSlots=MessageBubbleSettings.Slot.values().length;
        int otherSlots=CustomFriendAvatarSettings.MAX_AVATARS+FloatingHomeBarSettings.SLOTS.size();
        long otherBytes=CustomFriendAvatarSettings.MAX_AVATARS*CustomFriendAvatarSettings.MAX_FILE_BYTES
                +FloatingHomeBarSettings.SLOTS.size()*FloatingHomeBarSettings.MAX_ICON_BYTES;
        check(PaymentBackupArchive.MAX_ATTACHMENTS>=64+bubbleSlots+otherSlots
                &&PaymentBackupArchive.MAX_TOTAL_BYTES>=256L*1024*1024+bubbleSlots*MessageBubbleSettings.MAX_FILE_BYTES+otherBytes,
                "legacy and full bubble capacity remain available alongside other media");
        File over=Files.createTempFile("bubble-sparse-", ".image").toFile();try(var out=new RandomAccessFile(over,"rw")){out.setLength(MessageBubbleSettings.MAX_FILE_BYTES+1);rejects(()->BubbleMediaValidation.validateImage(over));}finally{over.delete();}
        AtomicInteger validated=new AtomicInteger();String ref=reference(new byte[]{77,1});android.net.Uri uri=android.net.Uri.parse("content://fixture/"+ref.substring(11));
        String saved=store.importDocument(APP,uri,"image",MessageBubbleSettings.MAX_FILE_BYTES,file->{validated.incrementAndGet();BubbleMediaValidation.validateImage(file);});
        check(validated.get()==1&&saved.equals(ref),"validated immutable import before publication");
        String refuse=reference(new byte[]{78,1});rejects(()->store.importDocument(APP,android.net.Uri.parse("content://fixture/"+refuse.substring(11)),"image",32,file->{throw new IOException("fixture validation refusal");}));
        check(!store.exists(refuse.substring(11)),"invalid staged image not published");
        File[] scratch=APP.getCacheDir().listFiles(f->f.getName().startsWith("nice-bubble-"));check(scratch!=null&&scratch.length==0,"all scratch files removed");
        System.out.println("PASS actual archive 14 images/config, hashes, missing/32MiB+1 refusal, validated import and no scratch residue; Android decoding is a double");
    }
    public static void main(String[] args)throws Throwable{
        imageOwners();binding();fallbackLookup();extraBoundaries();sources();failures();coexistence();mediaArchive();
        check(nativeHooks.isEmpty(),"no native hook residue at suite exit");
    }
}