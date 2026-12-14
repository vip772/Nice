package com.nice.mm.runtime;

import android.app.Application;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.host.gameemoji.GameEmojiHost;
import com.nice.mm.runtime.host.versions.v8078.GameEmojiAdapter;
import com.tencent.mm.storage.emotion.EmojiInfo;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import javax.tools.ToolProvider;

/** Real core registry/context and game adapter; native/Android scheduling and host bodies are doubles. */
public final class GameEmojiAdapterChecks {
    private static int assertions;
    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
    private static final class Resources implements FeatureResources {
        public TaskOwner tasks(String feature, Consumer<Throwable> errors) { throw new AssertionError("No task acquisition"); }
        public <K,V> BudgetCache<K,V> cache(String feature) { return new BudgetCache<>(new ResourceBudget(65536,65536,1),feature,64); }
        public AutoCloseable own(String feature, AutoCloseable handle) { throw new AssertionError("No resource acquisition"); }
        public AutoCloseable observe(Executable target,String feature,Consumer<Executable> callback) { throw new AssertionError("No hook acquisition"); }
    }
    private static Method other(String name, Class<?>... types) throws Exception {
        return com.tencent.mm.feature.emoji.b0.class.getMethod(name, types);
    }
    private static void metadataAndFields(FeatureContext context) throws Exception {
        var loader = GameEmojiAdapterChecks.class.getClassLoader();
        Method sender = GameEmojiHost.sender(context, loader);
        var host = GameEmojiHost.resolve(context, new Application());
        check(sender.equals(GameEmojiHost.sender(context,new HostReflection(context,loader))), "Mention reflection consumer selects same sender");
        check(sender.equals(host.sender()), "Both direct consumers select the same exact sender");
        check(SharedGameEmojiTargets.accepts(sender, "game_emoji_result"), "Game owner accepted");
        check(SharedGameEmojiTargets.accepts(sender, "mention_extension"), "Mention owner accepted");
        check(!SharedGameEmojiTargets.accepts(sender, "message_forward"), "Unknown owner refused");
        check(!SharedGameEmojiTargets.accepts(sender.getDeclaringClass().getConstructor(), "game_emoji_result"), "Constructor refused");
        check(!SharedGameEmojiTargets.accepts(other("sj", String.class, EmojiInfo.class), "game_emoji_result"), "Wrong overload refused");
        var types = sender.getParameterTypes();
        check(!SharedGameEmojiTargets.accepts(other("other", types), "mention_extension"), "Static different target refused");
        for (int type : new int[]{1,2}) for (var result : GameEmojiResults.forType(type)) {
            var emoji = new EmojiInfo();
            host.apply(emoji, type, result.value());
            check(emoji.field_md5.equals(result.md5()) && emoji.field_size == result.size()
                    && emoji.field_name.equals(result.fileName()), "Original game asset identity");
            check(emoji.field_content.equals("<gameext type=\""+type+"\" content=\""
                    +(type==2?result.value()+3:result.value())+"\" ></gameext>"), "Original game payload");
            check(emoji.field_svrid.equals("") && emoji.field_catalog==50 && emoji.field_reserved3==0
                    && emoji.field_reserved4==0 && emoji.field_groupId.equals("50") && emoji.field_source==0
                    && emoji.field_designerID==null && emoji.field_thumbUrl==null, "All twelve fields preserved");
            check(host.detect(emoji)==type, "Selected game recognized");
            emoji.field_name="ordinary"; emoji.field_content="";
            check(host.detect(emoji)==type, "Known result md5 recognized");
        }
        for(int type:new int[]{1,2}) {
            var emoji = new EmojiInfo(); emoji.field_name=type==2?"DiCe_original":"JsB_original";
            check(host.detect(emoji)==type,"Original case-insensitive prefix recognition");
            emoji.field_name=""; emoji.field_content="<gameext type=\""+type+"\"/>";
            check(host.detect(emoji)==type,"Original content recognition");
        }
        check(host.detect(new EmojiInfo())==0, "Ordinary/null field emoji remains ordinary");
        // These generated classes test declaration validation, not runtime identity or real ART loading.
        for(String modifier:new String[]{"public static", "private", "public abstract"}) {
            ClassLoader invalid = invalidSender(loader,modifier);
            try { GameEmojiHost.sender(context, invalid); throw new AssertionError("Invalid mention sender accepted"); }
            catch(NoSuchMethodException expected) { check(true,"Mention entry rejects "+modifier); }
            try { GameEmojiHost.sender(context,new HostReflection(context,invalid));
                throw new AssertionError("Invalid reflected mention sender accepted"); }
            catch(NoSuchMethodException expected) { check(true,"Reflected mention entry rejects "+modifier); }
        }
    }
    private static ClassLoader invalidSender(ClassLoader parent,String modifier) throws Exception {
        Path directory=Files.createTempDirectory("nice-game-declaration-");
        Path source=directory.resolve("com/tencent/mm/feature/emoji/b0.java"); Files.createDirectories(source.getParent());
        String body=modifier.contains("abstract")?";":"{}";
        Files.writeString(source,"package com.tencent.mm.feature.emoji; public abstract class b0 { "+modifier
                +" void sj(String t,com.tencent.mm.storage.emotion.EmojiInfo e,com.tencent.mm.storage.e9 m,"
                +"com.tencent.mm.plugin.msg.MsgIdTalker i,p95.d d,int f)"+body+" }");
        int code=ToolProvider.getSystemJavaCompiler().run(null,null,null,"--release","17","-cp",
                System.getProperty("java.class.path"),"-d",directory.toString(),source.toString());
        check(code==0,"Invalid declaration fixture compiled");
        byte[] bytes=Files.readAllBytes(directory.resolve("com/tencent/mm/feature/emoji/b0.class"));
        return new ClassLoader(parent) {
            @Override protected Class<?> loadClass(String name,boolean resolve) throws ClassNotFoundException {
                if(!name.equals("com.tencent.mm.feature.emoji.b0")) return super.loadClass(name,resolve);
                synchronized(getClassLoadingLock(name)) {
                    Class<?> found=findLoadedClass(name);if(found==null)found=defineClass(name,bytes,0,bytes.length);
                    if(resolve)resolveClass(found);return found;
                }
            }
        };
    }
    public static void main(String[] args) throws Exception {
        var definition=FeatureDefinitions.all().stream().filter(d->d.id().equals(GameEmojiSettings.ID)).findFirst().orElseThrow();
        var values=new HashMap<String,Object>(ConfigSchema.standard().defaults());
        values.put(GameEmojiSettings.FIXED_RESULT.id(),true);
        var errors=new ArrayList<Throwable>();
        final FeatureContext[] captured={null};
        try(var registry=new FeatureRegistry(ConfigSchema.standard(),new Resources(),"com.tencent.mm",errors::add)) {
            registry.register(definition, context->{captured[0]=context;metadataAndFields(context);});
            var capabilities=Set.of(HostCapability.LEGACY_CONTRACTS,HostCapability.DEX,HostCapability.GAME_EMOJI_SEND);
            registry.apply(values,new FeatureEnvironment(HostProfile.UNKNOWN,capabilities));
            check(captured[0]==null && "UNSUPPORTED".equals(registry.states().get(GameEmojiSettings.ID)),"Unknown profile never installs");
            registry.apply(values,new FeatureEnvironment(HostProfile.V8078_3180,Set.of(HostCapability.LEGACY_CONTRACTS,HostCapability.DEX)));
            check(captured[0]==null && "UNSUPPORTED".equals(registry.states().get(GameEmojiSettings.ID)),"Missing game capability never installs");
            registry.apply(values, new FeatureEnvironment(HostProfile.V8078_3180,capabilities));
            check(errors.isEmpty(),"Successful adapter selection: "+errors);
            check("ENABLED".equals(registry.states().get(GameEmojiSettings.ID)),"Pilot enables with explicit capability");
            registry.close();
            try { GameEmojiHost.sender(captured[0],GameEmojiAdapterChecks.class.getClassLoader());
                throw new AssertionError("Closed context reused"); }
            catch(java.util.concurrent.RejectedExecutionException expected) { check(true,"Closed generation denied"); }
        }
        check(assertions>50,"Contract checks actually executed");
        System.out.println("PASS "+assertions+" game adapter assertions: real registry/context, nine results/twelve fields, both sender consumers, exact shared owners, invalid sender declarations and closed generation; Android/host/loader bodies explicit JVM doubles");
    }
}
