package com.nice.mm.runtime;

import android.app.Application;
import android.os.Handler;
import android.os.Process;
import android.util.SparseArray;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.entry.SettingsEntry;
import com.nice.mm.runtime.features.terminate.QuickSettingsFeature;
import com.nice.mm.runtime.features.terminate.QuickTerminateFeature;
import com.nice.mm.runtime.host.terminate.CircledNDrawable;
import com.tencent.mm.ui.*;
import java.util.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.GameEmojiChecks.check;
import static com.nice.mm.runtime.QuickTerminateChecks.*;

/** Real managers/installers; Android, SettingsEntry launch and native interception are explicit doubles. */
public final class QuickSettingsChecks {
    static final class Session implements AutoCloseable {
        final Application app = new Application();
        final List<Throwable> errors = new ArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final FeatureRegistry registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
        final Map<String,Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        Session() {
            for (var definition : FeatureDefinitions.all()) {
                if (definition.id().equals(QuickSettingsSettings.ID))
                    registry.register(definition, c -> QuickSettingsFeature.install(c, app));
                if (definition.id().equals(QuickTerminateSettings.ID))
                    registry.register(definition, c -> QuickTerminateFeature.install(c, app));
            }
            SettingsEntry.opens = 0;
            SettingsEntry.available = true; SettingsEntry.failLaunch = false;
            Process.kills = 0;
            Process.failing = true;
        }
        void apply() { for (int i = 0; i < 3; i++) { registry.apply(values, 3180); Handler.drain(); } }
        void enabled(String id, boolean enabled) { values.put(id + ".enabled", enabled); apply(); }
        @Override public void close() throws Exception {
            registry.close(); Handler.drain(); registry.close(); services.close(); released(services);
            check(Handler.pending() == 0, "No retained main cleanup");
        }
    }

    static int position(wg menu, String title) {
        for (int i = 0; i < menu.s.size(); i++) if (menu.s.get(i).b.a.equals(title)) return i;
        return -1;
    }
    static void expect(wg menu, boolean terminate, boolean settings) {
        check(menu.s.size() == 2 + (terminate ? 1 : 0) + (settings ? 1 : 0), "Only enabled rows remain");
        check((position(menu, "一键强停") >= 0) == terminate && (position(menu, "Nice") >= 0) == settings, "Independent identity and title");
        for (int i = 0; i < menu.s.size(); i++) check(menu.s.keyAt(i) == i, "Contiguous native positions");
    }
    static void behavior() throws Exception {
        try (var s = new Session()) {
            s.apply(); check(nativeHooks.size() == 3 && s.errors.isEmpty(), "Default-on shortcut installs alone");
            check(budget(s.services, RuntimeServices.class, "handles") == 7, "Four feature and three shared physical handles");
            var source = original(); var menu = new wg(source); show(menu); expect(menu, false, true);
            check(source.size() == 2 && source != menu.s, "Original native dynamic configuration stays unchanged");
            var row = icon(render(menu.r, position(menu, "Nice"), null));
            check(row.getDrawable() instanceof CircledNDrawable && row.filter == -1, "Owned white circled N vector");
            click(menu, position(menu, "Nice"));
            check(SettingsEntry.opens == 1 && Process.kills == 0 && menu.dismisses == 1 && menu.clicks == 0, "Dismiss then open settings, never terminate/host-dispatch private ID");
            click(menu, 0); check(menu.clicks == 1 && menu.lastId == 10, "Ordinary item executes once");
            SettingsEntry.available = false; click(menu, position(menu, "Nice"));
            check(SettingsEntry.opens == 1 && Process.kills == 0 && menu.clicks == 1 && s.errors.isEmpty(), "Closed settings bridge fails closed without a synthetic error");
            SettingsEntry.available = true; s.errors.clear();
            SettingsEntry.failLaunch = true; click(menu, position(menu, "Nice"));
            check(s.errors.size() == 1 && s.errors.get(0) instanceof android.content.ActivityNotFoundException,
                    "Preserve actual launch failure type");
            SettingsEntry.failLaunch = false; s.errors.clear();
            int installed = attempts;
            s.values.put(ConfigSchema.LOGGING_ENABLED.id(), true); s.apply();
            check(attempts == installed, "Unrelated configuration does not reinstall");
            menu.failDismiss = true; click(menu, position(menu, "Nice")); menu.failDismiss = false;
            check(SettingsEntry.opens == 1 && Process.kills == 0, "Dismiss failure does not launch or terminate");
        }
        System.out.println("PASS default-on Nice injection, native item preservation, circled-N render, ordinary action, launch failure/dismiss guard and zero termination");
    }
    static void coexistence() throws Exception {
        for (boolean terminateFirst : new boolean[]{false,true}) for (boolean terminateClosesFirst : new boolean[]{false,true}) {
            try (var s = new Session()) {
                s.enabled(QuickSettingsSettings.ID, false);
                for (int round = 0; round < 20; round++) {
                    String first = terminateFirst ? QuickTerminateSettings.ID : QuickSettingsSettings.ID;
                    String second = terminateFirst ? QuickSettingsSettings.ID : QuickTerminateSettings.ID;
                    s.enabled(first, true); s.enabled(second, true);
                    check(nativeHooks.size() == 3 && s.errors.isEmpty(), "Two owners share exactly three physical targets");
                    check(budget(s.services, RuntimeServices.class, "handles") == 11, "Eight feature plus three physical handles");
                    var menu = new wg(original()); show(menu); expect(menu, true, true);
                    Object power = menu.s.get(position(menu,"一键强停"));
                    Object nice = menu.s.get(position(menu,"Nice"));
                    for (int i=0;i<4;i++) show(menu);
                    expect(menu, true, true);
                    check(menu.s.get(position(menu,"一键强停")) == power && menu.s.get(position(menu,"Nice")) == nice, "Stable row identity across shows");
                    var copied = new SparseArray<tg>();
                    for (int i=0;i<menu.s.size();i++) copied.put(i, menu.s.get(i));
                    menu.s = copied; show(menu); expect(menu,true,true);
                    var n = icon(render(menu.r,position(menu,"Nice"),null));
                    var p = icon(render(menu.r,position(menu,"一键强停"),null));
                    check(n.getDrawable() instanceof CircledNDrawable && !(p.getDrawable() instanceof CircledNDrawable), "Icon isolation after reviewed array copying");
                    click(menu,position(menu,"Nice"));
                    int kills=Process.kills; click(menu,position(menu,"一键强停"));
                    check(Process.kills == kills+1 && menu.clicks == 0 && SettingsEntry.opens == round+1, "Both private actions handled once");
                    // Simulated kill denial is deliberate; clear its single reported error before next generation.
                    s.errors.clear();
                    String closing = terminateClosesFirst ? QuickTerminateSettings.ID : QuickSettingsSettings.ID;
                    String remaining = terminateClosesFirst ? QuickSettingsSettings.ID : QuickTerminateSettings.ID;
                    s.enabled(closing,false); expect(menu,!terminateClosesFirst,terminateClosesFirst);
                    check(nativeHooks.size()==3, "Other owner retains hooks and menu entry");
                    show(menu); expect(menu,!terminateClosesFirst,terminateClosesFirst);
                    s.enabled(remaining,false); expect(menu,false,false);
                    check(nativeHooks.isEmpty() && s.errors.isEmpty(), "Both closes release all subscriptions/targets");
                }
            }
        }
        System.out.println("PASS 80 two-owner enable/close cycles, both orders, copied arrays, no duplicates, independent icons/clicks/cleanup and exact 11-handle peak");
    }
    static void failures() throws Exception {
        for (var target : List.of(SHOW,CLICK,RENDER)) try (var s=new Session()) {
            failTarget=target;
            try { s.apply(); } finally { failTarget=null; }
            check(s.registry.states().get(QuickSettingsSettings.ID).equals("FAILED"), "Installation failure explicit");
            check(nativeHooks.isEmpty(), "Partial install rolls back all physical and subscription resources");
            s.errors.clear(); s.apply();
            check(nativeHooks.size()==3, "Failure retry succeeds");
        }
        try(var s=new Session()) {
            s.apply();s.enabled(QuickTerminateSettings.ID,true);
            var menu=new wg(original());show(menu);
            menu.r.failing=true;s.enabled(QuickSettingsSettings.ID,false);
            check(budget(s.services,RuntimeServices.class,"ownedHandles")==2, "Failed settings cleanup remains charged beside live termination owner");
            check(nativeHooks.size()==3, "Cleanup failure does not uninstall other owner");
            menu.r.failing=false;s.errors.clear();s.apply();expect(menu,true,false);
            check(budget(s.services,RuntimeServices.class,"ownedHandles")==1,"Explicit cleanup retry releases only failed owner");
            s.enabled(QuickSettingsSettings.ID,true);show(menu);expect(menu,true,true);
            var stale=nativeHooks.get(CLICK);
            s.enabled(QuickSettingsSettings.ID,false);s.enabled(QuickTerminateSettings.ID,false);
            try { android.os.Looper.onMain(() -> {
                try { invokeHook(stale,CLICK,menu,null,null,0,0L); }
                catch (Throwable failure) { throw new AssertionError(failure); }
            }); } catch (RuntimeException e) { throw e; }
            check(SettingsEntry.opens==0 && Process.kills==0 && menu.clicks==1,"Late physical callback cannot invoke either closed action");
        } finally { failTarget=null; }
        check(!SharedPlusMenuTargets.accepts(SHOW,"unreviewed") && !SharedPlusMenuTargets.accepts(RENDER,QuickSettingsSettings.ID), "No broad target/owner whitelist");
        System.out.println("PASS each new-owner install failure, rollback/retry, charged failed main cleanup, independent surviving owner and stale callback guard");
    }
    static void relatedGraph() throws Exception {
        for (boolean shortcutFirst : new boolean[]{false,true}) try (var prior = new ForwardCombinationChecks.Session()) {
            var registry = new FeatureRegistry(ConfigSchema.standard(), prior.services, "com.tencent.mm", prior.errors::add);
            for (var definition : FeatureDefinitions.all()) {
                if (definition.id().equals(QuickSettingsSettings.ID))
                    registry.register(definition, c -> QuickSettingsFeature.install(c, prior.app));
                if (definition.id().equals(QuickTerminateSettings.ID))
                    registry.register(definition, c -> QuickTerminateFeature.install(c, prior.app));
            }
            prior.old(false); prior.forward(false);
            if (!shortcutFirst) { prior.old(true); prior.forward(true); }
            var existing = new HashMap<>(nativeHooks);
            prior.values.put(QuickSettingsSettings.ENABLED.id(), true);
            prior.values.put(QuickTerminateSettings.ENABLED.id(), true);
            registry.apply(prior.values,3180);
            ForwardCombinationChecks.retain(existing);
            if (shortcutFirst) { prior.old(true); prior.forward(true); }
            var menu = new wg(original()); show(menu); expect(menu,true,true);
            check(prior.errors.isEmpty(), "Both actions coexist with every retained older graph consumer");
            int opens = SettingsEntry.opens; click(menu,position(menu,"Nice"));
            check(SettingsEntry.opens==opens+1, "Settings action while older graph enabled");
            prior.values.put(QuickTerminateSettings.ENABLED.id(),false);
            registry.apply(prior.values,3180); Handler.drain(); registry.apply(prior.values,3180);
            expect(menu,false,true);
            check(prior.errors.isEmpty(), "Closing termination preserves settings and prior features");
            prior.values.put(QuickSettingsSettings.ENABLED.id(),false);
            registry.apply(prior.values,3180); Handler.drain(); registry.apply(prior.values,3180);
            expect(menu,false,false);
            prior.forward(false); prior.old(false); registry.close(); Handler.drain(); registry.close();
            check(nativeHooks.isEmpty(), "Related graph closes without retained native targets");
        }
        System.out.println("PASS both new menu consumers with retained forward/payment/avatar/details/swipe/plugin graph in both installation orders");
    }

    static void vector() {
        var icon=new CircledNDrawable(2);
        check(icon.getIntrinsicWidth()==48 && icon.getIntrinsicHeight()==48,"Density-aware intrinsic size");
        var canvas=new android.graphics.Canvas();icon.setBounds(0,0,48,72);icon.draw(canvas);
        check(canvas.circles==1 && canvas.paths==1 && canvas.radius==9 && canvas.sx==2 && canvas.sy==2 && canvas.saves==canvas.restores,"Circle and four-point N drawn proportionally without canvas-state leaks");
        icon.setBounds(0,0,0,0);icon.draw(canvas);check(canvas.circles==1,"Empty bounds do not draw");
        icon.setAlpha(100);icon.setColorFilter(new android.graphics.ColorFilter());
        System.out.println("PASS production vector path/circle, density/aspect ratio, empty bounds and balanced canvas save/restore; pixels await device");
    }
    public static void main(String[] args) throws Exception { behavior();coexistence();failures();relatedGraph();vector(); }
}
