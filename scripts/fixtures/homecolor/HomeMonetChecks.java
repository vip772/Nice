package com.nice.mm.runtime.host.monet;

import android.app.Application;
import android.content.res.ColorStateList;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.host.homecolor.HomeTextColorResources;
import com.nice.mm.runtime.host.homecolor.HomeTextColorRuntime;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.*;

/** Actual two renderers and core lifecycle; native bind/installation is exercised by the home SDK suite. */
public final class HomeMonetChecks {
    private static final int CUSTOM = 0xff315579;
    private static final class RenderResources implements FeatureResources {
        final ResourceBudget bytes = new ResourceBudget(HomeTextColorSettings.STATE_BYTES,HomeTextColorSettings.STATE_BYTES,1);
        final ResourceBudget entries = new ResourceBudget(1,1,1);
        public TaskOwner tasks(String owner, Consumer<Throwable> errors) { throw new AssertionError("no worker in homepage renderer"); }
        public <K,V> BudgetCache<K,V> cache(String owner) { return new BudgetCache<>(bytes,entries,owner,1); }
        public AutoCloseable own(String owner,AutoCloseable handle) { return handle; }
        public AutoCloseable observe(Executable target,String owner,Consumer<Executable> call) { throw new AssertionError("renderer-only boundary"); }
    }
    private static final class Renderer implements AutoCloseable {
        final RenderResources resources = new RenderResources();
        final FeatureDefinition definition = FeatureDefinitions.all().stream().filter(d->d.id().equals(HomeTextColorSettings.ID)).findFirst().orElseThrow();
        final ConfigSchema schema = FeatureDefinitions.schema(List.of(definition));
        final List<Throwable> errors = new ArrayList<>();
        final FeatureRegistry registry = new FeatureRegistry(schema,resources,"com.tencent.mm",errors::add);
        final Map<String,Object> settings = new HashMap<>(schema.defaults());
        HomeTextColorRuntime owner;
        Renderer(Application app) {
            settings.put(HomeTextColorSettings.ENABLED.id(),true);
            settings.put(HomeTextColorSettings.TITLE_COLOR.id(),"#FF315579");
            registry.register(definition,context->{
                var adapter = new HomeTextColorResources(context);context.own(adapter);
                Constructor<?> constructor = Arrays.stream(HomeTextColorRuntime.class.getDeclaredConstructors())
                    .filter(c->c.getParameterCount()==3).findFirst().orElseThrow();constructor.setAccessible(true);
                owner=(HomeTextColorRuntime)constructor.newInstance(context,app,adapter);
                context.own(owner);context.cache(owner).put("home-text-color-state",owner,HomeTextColorSettings.STATE_BYTES);
            });
            registry.apply(settings,3180);
            check(errors.isEmpty() && owner!=null,"production renderer constructed with active core context");
        }
        @SuppressWarnings({"rawtypes","unchecked"}) void bind(View row) throws Exception {
            Class<?> kind=Class.forName(HomeTextColorRuntime.class.getName()+"$RowKind");
            Method apply=HomeTextColorRuntime.class.getDeclaredMethod("applyBoundRow",View.class,kind,boolean.class);apply.setAccessible(true);
            apply.invoke(owner,row,Enum.valueOf((Class)kind,"CONVERSATION"),false);
        }
        public void close(){registry.close();Handler.drain();registry.close();check(resources.bytes.used()==0 && resources.entries.used()==0,"real deferred renderer state charge released");check(errors.isEmpty(),"no renderer errors");}
    }
    public static void main(String[] args) throws Throwable {
        for(boolean monetFirst:new boolean[]{false,true})for(boolean monetClosesFirst:new boolean[]{false,true})
            for(int cycle=0;cycle<20;cycle++)try(Case c=new Case()) {
                ViewGroup row=new ViewGroup(c.activity);TextView text=new TextView(c.activity);
                text.setTag("nickname_tv");text.setText("native fixture title");text.setTextColor(0xff000000);row.addView(text);c.root.addView(row);
                c.app.resume(c.activity);
                if(monetFirst){c.enable();check(text(text)!=0xff000000,"normal Monet control must map before handoff");}
                try(Renderer renderer=new Renderer(c.app)) {
                    renderer.bind(row);
                    check(text(text)==CUSTOM,"actual home renderer writes source custom colour");
                    if(!monetFirst)c.enable();c.pump();
                    check(text(text)==CUSTOM,"actual Monet repaint preserves home foreground ownership");
                    if(monetClosesFirst){c.disable();check(text(text)==CUSTOM,"actual Monet close preserves home owner");}
                }
                c.pump();
                if(!monetClosesFirst){check(text(text)!=0xff000000,"home close rejoins actual Monet queue");c.disable();}
                check(text(text)==0xff000000,"last owner returns actual native baseline, never captured Monet colour");
                check(!MonetUiTheme.isForegroundProtected(text),"foreground protection released");
            }
        System.out.println("PASS real homepage renderer + real Monet: 80 dual-enable/close-order cycles, native baseline handoff, repaint protection, rejoin and deferred state release; native bind/ART/pixels remain separate boundaries");
    }
}