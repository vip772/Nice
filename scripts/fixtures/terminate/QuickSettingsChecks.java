package com.nice.mm.runtime;

import android.app.Application;
import android.os.Handler;
import android.os.Process;
import android.util.SparseArray;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.entry.SettingsEntry;
import com.nice.mm.runtime.features.terminate.QuickSettingsFeature;
import com.nice.mm.runtime.features.terminate.QuickTerminateFeature;
import com.nice.mm.runtime.host.terminate.CircledNDrawable;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.tencent.mm.ui.*;
import java.util.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.GameEmojiChecks.check;
import static com.nice.mm.runtime.QuickTerminateChecks.*;

/** Real managers/installers; Android, SettingsEntry launch and native interception are explicit doubles. */
public final class QuickSettingsChecks {
    static final FeatureEnvironment HOST = HostCapabilityManifest.environment(HostProfile.V8078_3180);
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
        void apply() { for (int i = 0; i < 3; i++) { registry.apply(values, HOST); Handler.drain(); } }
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
            var family = new FeatureEnvironment(HOST.profile(), Set.of(), HOST.capabilities());
            s.registry.apply(s.values, family);
            check(nativeHooks.size() == 3 && s.errors.isEmpty(), "3180 family resolves shortcut targets");
            var menu = new wg(original()); show(menu); expect(menu, false, true);
            click(menu, position(menu, "Nice"));
            check(SettingsEntry.opens == 1 && Process.kills == 0, "3180 family shortcut launches settings");
        }
        try (var s = new Session()) {
            for (var missing : List.of(HostCapability.QUICK_TERMINATE_MENU, HostCapability.SETTINGS_ENTRY)) {
                var capabilities = new HashSet<>(HOST.capabilities());
                capabilities.remove(missing);
                s.registry.apply(s.values, new FeatureEnvironment(HOST.profile(), capabilities));
                var status = s.registry.featureStatuses().get(QuickSettingsSettings.ID);
                check(status.missingRequired().equals(Set.of(missing)) && status.runtimeState().equals("UNSUPPORTED")
                        && nativeHooks.isEmpty(), "3180 shortcut requires both menu and settings contracts");
            }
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
                    int opens = SettingsEntry.opens, kills = Process.kills;
                    click(menu,position(menu,"Nice"));
                    click(menu,position(menu,"一键强停"));
                    check(Process.kills == kills+1 && menu.clicks == 0 && SettingsEntry.opens == opens+1, "Both private actions handled once");
                    // Simulated kill denial is deliberate; clear its single reported error before next generation.
                    check(s.errors.size() == 1 && s.errors.get(0) instanceof SecurityException, "Only simulated kill failure");
                    s.errors.clear();
                    String closing = terminateClosesFirst ? QuickTerminateSettings.ID : QuickSettingsSettings.ID;
                    String remaining = terminateClosesFirst ? QuickSettingsSettings.ID : QuickTerminateSettings.ID;
                    s.enabled(closing,false); expect(menu,!terminateClosesFirst,terminateClosesFirst);
                    check(nativeHooks.size()==3 && budget(s.services,RuntimeServices.class,"handles")==7,
                            "Other owner retains only its own subscriptions and the three physical hooks");
                    show(menu); expect(menu,!terminateClosesFirst,terminateClosesFirst);
                    var survivor = render(menu.r, 2, null);
                    check(menu.s.get(2) == (terminateClosesFirst ? nice : power)
                            && (icon(survivor).getDrawable() instanceof CircledNDrawable) == terminateClosesFirst,
                            "Remaining row keeps identity and correct icon");
                    onMain(CLICK, menu, null, survivor, 2, 0L);
                    check(menu.clicks == 0 && menu.dismisses == 3
                            && SettingsEntry.opens == opens + (terminateClosesFirst ? 2 : 1)
                            && Process.kills == kills + (terminateClosesFirst ? 1 : 2), "Remaining action still works alone");
                    s.enabled(remaining,false); expect(menu,false,false);
                    check(nativeHooks.isEmpty() && s.errors.isEmpty(), "Both closes release all subscriptions/targets");
                }
            }
        }
        System.out.println("PASS 80 two-owner enable/close cycles, both orders, copied arrays, no duplicates, independent icons/clicks/cleanup and exact 11-handle peak");
    }
    static void retiredView() throws Exception {
        for (boolean settingsFirst : new boolean[]{false, true}) try (var s = new Session()) {
            String first = settingsFirst ? QuickSettingsSettings.ID : QuickTerminateSettings.ID;
            String second = settingsFirst ? QuickTerminateSettings.ID : QuickSettingsSettings.ID;
            s.values.put(QuickSettingsSettings.ENABLED.id(), false);
            s.enabled(first, true);
            var menu = new wg(original());
            show(menu);
            int old = position(menu, settingsFirst ? "Nice" : "一键强停");
            var view = render(menu.r, old, null);
            s.enabled(second, true);
            show(menu);
            s.values.put(first + ".enabled", false);
            s.registry.apply(s.values, HOST);
            check(Handler.pending() == 1 && menu.s.size() == 4, "Retiring row waits for main cleanup");
            onMain(CLICK, menu, null, view, old, 0L);
            check(Process.kills == 0 && SettingsEntry.opens == 0 && menu.clicks == 0, "No retired click during cleanup");
            Handler.drain(); s.apply();
            check(position(menu, settingsFirst ? "一键强停" : "Nice") == old, "Surviving row occupies retired position");
            onMain(CLICK, menu, null, view, old, 0L);
            check(Process.kills == 0 && SettingsEntry.opens == 0 && menu.clicks == 0,
                    "Retired view cannot trigger the surviving action");
            onMain(CLICK, menu, null, render(menu.r, old, view), old, 0L);
            check(Process.kills == (settingsFirst ? 1 : 0) && SettingsEntry.opens == (settingsFirst ? 0 : 1)
                    && menu.clicks == 0, "Freshly rendered survivor can still be selected");
        }
        System.out.println("PASS 3180 Quick-only stale views blocked before/after compaction, both surviving actions clickable");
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
            registry.apply(prior.values,HOST);
            ForwardCombinationChecks.retain(existing);
            if (shortcutFirst) { prior.old(true); prior.forward(true); }
            var menu = new wg(original()); show(menu); expect(menu,true,true);
            check(prior.errors.isEmpty(), "Both actions coexist with every retained older graph consumer");
            int opens = SettingsEntry.opens; click(menu,position(menu,"Nice"));
            check(SettingsEntry.opens==opens+1, "Settings action while older graph enabled");
            prior.values.put(QuickTerminateSettings.ENABLED.id(),false);
            registry.apply(prior.values,HOST); Handler.drain(); registry.apply(prior.values,HOST);
            expect(menu,false,true);
            check(prior.errors.isEmpty(), "Closing termination preserves settings and prior features");
            prior.values.put(QuickSettingsSettings.ENABLED.id(),false);
            registry.apply(prior.values,HOST); Handler.drain(); registry.apply(prior.values,HOST);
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
    public static void main(String[] args) throws Exception { behavior();coexistence();retiredView();failures();relatedGraph();vector(); }
}
