package com.nice.mm.runtime;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.gameemoji.GameEmojiFeature;
import com.nice.mm.runtime.features.mention.MentionExtensionFeature;
import com.nice.mm.runtime.host.gameemoji.GameEmojiHost;
import com.nice.mm.runtime.host.gameemoji.GameEmojiReplay;
import com.tencent.mm.feature.emoji.b0;
import com.tencent.mm.storage.emotion.EmojiInfo;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

/** Real registry, game/mention installers, shared runtime and receiver transport; JVM platform bodies. */
public final class GameEmojiChecks {
    static void check(boolean value, String label) { if (!value) throw new AssertionError(label); }
    static Method sender() throws Exception {
        return b0.class.getMethod("sj", String.class, EmojiInfo.class, com.tencent.mm.storage.e9.class,
                com.tencent.mm.plugin.msg.MsgIdTalker.class, p95.d.class, int.class);
    }
    static Object[] arguments(EmojiInfo emoji, String talker) { return new Object[]{talker, emoji, null, null, null, 0}; }
    static void dispatch(Object receiver, Object[] args) {
        try {
            var hook = nativeHooks.get(sender());
            if (hook == null) { b0.original(args); return; }
            int[] calls = {0};
            var chain = (XposedInterface.Chain) Proxy.newProxyInstance(GameEmojiChecks.class.getClassLoader(),
                    new Class<?>[]{XposedInterface.Chain.class}, (self, method, values) -> switch (method.getName()) {
                        case "getThisObject" -> receiver;
                        case "getArgs" -> Arrays.asList(args);
                        case "proceed", "proceedWith" -> {
                            check(++calls[0] == 1, "Host at most once per invocation");
                            b0.original((Object[])values[values.length - 1]); yield null;
                        }
                        default -> throw new AssertionError(method);
                    });
            hook.intercept(chain);
        } catch (RuntimeException | Error error) { throw error; }
        catch (Throwable error) { throw new AssertionError(error); }
    }
    static EmojiInfo emoji(int type) {
        var emoji = new EmojiInfo("");
        emoji.field_name = type == 2 ? "DiCe_original" : type == 1 ? "JsB_original" : "ordinary.png";
        emoji.field_md5 = "original"; emoji.field_content = "content";
        return emoji;
    }
    static void reset() {
        b0.sends = 0; b0.last = null; b0.failing = false; b0.entry = GameEmojiChecks::dispatch;
        Context.launched = null; Context.launches = 0; Context.failLaunch = false;
    }
    static void result(EmojiInfo emoji, int type, int value) {
        var expected = GameEmojiResults.result(type, value);
        check(emoji.field_md5.equals(expected.md5()) && emoji.field_size == expected.size()
                && emoji.field_name.equals(expected.fileName()), "Original asset identity/size/name");
        check(emoji.field_content.equals("<gameext type=\"" + type + "\" content=\"" + (type == 2 ? value + 3 : value)
                + "\" ></gameext>"), "Original protocol type/content");
        check(emoji.field_svrid.equals("") && emoji.field_catalog == 50 && emoji.field_reserved3 == 0
                && emoji.field_reserved4 == 0 && emoji.field_groupId.equals("50") && emoji.field_source == 0
                && emoji.field_designerID == null && emoji.field_thumbUrl == null, "All twelve result fields");
    }
    static final class Session implements AutoCloseable {
        final Application app = new Application();
        final Activity page = new Activity();
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final RuntimeServices services;
        final FeatureRegistry registry;
        final Map<String,Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        FeatureContext context;
        Session() throws Exception { this(api()); }
        Session(XposedInterface api) throws Exception {
            reset(); page.application = app;
            services = new RuntimeServices(api, errors::add);
            var capabilities = (com.nice.mm.core.host.HostCapabilities)field(services,RuntimeServices.class,"capabilities");
            capabilities.register(com.nice.mm.runtime.host.HostDomains.DIRECTORY,com.nice.mm.runtime.host.HostDirectory::new);
            registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
            for (var definition : FeatureDefinitions.all()) {
                if (definition.id().equals(GameEmojiSettings.ID)) registry.register(definition, c -> {
                    context = c; GameEmojiFeature.install(c, app);
                });
                if (definition.id().equals(MentionExtensionSettings.ID)) registry.register(definition,
                        c -> MentionExtensionFeature.install(c, app));
            }
        }
        void apply() { registry.apply(values, 3180); }
        void mode(boolean fixed, boolean pick) {
            values.put(GameEmojiSettings.FIXED_RESULT.id(), fixed);
            values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(), pick);
            apply(); healthy();
        }
        void mention(boolean enabled) {
            values.put(MentionExtensionSettings.ENABLED.id(), enabled);
            values.put(MentionExtensionSettings.EMOJI.id(), enabled);
            values.put(MentionExtensionSettings.ALL.id(), false);
            values.put(MentionExtensionSettings.HIDDEN.id(), false);
            values.put(MentionExtensionSettings.HIGHLIGHT.id(), false);
            values.put(MentionExtensionSettings.NOTICE.id(), false);
            values.put(MentionExtensionSettings.AVATAR.id(), false);
            apply(); healthy();
        }
        void healthy() { check(errors.isEmpty(), "Unexpected failures " + errors + " " + registry.states()); }
        void resume() { Looper.onMain(() -> { for (var callback : List.copyOf(app.lifecycle)) callback.onActivityResumed(page); }); }
        void pause() { Looper.onMain(() -> { for (var callback : List.copyOf(app.lifecycle)) callback.onActivityPaused(page); }); }
        void send(EmojiInfo emoji, String talker) { dispatch(new b0(), arguments(emoji, talker)); }
        ResultReceiver reply(String key) { return Context.launched.getParcelableExtra(key); }
        public void close() throws Exception {
            registry.close(); Handler.drain(); registry.close(); services.close();
            released(services);
            check(app.callbacks() == 0 && Handler.pending() == 0, "Listeners and main queue released");
            check(budget(services, RuntimeServices.class, "ownedHandles") == 0, "Owned permits released");
            b0.entry = null;
        }
    }
    static void fixedAndDetection() throws Exception {
        try (var s = new Session()) {
            s.apply(); check(nativeHooks.isEmpty(), "Default off");
            for (int type : new int[]{1,2}) for (var expected : GameEmojiResults.forType(type)) {
                s.values.put((type == 2 ? GameEmojiSettings.DICE_RESULT : GameEmojiSettings.RPS_RESULT).id(), expected.value());
                s.mode(true, false); var emoji = emoji(type); s.send(emoji, "friend"); result(emoji, type, expected.value());
                check(b0.last == emoji && Context.launches == 0, "Fixed result goes directly to original sender");
            }
            var host = GameEmojiHost.resolve(s.context, s.app);
            for (int type : new int[]{1,2}) {
                var byContent = emoji(0); byContent.field_content = "<gameext type=\""+type+"\"/>";
                check(host.detect(byContent) == type, "Original content recognition");
                for (var expected : GameEmojiResults.forType(type)) {
                    var byMd5 = emoji(0); byMd5.field_md5 = expected.md5();
                    check(host.detect(byMd5) == type, "Original MD5 recognition");
                }
            }
            var ordinary = emoji(0); int before = b0.sends; s.send(ordinary, "friend");
            check(b0.sends == before+1 && ordinary.field_md5.equals("original"), "Ordinary emoji unchanged");
            check(b0.sends == 10 && nativeHooks.size() == 1 && s.app.callbacks() == 0, "Fixed mode no UI/listener");
            int installed = attempts; s.values.put(ConfigSchema.LOGGING_ENABLED.id(), true); s.apply();
            check(attempts == installed, "Unrelated setting preserves game hook");
        }
        System.out.println("PASS nine original results/all twelve fields, name/content/MD5 recognition, ordinary passthrough, default-off and fixed no-UI resources");
    }
    static void selectionAndCancel() throws Exception {
        try (var s = new Session()) {
            s.mode(false, true); check(nativeHooks.size() == 2 && s.app.callbacks() == 1, "Choice sender plus resume observer/listener");
            s.send(emoji(2), "friend"); check(b0.sends == 1 && Context.launches == 0, "No resumed activity uses native path");
            s.resume();
            for (int type : new int[]{1,2}) for (var expected : GameEmojiResults.forType(type)) {
                int sent = b0.sends, opened = Context.launches; var emoji = emoji(type);
                s.send(emoji, "friend"); s.send(emoji(type), "friend"); Handler.drain();
                check(b0.sends == sent && Context.launches == opened+1, "One pending request suppresses parallel sends");
                check(Context.launched.getIntExtra("game_type",0) == type, "Picker type matches game");
                var reply = s.reply("game_reply"); reply.send(99,null); Handler.drain(); check(b0.sends == sent, "Invalid choice ignored");
                reply.send(expected.value(),null); Handler.drain();
                check(b0.sends == sent+1, "Exactly one selected native send"); result(emoji,type,expected.value());
                reply.send(expected.value(),null); Handler.drain(); check(b0.sends == sent+1, "Late duplicate inert");
                check(GameEmojiReplay.capture() == null, "Replay ThreadLocal removed");
            }
            int sent = b0.sends; s.send(emoji(2),"friend"); Handler.drain();
            s.reply("game_reply").send(-1,null); Handler.drain(); check(b0.sends == sent, "Cancel never sends");
            s.send(emoji(1),"friend"); Handler.drain(); var old = s.reply("game_reply");
            AtomicInteger dismissed = new AtomicInteger(); var data = new Bundle();
            data.putParcelable("dismiss",new ResultReceiver(null){protected void onReceiveResult(int c, Bundle b){dismissed.incrementAndGet();}});
            old.send(100,data); Handler.drain(); s.mode(false,false); Handler.drain();
            old.send(1,null); Handler.drain(); check(b0.sends == sent && dismissed.get() == 1, "Disable closes window and rejects late result");
            check(s.app.callbacks() == 0 && nativeHooks.isEmpty(), "Choice close releases listener/hooks");
            s.mode(false,true); s.resume(); s.send(emoji(2),"friend"); Handler.drain();
            check(old != s.reply("game_reply"), "New generation gets independent receiver");
            old.send(2,null); s.reply("game_reply").send(6,null); Handler.drain(); check(b0.sends == sent+1, "Old generation cannot consume new request");
        }
        System.out.println("PASS all nine choices, single pending/parallel suppression, invalid/cancel/duplicate events, disable/dismiss/late result and independent re-enable");
    }
    static void failuresAndLifecycle() throws Exception {
        try (var s = new Session()) {
            s.mode(false,true); s.resume();
            Handler.rejecting = true;
            try { s.send(emoji(2),"friend"); } finally { Handler.rejecting = false; }
            check(b0.sends == 1 && Context.launches == 0, "Post refusal replays original exactly once");
            s.send(emoji(2),"friend"); s.page.finishing=true; Handler.drain(); s.page.finishing=false;
            check(b0.sends == 2 && Context.launches == 0, "Window lost before open replays original once");
            Context.failLaunch=true; s.send(emoji(2),"friend"); Handler.drain(); Context.failLaunch=false;
            check(b0.sends == 2 && s.errors.size() == 1, "Launch exception cancels like source"); s.errors.clear();
            s.send(emoji(1),"friend"); Handler.drain(); var old=s.reply("game_reply"); s.mode(false,false);
            AtomicInteger dismissed=new AtomicInteger(); var data=new Bundle();
            data.putParcelable("dismiss",new ResultReceiver(null){protected void onReceiveResult(int c,Bundle b){dismissed.incrementAndGet();}});
            old.send(100,data); Handler.drain(); check(dismissed.get()==1, "In-flight page attachment after close is dismissed");
            for (int cycle=0;cycle<20;cycle++) {
                s.mode(false,true); s.resume(); s.send(emoji(2),"friend"); s.mode(false,false); Handler.drain();
                check(nativeHooks.isEmpty() && s.app.callbacks()==0 && Handler.pending()==0,"Repeated close drains all owned resources");
            }
            s.mode(true,false); b0.failing=true; int sent=b0.sends;
            try{s.send(emoji(2),"friend");throw new AssertionError("Host failure");}catch(IllegalStateException expected){}
            finally{b0.failing=false;} check(b0.sends==sent+1,"Host failure never retries send");
        }
        for (int position=1;position<=2;position++) try(var s=new Session()) {
            s.values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(),true); attempts=0;failAt=position;
            try{s.apply();}finally{failAt=-1;}
            check(s.registry.states().get(GameEmojiSettings.ID).equals("FAILED"),"Installation failure explicit");
            check(nativeHooks.isEmpty() && s.app.callbacks()==0,"Each physical installation failure rolls back");
            s.errors.clear();s.mode(false,true);
        } finally {failAt=-1;}
        System.out.println("PASS post refusal, lost window, launch exception, delayed attachment, 20 queued-close cycles, host failure no-repeat and both installation failures/explicit retry");
    }
    static void mentions() throws Exception {
        for(boolean gameFirst:new boolean[]{false,true})for(boolean gameClosesFirst:new boolean[]{false,true})try(var s=new Session()) {
            if(gameFirst)s.mode(false,true);else s.mention(true);
            if(gameFirst)s.mention(true);else s.mode(false,true);
            check(nativeHooks.size()==5,"Game and emoji mention share sender/resume with three mention downstream targets; got "+nativeHooks.size());
            s.resume();var emoji=emoji(2);s.send(emoji,"room@chatroom");Handler.drain();int opened=Context.launches;
            check("com.nice.mm.GameEmojiActivity".equals(Context.launched.className),"Game picker precedes mention picker");
            s.reply("game_reply").send(5,null);Handler.drain();
            check("com.nice.mm.EmojiChoiceActivity".equals(Context.launched.className),"Selected result enters existing mention UI");
            check(Context.launches==opened+1 && b0.sends==0,"No repeated game picker or early send");
            s.reply("choice").send(0,null);Handler.drain();
            check(b0.sends==1 && Context.launches==opened+1,"Mention asynchronous resume sends once without game dialog");result(emoji,2,5);
            if(gameClosesFirst)s.mode(false,false);else s.mention(false);
            s.resume();var next=emoji(1);s.send(next,"room@chatroom");Handler.drain();
            if(gameClosesFirst)s.reply("choice").send(0,null);else s.reply("game_reply").send(2,null);
            Handler.drain();check(b0.sends==2,"Surviving feature continues independently");
            s.mode(false,false);s.mention(false);check(nativeHooks.isEmpty(),"Both close to zero");
        }
        try(var s=new Session()) {
            s.mention(true);s.mode(false,true);s.resume();var emoji=emoji(2);s.send(emoji,"room@chatroom");Handler.drain();
            s.reply("game_reply").send(4,null);Handler.drain();var reply=s.reply("choice");
            s.mode(false,false);reply.send(0,null);Handler.drain();
            check(b0.sends==1,"Game disable after choice preserves mention's already-owned send");result(emoji,2,4);
        }
        System.out.println("PASS real game/emoji-mention installers and async selectors: both install/close orders, one send, replay token propagation and ownership transfer on game close");
    }
    public static void main(String[] args) throws Exception {fixedAndDetection();selectionAndCancel();failuresAndLifecycle();mentions();}
}