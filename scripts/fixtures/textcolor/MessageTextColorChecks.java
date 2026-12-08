package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import android.app.Application;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;
import android.widget.RelativeLayout;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.textcolor.MessageTextColorFeature;
import com.nice.mm.runtime.host.monet.MonetUiTheme;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;

/** Real installer/registry/renderer. Android, colours, shaders and native bind are explicit doubles. */
public final class MessageTextColorChecks {
    private static final Application APP = new Application();
    private static final String ID = MessageTextColorSettings.ID;
    private static final int ORIGINAL = 0xff123456;
    private static final int APPLIED = 0xff315579;
    private static void check(boolean value, String label) { if (!value) throw new AssertionError(label); }
    private static void boundedOptionalReflectionCache() {
        var cache = new com.nice.mm.runtime.host.message.MessageConcurrentMap<Integer, Integer>();
        for (int key = 0; key < 256; key++) cache.putIfAbsentIfAvailable(key, key);
        check(cache.size() == 256, "optional reflection cache fills its declared bound");
        check(cache.putIfAbsentIfAvailable(256, 256) == null && cache.size() == 256
                        && !cache.containsKey(256),
                "optional reflection cache skips retention at capacity without throwing or growing");
        check(cache.putIfAbsentIfAvailable(7, 999) == 7 && cache.get(7) == 7,
                "optional cache preserves existing entries at capacity");
    }
    private static Method target() throws Exception {
        return com.tencent.mm.ui.chatting.adapter.k.class.getMethod("E0", vv5.s0.class, int.class);
    }
    private static Method payload() throws Exception {
        return com.tencent.mm.view.recyclerview.WxRecyclerAdapter.class.getMethod(
                "F0", vv5.s0.class, int.class, List.class);
    }
    public static class FaultText extends TextView {
        public boolean failText, failLink, failRestore;
        public FaultText() { super(APP); }
        @Override public void setTextColor(int color) {
            super.setTextColor(color);
            if (failText) { failText = false; throw new IllegalStateException("after text write"); }
        }
        @Override public void setLinkTextColor(int color) {
            super.setLinkTextColor(color);
            if (failLink) { failLink = false; throw new IllegalStateException("after link write"); }
        }
        @Override public void setTextColor(ColorStateList colors) {
            if (failRestore) throw new IllegalStateException("restore refusal");
            super.setTextColor(colors);
        }
    }
    private static final class Row {
        final RelativeLayout root = new RelativeLayout(APP);
        final FaultText text = new FaultText();
        final vv5.s0 holder = new vv5.s0();
        final com.tencent.mm.storage.e9 message = new com.tencent.mm.storage.e9();
        final com.tencent.mm.ui.chatting.adapter.k adapter = new com.tencent.mm.ui.chatting.adapter.k();
        Row(long id) {
            text.setId(10); text.setText("hello body"); text.setTextColor(ORIGINAL);
            root.addView(text); holder.itemView = root;
            message.field_msgId = id; message.field_type = 1; message.field_talker = "room@chatroom";
            message.field_content = "sender:\nhello body";
            adapter.data.add(message);
        }
    }
    private static final class Run implements AutoCloseable {
        final List<Throwable> errors = new ArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final ConfigSchema schema = ConfigSchema.standard();
        final Map<String,Object> values = new HashMap<>(schema.defaults());
        final FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
        Run() {
            var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(ID)).findFirst().orElseThrow();
            registry.register(definition, context -> MessageTextColorFeature.install(context, APP));
            for (var key : List.of(MessageTextColorSettings.LEFT_LIGHT, MessageTextColorSettings.RIGHT_LIGHT,
                    MessageTextColorSettings.LEFT_DARK, MessageTextColorSettings.RIGHT_DARK)) values.put(key.id(), "#FF315579");
        }
        void apply(boolean enabled) {
            values.put(MessageTextColorSettings.ENABLED.id(), enabled);
            registry.apply(values,3180); Handler.drain(); registry.apply(values,3180); Handler.drain();
        }
        void bind(Row row) throws Throwable {
            bind(row, row.adapter, target(), () -> {});
        }
        void bind(Row row, Object receiver, Method method, Runnable nativeBind) throws Throwable {
            var hook = nativeHooks.get(method); check(hook != null,"exact bind hook installed: " + method.getName());
            var args = method.getParameterCount() == 2 ? List.of(row.holder, 0)
                    : List.of(row.holder, 0, List.of("fixture-payload"));
            int[] calls = {0};
            var chain = (XposedInterface.Chain) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{XposedInterface.Chain.class}, (self, operation, unused) -> switch (operation.getName()) {
                        case "getThisObject" -> receiver;
                        case "getArgs" -> args;
                        case "proceed", "proceedWith" -> { check(++calls[0] == 1,"host once"); nativeBind.run(); yield null; }
                        default -> throw new AssertionError(operation);
                    });
            Throwable[] failure = {null};
            Looper.onMain(() -> { try { hook.intercept(chain); } catch(Throwable error) { failure[0] = error; } });
            if (failure[0] != null) throw failure[0];
            check(calls[0] == 1,"native binding executed");
        }
        void healthy() {
            for (Throwable error : errors) error.printStackTrace();
            check(errors.isEmpty(),"no unexpected renderer errors");
            check(registry.states().get(ID).equals("ENABLED"),"enabled state");
        }
        @Override public void close() throws Exception {
            registry.close(); Handler.drain(); registry.close(); Handler.drain(); registry.close();
            services.close(); released(services);
            check(budget(services,RuntimeServices.class,"cacheBytes") == 0,"cache fully released");
            check(Handler.pending() == 0,"callback drain");
        }
    }
    private static void basic() throws Throwable {
        for (boolean dark : new boolean[]{false,true}) for (boolean outgoing : new boolean[]{false,true})
            try (var run = new Run()) {
                Resources.CONFIG.uiMode = dark ? 32 : 16;
                com.tencent.mm.ui.gk.darkMode = dark;
                run.values.put(MessageTextColorSettings.LEFT_LIGHT.id(),"#FF112233");
                run.values.put(MessageTextColorSettings.RIGHT_LIGHT.id(),"#FF223344");
                run.values.put(MessageTextColorSettings.LEFT_DARK.id(),"#FF334455");
                run.values.put(MessageTextColorSettings.RIGHT_DARK.id(),"#FF445566");
                run.apply(true); Row row = new Row(91); row.message.field_isSend = outgoing ? 1 : 0;
                run.bind(row); run.healthy();
                int expected = dark ? (outgoing ? 0xff445566 : 0xff334455) : (outgoing ? 0xff223344 : 0xff112233);
                check(row.text.getCurrentTextColor() == expected,"source four-colour selection");
                check(row.text.getPaint().linkColor == expected,"link follows text");
                check(MonetUiTheme.isForegroundProtected(row.text),"foreground protected while owned");
                run.bind(row); run.apply(false);
                check(row.text.getCurrentTextColor() == ORIGINAL,"disable restores original");
                check(!MonetUiTheme.isForegroundProtected(row.text),"protection restored");
            }
        Resources.CONFIG.uiMode = 16;
        com.tencent.mm.ui.gk.darkMode = false;
        try (var run = new Run()) {
            run.values.put(MessageTextColorSettings.LEFT_LIGHT.id(),"#FF112233,#FF445566"); run.apply(true);
            Row row = new Row(91); Shader original = new Shader(); row.text.getPaint().setShader(original);
            run.bind(row); run.healthy();
            check(row.text.getPaint().getShader() instanceof LinearGradient,"source gradient");
            run.apply(false);check(row.text.getPaint().getShader() == original,"exact shader restored");
        }
        System.out.println("PASS production text colour four selectors, text/link, same bind, gradient and exact baseline/protection restoration");
    }
    private static void hostDarkModeOverridesSystemConfiguration() throws Throwable {
        for (boolean hostDark : new boolean[]{true, false}) {
            try (var run = new Run()) {
                Resources.CONFIG.uiMode = hostDark ? 16 : 32;
                com.tencent.mm.ui.gk.darkMode = hostDark;
                run.values.put(MessageTextColorSettings.LEFT_LIGHT.id(), "#FF112233");
                run.values.put(MessageTextColorSettings.LEFT_DARK.id(), "#FF334455");
                run.apply(true);
                Row row = new Row(hostDark ? 801 : 802);
                row.message.field_isSend = 0;
                run.bind(row);
                run.healthy();
                int expected = hostDark ? 0xff334455 : 0xff112233;
                check(row.text.getCurrentTextColor() == expected,
                        "WeChat mode helper overrides mismatched platform uiMode: hostDark=" + hostDark);
                run.apply(false);
            }
        }
        com.tencent.mm.ui.gk.darkMode = false;
        Resources.CONFIG.uiMode = 16;
        System.out.println("PASS WeChat-owned dark mode takes precedence over mismatched platform uiMode");
    }

    private static void darkPayloadAndNativeRebind() throws Throwable {
        Resources.CONFIG.uiMode = 16;
        com.tencent.mm.ui.gk.darkMode = true;
        try (var run = new Run()) {
            int dark = 0xffeedd66, nativeText = 0xffd5d5d5, nativeLink = 0xff557899;
            run.values.put(MessageTextColorSettings.LEFT_DARK.id(), "#FFEEDD66,#FFAA9944");
            run.apply(true);
            Row row = new Row(803);
            run.bind(row, new com.tencent.mm.view.recyclerview.WxRecyclerAdapter(), payload(), () -> {});
            check(row.text.getCurrentTextColor() == ORIGINAL, "inherited payload outside chat remains untouched");
            run.bind(row, row.adapter, payload(), () -> {});
            check(row.text.getCurrentTextColor() == dark && row.text.getPaint().getShader() instanceof LinearGradient,
                    "first payload bind alone applies the WeChat dark colours");
            Shader nativeShader = new Shader();
            Runnable reset = () -> {
                row.text.setTextColor(nativeText);
                row.text.setLinkTextColor(nativeLink);
                row.text.getPaint().setShader(nativeShader);
            };
            for (Method method : List.of(payload(), target())) {
                run.bind(row, row.adapter, method, reset);
                check(row.text.getCurrentTextColor() == dark && row.text.getPaint().linkColor == dark
                                && row.text.getPaint().getShader() instanceof LinearGradient,
                        "same row and message must be recoloured after native text/link/shader writes");
            }
            run.healthy();
            run.apply(false);
            check(row.text.getCurrentTextColor() == nativeText && row.text.getPaint().linkColor == nativeLink
                            && row.text.getPaint().getShader() == nativeShader,
                    "disable restores the most recent native baseline exactly");
        } finally {
            com.tencent.mm.ui.gk.darkMode = false;
        }
        System.out.println("PASS real text-colour owner covers dark payload and native same-message rebind without touching non-chat lists");
    }

    private static void failures() throws Throwable {
        for (boolean link : new boolean[]{false,true}) try (var run = new Run()) {
            run.apply(true); Row row = new Row(91); row.text.failText = !link; row.text.failLink = link;
            run.bind(row);check(!run.errors.isEmpty(),"partial write recorded");
            run.errors.clear();run.bind(row);run.healthy();
            check(row.text.getCurrentTextColor() == APPLIED && row.text.getPaint().linkColor == APPLIED,"partial bind retries completely");
            row.text.failRestore=true;run.apply(false);
            check(run.registry.states().get(ID).equals("FAILED"),"restore failure retains generation");
            check(budget(run.services,RuntimeServices.class,"cacheBytes") == MessageTextColorSettings.STATE_BYTES,"failure retains weight");
            row.text.failRestore=false;run.errors.clear();run.apply(false);
            check(row.text.getCurrentTextColor() == ORIGINAL,"restoration retry");
            check(budget(run.services,RuntimeServices.class,"cacheBytes") == 0,"retry releases reservation");
        }
        try (var run = new Run()) {
            failTarget = target();try {run.apply(true);} finally {failTarget=null;}
            check(run.registry.states().get(ID).equals("FAILED") && nativeHooks.isEmpty(),"install rollback");
            run.errors.clear();run.apply(true);run.healthy();
            Row row=new Row(91);run.bind(row);row.text.setTextColor(0xff998877);run.apply(false);
            check(row.text.getCurrentTextColor()==0xff998877,"host replacement not overwritten");
        }
        System.out.println("PASS production partial text/link failures, retry, retained cleanup budget, native install rollback and host-write preservation");
    }
    private static void capacity() throws Throwable {
        try (var run = new Run()) {
            run.apply(true); var rows = new ArrayList<Row>();
            for (int i=0;i<129;i++) { Row row=new Row(100+i);rows.add(row);run.bind(row); }
            check(rows.get(127).text.getCurrentTextColor()==APPLIED,"128 live bindings admitted");
            check(rows.get(128).text.getCurrentTextColor()==ORIGINAL,"129th rejects before write");
            run.apply(false);
            for (Row row:rows)check(row.text.getCurrentTextColor()==ORIGINAL,"all obligations restored");
            for(int i=0;i<20;i++){run.apply(true);run.bind(rows.get(0));run.apply(false);}
            check(nativeHooks.isEmpty(),"20 cycles release native hooks");
        }
        System.out.println("PASS production 128 binding admission/refusal, complete restore and 20 enable/bind/disable cycles");
    }
    private static void stateLimitsAndLateCallbacks() throws Throwable {
        for(int states:new int[]{32,33}) try(var run=new Run()) {
            run.apply(true);Row row=new Row(92);
            int[][] specs=new int[states][2];int[] colors=new int[states];Arrays.fill(colors,ORIGINAL);
            row.text.setTextColor(new ColorStateList(specs,colors));
            run.bind(row);run.healthy();
            check(row.text.getCurrentTextColor()==(states==32?APPLIED:ORIGINAL),"32 states / 64 terms exact admission, 33 refusal");
            run.apply(false);check(row.text.getCurrentTextColor()==ORIGINAL,"stateful original restored");
        }
        try(var run=new Run()) {
            run.values.put(MessageTextColorSettings.LEFT_LIGHT.id(),"#FF112233,#FF445566");run.apply(true);
            Row row=new Row(93);row.text.setText("");row.text.width=0;run.bind(row);
            check(Handler.pending()>0,"zero-width gradient callback queued");
            run.apply(false);Handler.drain();
            check(row.text.getCurrentTextColor()==ORIGINAL && row.text.getPaint().getShader()==null,"late shader cannot write after disable");
        }
        try(var run=new Run()) {
            run.apply(true);Row row=new Row(94);run.bind(row);
            Handler.rejecting=true;
            try{run.apply(false);}finally{Handler.rejecting=false;}
            check(run.registry.states().get(ID).equals("FAILED"),"main-thread cleanup rejection retained");
            check(budget(run.services,RuntimeServices.class,"cacheBytes")==MessageTextColorSettings.STATE_BYTES,"rejected cleanup stays charged");
            run.errors.clear();run.apply(false);
            check(row.text.getCurrentTextColor()==ORIGINAL,"next control retries rejected cleanup");
        }
        try(var run=new Run()) {
            run.apply(true);Row row=new Row(95);run.bind(row);
            row.message.field_msgId=96;row.adapter.nullAt=0;run.bind(row);
            check(row.text.getCurrentTextColor()==APPLIED,"cached null getter uses data fallback");
            row.message.field_msgId=97;row.adapter.nullAt=-1;row.adapter.throwAt=0;run.bind(row);
            check(row.text.getCurrentTextColor()==APPLIED,"cached failing getter uses data fallback");
            run.healthy();
        }
        System.out.println("PASS production state-list exact capacity/refusal, stale shader cancellation, main-cleanup rejection/retry and cached native getter fallback");
    }

    private static void neatWrapperOwnership() throws Throwable {
        try(var run=new Run()) {
            run.apply(true);Row row=new Row(101);
            row.root.removeView(row.text);row.text.setId(0);
            var wrapper=new com.tencent.mm.ui.widget.MMNeat7extView(APP,row.text);wrapper.setId(10);row.root.addView(wrapper);
            run.bind(row);run.healthy();check(wrapper.textColor==APPLIED,"actual Neat setter used");
            wrapper.failLink=true;run.apply(false);
            check(run.registry.states().get(ID).equals("FAILED"),"wrapper restore failure retained");
            wrapper.failLink=false;run.errors.clear();run.apply(false);
            check(wrapper.linkColor==0xff112244 && row.text.getPaint().linkColor==0xff112244,"wrapper and node restore retry");
        }
        try(var run=new Run()) {
            run.apply(true);Row row=new Row(102);
            row.root.removeView(row.text);row.text.setId(0);
            var wrapper=new com.tencent.mm.ui.widget.MMNeat7extView(APP,row.text);wrapper.setId(10);row.root.addView(wrapper);
            run.bind(row);run.healthy();
            TextView replacement=new TextView(APP);replacement.setText("replacement");replacement.setTextColor(0xff998877);
            wrapper.wrapped=replacement;wrapper.textColor=0xff998877;wrapper.linkColor=0xff887766;
            run.apply(false);
            check(row.text.getCurrentTextColor()==ORIGINAL,"captured old node restored");
            check(wrapper.textColor==0xff998877 && wrapper.linkColor==0xff887766
                    && replacement.getCurrentTextColor()==0xff998877,"replacement wrapper/node not overwritten");
        }
        System.out.println("PASS production Neat wrapper setters, link-restore failure retry and exact weak wrapped-node replacement isolation");
    }


    private static void boundedFallbacksAndBranches() throws Throwable {
        // Use real installer binds, removing the stable body resource to exercise the source fallback.
        for (int count : new int[]{512,513}) try(var run=new Run()) {
            run.apply(true);Row row=new Row(200+count);row.text.setId(0);
            for(int i=0;i<count-2;i++) row.root.addView(new android.view.View(APP));
            run.bind(row);
            check(row.text.getCurrentTextColor()==(count==512?APPLIED:ORIGINAL),"512 row visits admitted / 513 rejected before write");
            if(count==512)run.healthy();else check(!run.errors.isEmpty(),"scan rejection reported");
        }
        for(int depth:new int[]{32,33})try(var run=new Run()) {
            run.apply(true);Row row=new Row(300+depth);row.text.setId(0);row.root.removeView(row.text);
            android.view.ViewGroup parent=row.root;
            for(int i=1;i<depth;i++){var child=new RelativeLayout(APP);parent.addView(child);parent=child;}
            parent.addView(row.text);run.bind(row);
            check(row.text.getCurrentTextColor()==(depth==32?APPLIED:ORIGINAL),"depth 32 admitted / 33 rejected before write");
        }
        for(int type:new int[]{1,34,49,50})try(var run=new Run()) {
            run.apply(true);Row row=new Row(400+type);row.message.field_type=type;
            if(type==50)row.text.setId(11);
            if(type==49)row.message.field_content="<msg><appmsg><type>57</type><title>quote</title></appmsg></msg>";
            run.bind(row);run.healthy();check(row.text.getCurrentTextColor()==APPLIED,"text/voice/quote/VoIP source branch");
        }
        try(var run=new Run()) {
            run.apply(true);Row row=new Row(500);row.message.field_type=49;
            row.message.field_content="<msg><appmsg><type>19</type><title>record</title></appmsg></msg>";
            row.text.setId(12);TextView second=new TextView(APP);second.setId(13);second.setTextColor(ORIGINAL);row.root.addView(second);
            run.bind(row);run.healthy();check(row.text.getCurrentTextColor()==APPLIED&&second.getCurrentTextColor()==APPLIED,"both record text targets");
            run.apply(false);check(second.getCurrentTextColor()==ORIGINAL,"record second target restored");
        }
        // Metadata unit check: real private production class, no host or reflection substitute.
        Class<?> type=Class.forName("com.nice.mm.runtime.host.textcolor.MessageTextColorRuntime$NativeAccess");
        Constructor<?> ctor=type.getDeclaredConstructor(Class.class);ctor.setAccessible(true);
        Object metadata=ctor.newInstance(com.tencent.mm.storage.e9.class);
        Field methods=type.getDeclaredField("methods"),fields=type.getDeclaredField("fields");methods.setAccessible(true);fields.setAccessible(true);
        Map<?,?> getters=(Map<?,?>)methods.get(metadata),members=(Map<?,?>)fields.get(metadata);
        check(getters.size()==7&&members.size()==12&&getters.containsKey("getId"),"positive and absent native metadata pre-resolved");
        Method getter=type.getDeclaredMethod("getter",Object.class,String.class);getter.setAccessible(true);
        var message=new com.tencent.mm.storage.e9();message.field_msgId=123;
        check(((Number)getter.invoke(metadata,message,"getMsgId")).longValue()==123,"cached native getter reads current instance value");
        message.field_msgId=456;check(((Number)getter.invoke(metadata,message,"getMsgId")).longValue()==456,"metadata never caches message content");
        System.out.println("PASS production row scan 512/513 and depth 32/33, voice/quote/VoIP/record branches and positive/absent native metadata reuse");
    }

    public static void main(String[] args) throws Throwable { boundedOptionalReflectionCache(); basic(); hostDarkModeOverridesSystemConfiguration(); darkPayloadAndNativeRebind(); failures(); capacity(); stateLimitsAndLateCallbacks(); neatWrapperOwnership(); boundedFallbacksAndBranches(); }
}
