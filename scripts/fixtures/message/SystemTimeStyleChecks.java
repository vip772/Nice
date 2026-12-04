package com.nice.mm.runtime;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.chattime.ChatTimeStyleFeature;
import com.nice.mm.runtime.host.chattime.ChatTimeStyleRuntime;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.text.SimpleDateFormat;
import java.util.*;
/** Production installer/registry/shared native adapter. Android and WeChat objects are explicit doubles. */
public final class SystemTimeStyleChecks {
    private static final Application APP = new Application();
    private static final String ID = ChatTimeStyleSettings.ID;
    private static final String CUSTOM = ChatTimeStyleSettings.MODE_CUSTOM;
    private static final String HIDDEN = ChatTimeStyleSettings.MODE_HIDDEN;
    private static final String ORIGINAL = ChatTimeStyleSettings.MODE_ORIGINAL;
    private static Method target() throws Exception {
        return xl5.g.class.getDeclaredMethod("h", vv5.s0.class, vv5.c.class, int.class, int.class, boolean.class, List.class);
    }
    private static void check(boolean value, String label) { if (!value) throw new AssertionError(label); }
    interface Body { Object run() throws Throwable; }
    private static final class Row {
        final View root = new View(APP);
        final TextView time = new TextView(APP);
        final com.tencent.mm.ui.chatting.viewitems.h0 holder = new com.tencent.mm.ui.chatting.viewitems.h0();
        final vv5.s0 adapter = new vv5.s0();
        final com.tencent.mm.storage.e9 message = new com.tencent.mm.storage.e9();
        Row() {
            holder.timeTV = time; root.setTag(holder); adapter.itemView = root;
            message.field_msgId = 91; message.field_createTime = 1700000000123L;
        }
    }
    private static final class Run implements AutoCloseable {
        final List<Throwable> errors = new ArrayList<>();
        final RuntimeServices resources = new RuntimeServices(api(), errors::add);
        final ConfigSchema schema = ConfigSchema.standard();
        final Map<String,Object> values = new HashMap<>(schema.defaults());
        final FeatureRegistry registry = new FeatureRegistry(schema, resources, "com.tencent.mm", errors::add);
        int installations;
        Run() {
            var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(ID)).findFirst().orElseThrow();
            registry.register(definition, context -> { installations++; ChatTimeStyleFeature.install(context, APP); });
        }
        void style(String mode, String pattern) {
            values.put(ChatTimeStyleSettings.MODE.id(), mode);
            values.put(ChatTimeStyleSettings.ENABLED.id(), true);
            values.put(ChatTimeStyleSettings.FORMAT.id(), pattern);
            apply();
        }
        void enabled(boolean enabled) {
            values.put(ChatTimeStyleSettings.ENABLED.id(), enabled);
            apply();
        }
        void apply() {
            registry.apply(values, 3180);
            ChatTimeStyleRuntime.configure(values);
            Handler.drain();
        }
        void bind(Row row, String text, int visibility) throws Throwable {
            Object[] args = {row.adapter, new am5.d(), 0, 0, false, List.of(row.message)};
            var hook = nativeHooks.get(target());
            check(hook != null, "Installed exact native target");
            int[] calls = {0};
            var chain = (XposedInterface.Chain) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{XposedInterface.Chain.class}, (self,event,arguments) -> switch(event.getName()) {
                    case "getThisObject" -> new xl5.g();
                    case "getArgs" -> Arrays.asList(args);
                    case "proceed", "proceedWith" -> {
                        check(++calls[0] == 1, "Host exactly once");
                        row.time.setText(text); row.time.setVisibility(visibility); yield null;
                    }
                    default -> throw new AssertionError(event);
                });
            Throwable[] failure = {null};
            Looper.onMain(() -> { try { hook.intercept(chain); } catch (Throwable error) { failure[0] = error; } });
            if (failure[0] != null) throw failure[0];
            check(calls[0] == 1, "Native call required");
        }
        String state() { return registry.states().get(ID); }
        @Override public void close() {
            registry.close(); Handler.drain(); registry.close(); resources.close(); Handler.drain();
            try {
                released(resources);
                check(budget(resources, RuntimeServices.class, "cacheBytes") == 0, "Cache budget released");
                check(Handler.pending() == 0, "Callbacks released");
            } catch (Exception error) { throw new AssertionError(error); }
        }
    }
    private static String formatted(long time, String pattern) { return new SimpleDateFormat(pattern).format(new Date(time)); }
    private static void behavior() throws Throwable {
        try (var run = new Run()) {
            run.style(CUSTOM, "yyyy/MM/dd HH:mm:ss");
            check(run.state().equals("ENABLED"), "Feature installed");
            var row = new Row(); run.bind(row, "native", View.VISIBLE);
            check(row.time.getText().toString().equals(formatted(row.message.field_createTime, "yyyy/MM/dd HH:mm:ss")), "Native message timestamp");
            int count = run.installations;
            run.style(HIDDEN, "HH:mm");
            check(row.time.getVisibility() == View.GONE && run.installations == count, "Live hide without reinstall");
            run.style(CUSTOM, "HH:mm");
            check(row.time.getVisibility() == View.VISIBLE && row.time.getText().toString().equals(formatted(row.message.field_createTime, "HH:mm")), "Live custom restores native visibility");
            run.style(CUSTOM, "invalid pattern [");
            check(row.time.getText().toString().equals(formatted(row.message.field_createTime, ChatTimeStyleSettings.DEFAULT_TIME_FORMAT)), "Invalid pattern source fallback");
            run.style(CUSTOM, "");
            check(row.time.getText().toString().equals(formatted(row.message.field_createTime, ChatTimeStyleSettings.DEFAULT_TIME_FORMAT)), "Blank source fallback");
            run.bind(row, "new native", View.GONE);
            check(row.time.getVisibility() == View.GONE && row.time.getText().toString().equals("new native"), "No extra native time bars");
            run.enabled(false); Handler.drain(); run.registry.apply(run.values, 3180);
            check(row.time.getText().toString().equals("new native") && row.time.getVisibility() == View.GONE, "Independent switch restores latest recycled row");
            check(nativeHooks.isEmpty(), "Independent switch releases hook");
            check(run.errors.isEmpty(), "No behavior errors");
        }
        System.out.println("PASS production time style custom/hidden/original, live updates, recycled rows, fallback and native visibility");
    }
    private static void independentSwitch() throws Throwable {
        for (String mode : List.of(ORIGINAL, CUSTOM, HIDDEN)) try (var run = new Run()) {
            run.values.put(ChatTimeStyleSettings.MODE.id(), mode);
            run.values.put(ChatTimeStyleSettings.FORMAT.id(), "HH:mm");
            run.enabled(false);
            check(run.state().equals("DISABLED") && run.installations == 0 && nativeHooks.isEmpty(),
                    "Saved style never activates a disabled feature");
            var row = new Row();
            for (int cycle = 0; cycle < 20; cycle++) {
                run.enabled(true);
                check(run.state().equals("ENABLED") && nativeHooks.size() == 1, "Switch alone installs saved mode");
                run.bind(row, "native", View.VISIBLE);
                check(mode.equals(HIDDEN) ? row.time.getVisibility() == View.GONE
                        : row.time.getVisibility() == View.VISIBLE && row.time.getText().toString().equals(
                                mode.equals(CUSTOM) ? formatted(row.message.field_createTime, "HH:mm") : "native"),
                        "Saved mode applies after reopen");
                run.enabled(false);
                run.registry.apply(run.values, 3180); // Reconcile deferred cleanup after the main queue exits.
                check(row.time.getVisibility() == View.VISIBLE && row.time.getText().toString().equals("native"),
                        "Switch off restores native text and visibility without resetting style");
                check(nativeHooks.isEmpty() && budget(run.resources, RuntimeServices.class, "cacheBytes") == 0,
                        "Switch off releases native hook and cached owner");
                check(run.values.get(ChatTimeStyleSettings.MODE.id()).equals(mode)
                        && run.values.get(ChatTimeStyleSettings.FORMAT.id()).equals("HH:mm"),
                        "Mode and format survive twenty independent toggles");
            }
            run.style(CUSTOM, "HH:mm");
            run.bind(row, "native", View.VISIBLE);
            int count = run.installations;
            run.style(ORIGINAL, "HH:mm");
            check(run.state().equals("ENABLED") && run.installations == count && nativeHooks.size() == 1,
                    "Original is a style, not the independent activation switch");
            check(row.time.getText().toString().equals("native"), "Original mode restores native time");
            run.enabled(false);
            check(run.errors.isEmpty(), "Independent switching has no lifecycle errors");
        }
        System.out.println("PASS independent switch with all three saved modes: defaults off, 60 enable/disable cycles, native restoration, preserved style, zero hook/cache residue and original-mode hot update");
    }
    private static void ownership() throws Throwable {
        for (boolean textChanged : new boolean[]{false,true}) try(var run = new Run()) {
            run.style(HIDDEN, "HH:mm"); var row = new Row(); run.bind(row, "native", View.VISIBLE);
            if(textChanged) row.time.setText("host rebound"); else row.time.setVisibility(4);
            run.enabled(false); Handler.drain(); run.registry.apply(run.values,3180);
            check(textChanged ? row.time.getText().toString().equals("host rebound") : row.time.getVisibility() == 4,
                    "Close preserves host replacement of text or visibility");
        }
        try(var run = new Run()) {
            run.style(CUSTOM,"HH:mm"); var rows = new ArrayList<Row>();
            for(int i=0;i<129;i++){var row=new Row();rows.add(row);run.bind(row,"native "+i,View.VISIBLE);}
            check(rows.get(128).time.getText().toString().equals("native 128"),"Capacity rejection preserves native row");
            run.enabled(false); Handler.drain(); run.registry.apply(run.values,3180);
            for(int i=0;i<rows.size();i++)check(rows.get(i).time.getText().toString().equals("native "+i),"All retained live rows recover");
        }
        System.out.println("PASS text/visibility ownership and 128-live-view capacity/complete restoration");
    }
    private static void sharing() throws Throwable {
        for(String related:List.of("message_details","anti_recall"))
            for(boolean first:List.of(false,true)) for(boolean closeTimeFirst:List.of(false,true)) {
                try(var run=new Run()) {
                    int[] observed={0}; AutoCloseable other;
                    if(first){run.style(CUSTOM,"HH:mm");other=run.resources.modify(target(),related,call->{observed[0]++;return call.proceed();});}
                    else {other=run.resources.modify(target(),related,call->{observed[0]++;return call.proceed();});run.style(CUSTOM,"HH:mm");}
                    var row=new Row();run.bind(row,"native",View.VISIBLE);
                    check(nativeHooks.size()==1 && observed[0]==1,"Shared physical hook and related owner");
                    if(closeTimeFirst){run.enabled(false);check(nativeHooks.size()==1,"Related survives time close");other.close();}
                    else {other.close();run.bind(row,"rebound",View.VISIBLE);run.enabled(false);}
                    Handler.drain();run.registry.apply(run.values,3180);
                    check(nativeHooks.isEmpty(),"All owners released");
                    for(int cycle=0;cycle<20;cycle++){
                        run.style(CUSTOM,"HH:mm");run.bind(row,"native",View.VISIBLE);run.enabled(false);
                        Handler.drain();run.registry.apply(run.values,3180);
                    }
                    check(run.errors.isEmpty(),"No lifecycle/adapter errors");
                }
            }
        System.out.println("PASS details/recall both enable/close orders, single host execution, independent close and 160 reopen cycles");
    }
    private static void failures() throws Throwable {
        try(var run = new Run()) {
            failTarget = target();
            try { run.style(CUSTOM, "HH:mm"); } finally { failTarget = null; }
            check(run.state().equals("FAILED") && nativeHooks.isEmpty(), "Native install failure rolls back");
            run.errors.clear(); run.style(CUSTOM, "HH:mm");
            check(run.state().equals("ENABLED"), "Explicit retry after rollback");
            var row = new Row(); run.bind(row, "native", View.VISIBLE);
            Handler.rejecting = true;
            try { run.enabled(false); } finally { Handler.rejecting = false; }
            check(run.state().equals("FAILED"), "Rejected main cleanup retains failed generation");
            run.enabled(false); Handler.drain(); run.registry.apply(run.values,3180);
            check(row.time.getText().toString().equals("native"), "Cleanup retries and restores");
            run.errors.clear();run.style(CUSTOM,"HH:mm");
            check(run.state().equals("ENABLED"), "Can reopen after cleanup retry");
        } finally { failTarget=null;Handler.rejecting=false; }
        try(var run = new Run()) {
            run.style(CUSTOM,"HH:mm");var row=new Row();run.bind(row,"native",View.VISIBLE);
            Handler.rejecting=true;
            try { run.style(HIDDEN,"HH:mm"); } finally { Handler.rejecting=false; }
            run.style(HIDDEN,"HH:mm");
            check(row.time.getVisibility()==View.GONE,"Rejected refresh retries on next control event");
            run.style(CUSTOM,"ss");run.values.put(ChatTimeStyleSettings.ENABLED.id(),false);
            run.registry.apply(run.values,3180);
            Handler.drain();run.registry.apply(run.values,3180);
            check(row.time.getText().toString().equals("native"),"Queued old refresh cannot write after disable");
        }
        System.out.println("PASS install rollback, main-queue rejection, retained cleanup/retry, refresh retry and late callbacks");
    }
    public static void main(String[] args) throws Throwable { behavior(); independentSwitch(); ownership(); sharing(); failures(); }
}
