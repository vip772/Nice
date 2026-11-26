package com.nice.mm.runtime.host.monet;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.drawable.*;
import android.os.Handler;
import android.view.*;
import android.widget.TextView;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.host.bubble.*;
import java.lang.ref.Reference;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.*;
/** Real renderer/core/Monet; direct applyDrawable is the bind boundary, pixel/native ABI are doubles. */
public final class BubbleMonetChecks {
    private static final int NATIVE_BG=0xffededed,NATIVE_TEXT=0xff000000,CONTRAST=0xffffffff;
    static final class RenderResources implements FeatureResources {
        final ResourceBudget bytes=new ResourceBudget(128L*1024*1024,128L*1024*1024,1);
        final ResourceBudget entries=new ResourceBudget(2,2,1);
        public TaskOwner tasks(String owner,Consumer<Throwable> errors){throw new AssertionError("renderer-only boundary");}
        public <K,V> BudgetCache<K,V> cache(String owner){return new BudgetCache<>(bytes,entries,owner,2);}
        public AutoCloseable own(String owner,AutoCloseable handle){return handle;}
        public AutoCloseable observe(Executable target,String owner,Consumer<Executable> callback){throw new AssertionError("installer exercised separately");}
    }
    static final class Renderer implements AutoCloseable {
        final RenderResources resources=new RenderResources();
        final FeatureDefinition definition=FeatureDefinitions.all().stream().filter(d->d.id().equals(MessageBubbleSettings.ID)).findFirst().orElseThrow();
        final ConfigSchema schema=FeatureDefinitions.schema(List.of(definition));
        final List<Throwable> errors=new ArrayList<>();
        final FeatureRegistry registry=new FeatureRegistry(schema,resources,"com.tencent.mm",errors::add);
        final Map<String,Object> settings=new HashMap<>(schema.defaults());
        MessageBubbleRuntime owner;BubbleImageOwner images;
        Renderer(Application app){
            settings.put(MessageBubbleSettings.ENABLED.id(),true);
            registry.register(definition,context->{
                images=new BubbleImageOwner(context::isActive,(ref,active)->new MessageBubbleImage.Asset(new Bitmap(4,4,0xff000000),null,null,CONTRAST));
                context.own(images);context.cache(images).put("images",images,120L*1024*1024);
                images.prepare(Map.of(MessageBubbleSettings.Slot.LEFT_LIGHT,"nice-media:"+"a".repeat(64)+".image"));
                var adapter=new BubbleResources(context);context.own(adapter);
                Constructor<?> ctor=Arrays.stream(MessageBubbleRuntime.class.getDeclaredConstructors()).filter(c->c.getParameterCount()==4).findFirst().orElseThrow();ctor.setAccessible(true);
                owner=(MessageBubbleRuntime)ctor.newInstance(context,app,images,adapter);
                context.own(owner);context.cache(owner).put("state",owner,8L*1024*1024);
            });
            Thread installer=new Thread(()->{try{registry.apply(settings,3180);}catch(Throwable error){errors.add(error);}},"fixture-bubble-control");
            installer.start();try{installer.join(10000);}catch(InterruptedException error){Thread.currentThread().interrupt();throw new AssertionError(error);}
            check(!installer.isAlive(),"bounded worker installation");for(Throwable error:errors)error.printStackTrace();check(errors.isEmpty()&&owner!=null,"actual renderer with admitted image/state contexts");
        }
        void bind(View view)throws Exception{
            var choice=images.choose(MessageBubbleSettings.Kind.GENERAL,false,false,false);
            Method method=MessageBubbleRuntime.class.getDeclaredMethod("applyDrawable",View.class,BubbleImageOwner.Choice.class,boolean.class,List.class);method.setAccessible(true);
            try{method.invoke(owner,view,choice,true,List.of());}catch(InvocationTargetException e){throw new AssertionError(e.getCause());}
        }
        public void close()throws Exception{
            registry.close();Handler.drain();registry.close();
            // Deterministic end-of-alias double after real restoration. Native render-cache GC is not tested.
            Field retired=BubbleImageOwner.class.getDeclaredField("retired");retired.setAccessible(true);
            for(Object ref:(List<?>)retired.get(images))((Reference<?>)ref).clear();
            registry.close();Handler.drain();registry.close();
            check(resources.bytes.used()==0&&resources.entries.used()==0,"actual deferred image/state charge released");
            check(errors.isEmpty(),"no renderer/handoff failures");
        }
    }
    public static void main(String[] args)throws Throwable{
        android.os.Looper.getMainLooper(); // Establish UI before control worker.
        for(boolean monetFirst:new boolean[]{false,true})for(boolean monetClosesFirst:new boolean[]{false,true})for(int cycle=0;cycle<20;cycle++)try(Case c=new Case()){
            ViewGroup row=new ViewGroup(c.activity);TextView text=new TextView(c.activity);
            text.setText("native fixture body");text.setTextColor(NATIVE_TEXT);text.setBackground(new ColorDrawable(NATIVE_BG));row.addView(text);c.root.addView(row);c.app.resume(c.activity);
            if(monetFirst){c.enable();check(text(text)!=NATIVE_TEXT,"normal Monet text control maps before bubble handoff");check(color(text)!=NATIVE_BG,"normal Monet background control maps before bubble handoff");}
            try(Renderer renderer=new Renderer(c.app)){
                renderer.bind(text);Drawable custom=text.getBackground();check(!(custom instanceof ColorDrawable),"actual source image drawable installed");check(text(text)==CONTRAST,"source contrast on black asset");
                if(!monetFirst)c.enable();c.pump();check(text.getBackground()==custom&&text(text)==CONTRAST,"actual Monet repaint preserves independent background claim and foreground protection");
                if(monetClosesFirst){c.disable();check(text.getBackground()==custom&&text(text)==CONTRAST,"Monet close preserves bubble-owned background/foreground");}
            }
            c.pump();
            if(!monetClosesFirst){check(color(text)!=NATIVE_BG,"bubble close rejoins real Monet background queue");c.disable();}
            check(color(text)==NATIVE_BG&&text(text)==NATIVE_TEXT,"last owner restores actual native values, never a temporary Monet baseline");
            check(!MonetUiTheme.isForegroundProtected(text),"independent foreground protection released");
        }
        System.out.println("PASS actual bubble renderer + actual Monet: 80 dual-enable/close-order cycles, background claim/native baseline, contrast/protection, repaint/rejoin and deferred debt; ART/pixels/performance pending");
    }
}