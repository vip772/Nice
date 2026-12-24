package com.nice.mm.runtime;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.nice.mm.runtime.features.securemessage.SecureMessageFeature;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;

/** Production RuntimeServices and feature installer; API102 native attachment is a proxy double. */
public final class SecureMessageServiceChecks {
    static final Map<Executable,XposedInterface.Hooker> HOOKS=new LinkedHashMap<>();
    static int attempts,failAt,assertions; static boolean failClose;
    static void check(boolean value,String message){assertions++;if(!value)throw new AssertionError(message);}
    static Object proxy(Class<?> c,InvocationHandler h){return Proxy.newProxyInstance(c.getClassLoader(),new Class<?>[]{c},h);}
    static XposedInterface api(){return (XposedInterface)proxy(XposedInterface.class,(p,m,a)->{
        if(!m.getName().equals("hook"))throw new UnsupportedOperationException();
        Executable target=(Executable)a[0];
        return proxy(XposedInterface.HookBuilder.class,(builder,operation,values)->{
            if(!operation.getName().equals("intercept"))return builder;
            if(++attempts==failAt)throw new IllegalStateException("fixture native install");
            check(HOOKS.putIfAbsent(target,(XposedInterface.Hooker)values[0])==null,"single native attachment");
            return proxy(XposedInterface.HookHandle.class,(handle,event,ignored)->{
                if(event.getName().equals("unhook")){if(failClose)throw new IllegalStateException("fixture native unhook");HOOKS.remove(target);}
                return event.getName().equals("getExecutable")?target:null;
            });
        });
    });}
    static long used(RuntimeServices services,String field,String owner)throws Exception{
        Field f=RuntimeServices.class.getDeclaredField(field);f.setAccessible(true);
        return ((ResourceBudget)f.get(services)).used(owner);
    }
    static FeatureRegistry registry(RuntimeServices services,List<Throwable> errors){
        FeatureRegistry registry=new FeatureRegistry(ConfigSchema.standard(),services,"com.tencent.mm",errors::add);
        var def=FeatureDefinitions.all().stream().filter(d->d.id().equals("secure_message")).findFirst().orElseThrow();
        registry.register(def,c->SecureMessageFeature.install(c,new android.app.Application()));return registry;
    }
    static Map<String,Object> config(boolean enabled){
        var cfg=new HashMap<String,Object>(ConfigSchema.standard().defaults());
        for(var key:SecureMessageSettings.ALL_SETTINGS)cfg.put(key.id(),enabled);return cfg;
    }
    // The API proxy exposes only the input snapshot and a single simulated native body.
    static Object invoke(Method target, Object receiver, Object[] args, SecureMessageChecks.Work body) throws Throwable {
        var hook = HOOKS.get(target);
        if (hook == null) return body.run();
        int[] calls = {0};
        var chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (p, method, values) -> switch (method.getName()) {
            case "getExecutable" -> target;
            case "getThisObject" -> receiver;
            case "getArgs" -> Arrays.asList(args);
            case "proceed" -> {
                check(++calls[0] == 1, "one native execution");
                yield body.run();
            }
            default -> throw new AssertionError(method.getName());
        });
        return hook.intercept(chain);
    }

    static void outbound() throws Throwable {
        var env = SecureMessage3220Checks.PUBLISHED;
        var on = SecureMessageChecks.config(SecureMessage3220Checks.SEND);
        var off = config(false);
        String base = "<msgsource><uuid>original</uuid></msgsource>";
        var users = List.of("alice");
        Method builder = aw1.d1.class.getDeclaredMethod("a", com.tencent.mm.storage.f9.class);
        Method packer = com.tencent.mm.modelbase.m.class.getDeclaredMethod("toProtoBuf");
        Method encoder = gd5.el0.class.getDeclaredMethod("op", int.class, Object[].class);
        Method insert = com.tencent.mm.storage.g9.class.getDeclaredMethod("a", com.tencent.mm.storage.f9.class,
                boolean.class, boolean.class);
        for (int round = 0; round < 20; round++) {
            boolean first = (round & 1) == 0, closeFirst = (round & 2) == 0;
            List<Throwable> errors = new ArrayList<>();
            try (var services = new RuntimeServices(api(), errors::add); var registry = registry(services, errors)) {
                if (first) registry.apply(on, env);
                var source = services.modify(builder, "mention_extension", c -> MentionPolicy.merge((String)c.proceed(), users));
                var emoji = services.modify(encoder, "mention_extension", c -> {
                    ((gd5.el0)c.receiver()).p = MentionPolicy.merge(base, users);
                    return c.proceed();
                });
                boolean[] skip = {false};
                var writer = services.modify(insert, "mention_extension", c -> {
                    if (skip[0]) return 0L;
                    var row = (com.tencent.mm.storage.f9)c.argument(0);
                    row.G = MentionPolicy.merge(base, users);
                    return c.proceed();
                });
                List<Object> events = new ArrayList<>();
                var observer = services.after(insert, "script_plugins", c -> events.add(c.result()));
                if (!first) registry.apply(on, env);
                check(HOOKS.size() == 12 && used(services, "handles", "secure_message") == 12,
                        "outbound: nine exclusive and three shared targets");
                check(used(services, "handles", "message_source_sharing") == 2
                        && used(services, "handles", "message_insert_sharing") == 1
                        && used(services, "handles", "forward_menu_sharing") == 0, "shared partitions");
                for (boolean both : List.of(true, false)) {
                    if (!both) {
                        if (closeFirst) registry.apply(off, env);
                        else { writer.close(); emoji.close(); source.close(); }
                    }
                    boolean send = both || !closeFirst, alternatives = both || closeFirst;
                    var row = SecureMessage3220Checks.row(47, 1);
                    row.G = base;
                    var item = new gd5.el0(); item.p = base;
                    String result = (String)invoke(builder, new aw1.d1(), new Object[]{row}, () -> base);
                    var batch = new gd5.c37(); batch.e.add(item);
                    var wrapper = new com.tencent.mm.modelbase.m(); wrapper.a = batch;
                    byte[] resultBytes = {47};
                    check(resultBytes == invoke(packer, wrapper, new Object[0], () -> {
                        verifySource(item.p, send, false);
                        for (int operation : List.of(1, 0)) {
                            invoke(encoder, item, new Object[]{operation, new Object[0]}, () -> {
                                verifySource(item.p, send, alternatives); return 0;
                            });
                        }
                        return resultBytes;
                    }), "packing preserves native output");
                    var encodingFailure = new IllegalStateException("fixture encoding failure");
                    try {
                        invoke(packer, wrapper, new Object[0], () -> { throw encodingFailure; });
                        throw new AssertionError("swallowed packing failure");
                    } catch (IllegalStateException actual) { check(actual == encodingFailure, "same packing failure"); }
                    Object[] args = {row, true, false};
                    var storage = new com.tencent.mm.storage.g9();
                    events.clear();
                    check(Long.valueOf(7).equals(invoke(insert, storage, args, () -> 7L)), "insert result");
                    check(events.equals(List.of(7L)), "one script notification after success");
                    verifySource(result, send, alternatives);
                    verifySource(row.G, send, alternatives);
                    var failure = new IllegalArgumentException("fixture native failure");
                    try {
                        invoke(insert, storage, args, () -> { throw failure; });
                        throw new AssertionError("swallowed native exception");
                    } catch (IllegalArgumentException actual) { check(actual == failure, "same native exception"); }
                    if (alternatives) {
                        skip[0] = true;
                        check(Long.valueOf(0).equals(invoke(insert, storage, args, () -> 9L)), "outer short circuit");
                        skip[0] = false;
                    }
                    check(events.equals(List.of(7L)), "no scripts on native failure or short circuit");
                }
                if (closeFirst) { writer.close(); emoji.close(); source.close(); }
                else registry.apply(off, env);
                check(HOOKS.size() == 1 && HOOKS.containsKey(insert), "observer survives both writers");
                observer.close();
                check(HOOKS.isEmpty() && used(services,"handles","secure_message") == 0 && errors.isEmpty(),
                        "no residue or callback error: " + errors);
            }
        }
    }

    static void verifySource(String value, boolean send, boolean mentions) {
        check(SecureMessageSource.containsMarker(value) == send, "policy independent");
        check(MentionPolicy.users(value).equals(mentions ? List.of("alice") : List.of()), "mention independent");
        check(value.contains("<uuid>original</uuid>"), "host metadata retained");
    }

    static void outboundLimits() throws Exception {
        var published = SecureMessage3220Checks.PUBLISHED;
        var on = SecureMessageChecks.config(127);
        String id = SecureMessageSettings.ID;
        List<Throwable> errors = new ArrayList<>();
        try (var services = new RuntimeServices(api(), errors::add); var registry = registry(services, errors)) {
            int before = attempts;
            for (var profile : List.of(HostProfile.UNKNOWN)) {
                registry.apply(on, HostCapabilityManifest.environment(profile));
                check(HOOKS.isEmpty() && attempts == before && errors.isEmpty(), "unknown profile denied: " + profile);
            }
            registry.apply(on, published);
            check(HOOKS.size() == 13 && used(services, "handles", id) == 13, "production full-mode grant");
            check(HOOKS.containsKey(com.tencent.mm.protobuf.e.class.getDeclaredMethod("writeFields", me6.f.class)),
                    "3220 writer overload, not the 3180 fixture");
            // Only one profile may occupy the two source slots and one insertion slot at once.
            for (Method extra : List.of(vu1.d1.class.getDeclaredMethod("a", com.tencent.mm.storage.e9.class),
                    com.tencent.mm.storage.f9.class.getDeclaredMethod("Bb", com.tencent.mm.storage.e9.class, boolean.class))) {
                try {
                    services.modify(extra, "mention_extension", c -> c.proceed());
                    throw new AssertionError("shared capacity exceeded");
                } catch (java.util.concurrent.RejectedExecutionException expected) {
                    check(used(services, "handles", "mention_extension") == 0 && HOOKS.size() == 13
                            && attempts == before + 13, "refusal returns permit without physical attachment");
                }
            }
            registry.apply(config(false), published);
            check(HOOKS.isEmpty() && used(services, "handles", id) == 0, "disable removes published generation");
            registry.apply(on, published);
            before = attempts;
            failClose = true;
            try {
                registry.apply(config(false), published);
                registry.apply(on, published);
                check(used(services, "handles", id) == 13 && HOOKS.size() == 13 && attempts == before,
                        "failed cleanup stays charged and prevents duplicate generation");
            } finally { failClose = false; }
            registry.apply(config(false), published);
            check(HOOKS.isEmpty() && used(services, "handles", id) == 0
                    && used(services, "handles", "message_source_sharing") == 0
                    && used(services, "handles", "message_insert_sharing") == 0, "retry releases all partitions");
        }
        errors.clear();
        Method builder = aw1.d1.class.getDeclaredMethod("a", com.tencent.mm.storage.f9.class);
        try (var services = new RuntimeServices(api(), errors::add);
             var owner = services.modify(builder, "mention_extension", c -> c.proceed());
             var registry = registry(services, errors)) {
            failAt = attempts + 12; // builder already attached: fail the last of twelve new attachments
            try { registry.apply(on, published); } finally { failAt = 0; }
            check(!errors.isEmpty() && HOOKS.keySet().equals(Set.of(builder))
                    && used(services, "handles", id) == 0 && used(services, "handles", "mention_extension") == 1,
                    "partial sender installation leaves the existing owner intact");
        }
        check(HOOKS.isEmpty(), "last surviving owner released");
        for (int position = 1; position <= 13; position++) {
            List<Throwable> failures = new ArrayList<>();
            try (var services = new RuntimeServices(api(), failures::add);
                 var registry = registry(services, failures)) {
                failAt = attempts + position;
                try { registry.apply(on, published); } finally { failAt = 0; }
                check(!failures.isEmpty() && HOOKS.isEmpty(), "3220 native failure rollback " + position);
                for (String owner : List.of(id, "message_source_sharing", "message_insert_sharing",
                        "forward_menu_sharing")) {
                    check(used(services, "handles", owner) == 0, "failed native install returns " + owner);
                }
            }
        }
    }

    static void menus() throws Throwable {
        var environment = SecureMessage3220Checks.PUBLISHED;
        var on = SecureMessageChecks.config(127);
        var off = config(false);
        Method target = com.tencent.mm.ui.chatting.viewitems.o0.class.getDeclaredMethod("a", ak5.h4.class,
                android.view.View.class, android.view.ContextMenu.ContextMenuInfo.class);
        var contributors = List.of("message_forward", "script_plugins", "conversation_analysis", "edit_message",
                "voice_preview", "voice_panel", "mention_extension", "message_menu_grid");
        for (int round = 0; round < 20; round++) {
            boolean first = (round & 1) == 0;
            boolean closeFirst = (round & 2) == 0;
            List<Throwable> errors = new ArrayList<>();
            try (var services = new RuntimeServices(api(), errors::add); var registry = registry(services, errors)) {
                var row = SecureMessage3220Checks.row(1, 0);
                String original = SecureMessageSource.addMarker(row.G);
                row.G = original;
                row.t2 = new com.tencent.mm.storage.d9();
                var parsed = row.t2;
                row.s2 = new com.tencent.mm.storage.z8();
                var unrelated = row.s2;
                var tag = new com.tencent.mm.ui.chatting.viewitems.ws();
                tag.message = row;
                var view = new android.view.View();
                view.setTag(tag);
                Object[] args = {new ak5.h4(), view, null};
                int[] callbacks = {0};
                List<AutoCloseable> owners = new ArrayList<>();
                if (first) registry.apply(on, environment);
                for (String owner : contributors) {
                    owners.add(services.modify(target, owner, c -> {
                        check(row.G == original && row.t2 == parsed, "contributor sees original source before: " + owner);
                        Object result = c.proceed();
                        check(row.G == original && row.t2 == parsed, "contributor sees restored source after: " + owner);
                        callbacks[0]++;
                        return result;
                    }));
                }
                if (!first) registry.apply(on, environment);
                check(errors.isEmpty() && HOOKS.size() == 13 && used(services, "handles", "secure_message") == 13,
                        "full 3220 uses thirteen function handles with shared contributors");
                check(used(services, "handles", "forward_menu_sharing") == 1, "one physical menu target");
                var menu = new com.tencent.mm.ui.chatting.viewitems.o0();
                invoke(target, menu, args, () -> {
                    check(!SecureMessageSource.hasNode(row.G) && row.t2 == null,
                            "only native menu sees the temporary policy");
                    check(row.s2 == unrelated && !row.r, "menu preserves unrelated state and dirty flag");
                    return null;
                });
                check(callbacks[0] == contributors.size() && row.G == original && row.t2 == parsed,
                        "all direct contributors return after restoration");
                var failure = new IllegalArgumentException("fixture native menu");
                try {
                    invoke(target, menu, args, () -> { throw failure; });
                    throw new AssertionError("swallowed native menu exception");
                } catch (IllegalArgumentException actual) {
                    check(actual == failure && row.G == original && row.t2 == parsed,
                            "native error preserves identity and restores source");
                }
                if (closeFirst) {
                    registry.apply(off, environment);
                    check(HOOKS.size() == 1 && used(services, "handles", "secure_message") == 0,
                            "disabling secure policy retains contributors");
                    invoke(target, menu, args, () -> {
                        check(row.G == original && row.t2 == parsed, "native menu unchanged after anti disabled");
                        return null;
                    });
                }
                for (int i = 0; i < owners.size(); i++) {
                    owners.get(i).close();
                    if (!closeFirst) {
                        check(HOOKS.size() == 13 && used(services, "handles", "forward_menu_sharing") == 1,
                                "each contributor can close independently");
                    }
                }
                if (!closeFirst) {
                    invoke(target, menu, args, () -> {
                        check(!SecureMessageSource.hasNode(row.G), "anti remains after all contributors close");
                        return null;
                    });
                    registry.apply(off, environment);
                }
                check(HOOKS.isEmpty() && used(services, "handles", "forward_menu_sharing") == 0 && errors.isEmpty(),
                        "all menu owners released without cross-feature residue");
            }
        }
        List<Throwable> errors = new ArrayList<>();
        try (var services = new RuntimeServices(api(), errors::add); var registry = registry(services, errors)) {
            registry.apply(on, environment);
            int before = attempts;
            Method policy = w41.oa.class.getDeclaredMethod("C", com.tencent.mm.storage.f9.class);
            try {
                services.modify(policy, "script_plugins", c -> c.proceed());
                throw new AssertionError("unreviewed sharing accepted");
            } catch (java.util.concurrent.RejectedExecutionException expected) {
                check(attempts == before, "unreviewed policy target sharing still rejected");
            }
        }
    }

    public static void main(String[] args) throws Throwable {
        outbound();
        outboundLimits();
        menus();
        for(int round=0;round<20;round++){
            List<Throwable> errors=new ArrayList<>();
            try(var services=new RuntimeServices(api(),errors::add)){
                var registry=registry(services,errors);registry.apply(config(true),3180);
                check(errors.isEmpty(),"actual runtime installation "+errors);
                check(HOOKS.size()==15 && used(services,"handles","secure_message")==15,"exact 15 targets/subscriptions");
                check(used(services,"handles","message_source_sharing")==2,"two physical source targets");
                check(used(services,"handles","message_insert_sharing")==1,"insert adapter");
                check(used(services,"handles","forward_menu_sharing")==1,"menu adapter");
                Method builder=vu1.d1.class.getDeclaredMethod("a",com.tencent.mm.storage.e9.class);
                var other=services.modify(builder,"mention_extension",call->call.proceed());
                check(HOOKS.size()==15,"mention shares physical builder");
                registry.apply(config(false),3180);
                check(HOOKS.size()==1&&used(services,"handles","secure_message")==0,"other owner survives disable");
                other.close();registry.close();check(HOOKS.isEmpty(),"zero physical residue");
            }
        }
        for(int position=1;position<=15;position++){
            attempts=0;failAt=position;List<Throwable> errors=new ArrayList<>();
            try(var services=new RuntimeServices(api(),errors::add)){var registry=registry(services,errors);
                registry.apply(config(true),3180);check(!errors.isEmpty()&&HOOKS.isEmpty(),"native failure rollback "+position);
                check(used(services,"handles","secure_message")==0,"failed permit returned");registry.close();}
        }
        failAt=0;List<Throwable> errors=new ArrayList<>();
        try(var services=new RuntimeServices(api(),errors::add)){
            var registry=registry(services,errors);registry.apply(config(true),3180);failClose=true;
            registry.apply(config(false),3180);check(used(services,"handles","secure_message")==15,"failed unhook still charged");
            int old=attempts;registry.apply(config(true),3180);check(attempts==old,"old cleanup debt blocks reinstall");
            failClose=false;registry.close();check(HOOKS.isEmpty()&&used(services,"handles","secure_message")==0,"retry release");
        }
        System.out.println("PASS production RuntimeServices secure-message "+assertions+" assertions; API102 attachment double, no ART acceptance");
    }
}
