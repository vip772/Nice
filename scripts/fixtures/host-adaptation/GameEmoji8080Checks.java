package com.nice.mm.runtime;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.features.gameemoji.GameEmojiFeature;
import com.nice.mm.runtime.host.gameemoji.GameEmojiUi;
import com.nice.mm.runtime.host.gameemoji.GameEmojiReplay;
import com.nice.mm.runtime.host.versions.v8080.GameEmojiDispatch;
import com.tencent.mm.storage.emotion.EmojiInfo;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;

/** Current installer/registry; UI, interception and native send bodies are explicit doubles. */
public final class GameEmoji8080Checks {
    private static int assertions;
    private static void check(boolean ok,String reason){assertions++;if(!ok)throw new AssertionError(reason);}
    private static final class Resources implements FeatureResources {
        final List<AutoCloseable> owned=new ArrayList<>();
        public TaskOwner tasks(String f,Consumer<Throwable> e){throw new AssertionError();}
        public <K,V> BudgetCache<K,V> cache(String f){throw new AssertionError();}
        public AutoCloseable own(String f,AutoCloseable h){owned.add(h);return h;}
        public AutoCloseable observe(Executable e,String f,Consumer<Executable> c){throw new AssertionError();}
        public AutoCloseable modify(Executable target,String f,FeatureInterceptor callback){
            check(GameEmojiDispatch.matchesSender((Method)target),"Exact pre-routing hook");
            i82.h.hook=(receiver,args)->{try{return callback.invoke(new FeatureInvocation(){
                public Object receiver(){return receiver;} public Object argument(int i){return args[i];}
                public int argumentCount(){return args.length;} public void argument(int i,Object v){args[i]=v;}
                public Object proceed(){return i82.h.original(args);}
                public Object proceedWith(Object r,Object[] a){return i82.h.original(a);}
            });}catch(RuntimeException|Error e){throw e;}catch(Throwable e){throw new RuntimeException(e);}};
            return ()->i82.h.hook=null;
        }
    }
    private static Object[] args(String talker,EmojiInfo emoji){return new Object[]{talker,emoji,
            new com.tencent.mm.storage.f9(),new com.tencent.mm.plugin.msg.MsgIdTalker(),null,17};}
    private static EmojiInfo emoji(){var e=new EmojiInfo();e.field_name="dice";return e;}
    private static void reset(){i82.h.attempts=0;i82.h.taskSends=0;i82.h.fail=false;
        com.tencent.mm.feature.emoji.b0.legacy=0;com.tencent.mm.feature.emoji.b0.fail=false;j60.e.sends=0;
        GameEmojiUi.ready=true;GameEmojiUi.shown=true;GameEmojiUi.selected=null;}
    private static int sends(){return i82.h.taskSends+com.tencent.mm.feature.emoji.b0.legacy+j60.e.sends;}
    private static final class Session implements AutoCloseable {
        final Resources resources=new Resources();final List<Throwable> errors=new ArrayList<>();
        final FeatureRegistry registry=new FeatureRegistry(ConfigSchema.standard(),resources,"com.tencent.mm",errors::add);
        final Map<String,Object> config=new HashMap<>(ConfigSchema.standard().defaults());
        Session(boolean pick){
            var definition=FeatureDefinitions.all().stream().filter(d->d.id().equals(GameEmojiSettings.ID)).findFirst().orElseThrow();
            registry.register(definition,c->GameEmojiFeature.install(c,new android.app.Application()));
            config.put((pick?GameEmojiSettings.PICK_BEFORE_SEND:GameEmojiSettings.FIXED_RESULT).id(),true);
            config.put(GameEmojiSettings.DICE_RESULT.id(),6);apply();
            check(errors.isEmpty()&&registry.states().get(GameEmojiSettings.ID).equals("ENABLED"),"Installer enables with explicit contract");
        }
        void apply(){registry.apply(config,com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(HostProfile.V8080_3220));}
        public void close(){registry.close();check(i82.h.hook==null,"Hook released");}
    }
    public static void main(String[] ignored)throws Exception {
        for(boolean task:new boolean[]{true,false})for(String talker:List.of("friend","special")) {
            for(int cycle=0;cycle<20;cycle++) {
                reset();i82.h.accept=task;
                try(var session=new Session(false)) {
                    var e=emoji();var a=args(talker,e);new i82.h().outer(a);
                    check(sends()==1&&i82.h.attempts==1,"Fixed result sends once through Task/fallback");
                    check(e.field_md5.equals(GameEmojiResults.result(2,6).md5()),"Fixed result before task reads payload");
                    Object[] actual=task?i82.h.last:talker.equals("special")?j60.e.last:com.tencent.mm.feature.emoji.b0.last;
                    for(int i=0;i<actual.length;i++)check(actual[i]==a[i],"Native argument identity preserved");
                }
                reset();i82.h.accept=task;
                try(var session=new Session(true)) {
                    var e=emoji();var a=args(talker,e);var receiver=new i82.h();receiver.outer(a);
                    check(sends()==0&&i82.h.attempts==0,"Picker returns consumed true before native caller fallback");
                    receiver.outer(args(talker,emoji()));check(sends()==0,"Pending suppresses concurrent send");
                    var choose=GameEmojiUi.selected;choose.accept(3);
                    check(sends()==1&&i82.h.attempts==1,"Deferred choice completes exactly one native route");
                    check(e.field_md5.equals(GameEmojiResults.result(2,3).md5()),"Chosen result reaches native payload");
                    choose.accept(6);check(sends()==1,"Duplicate result inert");
                    check(GameEmojiReplay.capture()==null,"Replay scope cleared");
                }
            }
        }
        reset();i82.h.accept=false;
        try(var s=new Session(true)) {
            var receiver=new i82.h();receiver.outer(args("friend",emoji()));GameEmojiUi.cancelled.run();
            check(sends()==0,"Cancel suppresses all routes");receiver.outer(args("special",emoji()));
            GameEmojiUi.fallback.run();check(j60.e.sends==1&&i82.h.attempts==1,"UI fallback executes native special continuation once");
            GameEmojiUi.ready=false;receiver.outer(args("friend",emoji()));check(sends()==2,"Unavailable picker uses native caller fallback");
        }
        reset();i82.h.accept=false;
        try(var s=new Session(true)) {
            new i82.h().outer(args("friend",emoji()));i82.h.fail=true;GameEmojiUi.selected.accept(2);
            check(sends()==0&&s.errors.size()==1,"Task exception does not trigger fallback replay");
        }
        reset();i82.h.accept=false;
        var s=new Session(true);new i82.h().outer(args("friend",emoji()));var late=GameEmojiUi.selected;s.close();late.accept(4);
        check(sends()==0,"Closed generation cannot send delayed choice");
        var method=GameEmojiDispatch.sender(GameEmoji8080Checks.class.getClassLoader());
        check(SharedGameEmojiTargets.accepts(method,"game_emoji_result")&&SharedGameEmojiTargets.accepts(method,"mention_extension"),"Only reviewed sender pair share");
        check(!SharedGameEmojiTargets.accepts(method,"script_plugins"),"Other owner rejected");
        System.out.println("PASS game 8080 current core/installer: "+assertions+" assertions; Task success/reject, ordinary/special fallback, fixed/picker, 80 cycles, once-only, cancel/late/error; explicit UI/native doubles");
    }
}
