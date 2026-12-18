package com.nice.mm.runtime.host.monet;

import android.app.*;
import android.content.Context;
import android.content.res.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.features.monet.MonetFeature;
import com.tencent.mm.ui.LauncherUI;
import fixture.Hooks;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.function.Function;

/** Actual production owner/core registry; Android APIs and native interception are explicit doubles. */
public final class MonetRuntimeChecks {
    private static final String ID = MonetSettings.ID;
    private static final int MODIFY_TARGETS = 31;
    private static final int PHYSICAL_TARGETS = MODIFY_TARGETS + 26;
    private static final Method TEXT;
    static {
        try { TEXT = TextView.class.getMethod("setTextColor", int.class); }
        catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }
    static void check(boolean condition, String reason) { if (!condition) throw new AssertionError(reason); }
    static int color(View view) { return ((ColorDrawable) view.getBackground()).getColor(); }
    static int text(TextView view) { return view.getTextColors().getDefaultColor(); }
    /** Explicit test-side framework colour source, independent of the production helper. */
    static android.graphics.ColorFilter filter(Drawable drawable) {
        if (drawable instanceof NinePatchDrawable patch) return patch.getPaint().getColorFilter();
        if (drawable instanceof BitmapDrawable bitmap) return bitmap.getPaint().getColorFilter();
        if (drawable.getClass() == StateListDrawable.class) {
            try {
                Field field = android.graphics.drawable.DrawableContainer.DrawableContainerState.class.getDeclaredField("mColorFilter");
                field.setAccessible(true);
                var value = (android.graphics.ColorFilter) field.get(drawable.getConstantState());
                if (value != null) return value;
                Drawable current = drawable.getCurrent();
                return current == null || current == drawable ? null : filter(current);
            } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
        }
        return drawable.getColorFilter();
    }
    private static final class ProtectedRoot extends ViewGroup implements com.nice.mm.runtime.host.groupbar.GroupBarSurface.Root {
        ProtectedRoot(Activity a) { super(a); }
    }

    static final class Services implements FeatureResources, AutoCloseable {
        final FeatureDefinition definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(ID)).findFirst().orElseThrow();
        final FeatureResourcePlan plan = new FeatureResourcePlan(List.of(definition));
        final ResourceBudget handles = new ResourceBudget(plan.handlePartitions());
        final ResourceBudget owned = new ResourceBudget(plan.partitions(FeatureBudget::ownedHandles));
        final ResourceBudget modifying = new ResourceBudget(plan.partitions(FeatureBudget::modifyingTargets));
        final ResourceBudget cacheBytes = new ResourceBudget(plan.partitions(FeatureBudget::cacheBytes));
        final ResourceBudget cacheEntries = new ResourceBudget(plan.partitions(FeatureBudget::cacheEntries));
        final SharedTasks tasks = new SharedTasks(1, 1, 4);
        final Map<String, TaskOwner> taskOwners = new HashMap<>();
        int failedHookAt = -1, installs;
        boolean rejectTasks;
        final List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        final SharedHooks<Executable, FeatureInvocation> observations = new SharedHooks<>(Math.max(1, definition.budget().afterTargets()),
                Map.of(ID, (long) definition.budget().afterTargets(), "four_page_immersive", 1L),
                this::installObservation, errors::add);

        private AutoCloseable installObservation(Executable method, Consumer<FeatureInvocation> dispatch) {
            FeatureInterceptor observer = call -> {
                Object result = call.proceed();
                dispatch.accept(new FeatureInvocation() {
                    @Override public Object receiver() { return call.receiver(); }
                    @Override public Object argument(int index) { return call.argument(index); }
                    @Override public int argumentCount() { return call.argumentCount(); }
                    @Override public Object result() { return result; }
                    @Override public void argument(int index, Object value) { throw readOnly(); }
                    @Override public Object proceed() { throw readOnly(); }
                    @Override public Object proceedWith(Object receiver, Object[] args) { throw readOnly(); }
                    private UnsupportedOperationException readOnly() { return new UnsupportedOperationException("read-only observation"); }
                });
                return result;
            };
            if (method.getDeclaringClass() == View.class && method.getName().equals("setVisibility")) {
                try {
                    // Run the actual shared visibility adapter, including in archived-source comparisons.
                    var wrap = Class.forName("com.nice.mm.runtime.SharedHomeSurfaceTargets")
                            .getDeclaredMethod("visibilityChanges", FeatureInterceptor.class);
                    wrap.setAccessible(true);
                    observer = (FeatureInterceptor) wrap.invoke(null, observer);
                } catch (ClassNotFoundException | NoSuchMethodException previousRevision) {
                    // Older production revisions dispatched every successful setter.
                } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
            }
            return installPhysical(method, observer);
        }
        private AutoCloseable installPhysical(Executable method, FeatureInterceptor callback) {
            if (++installs == failedHookAt) throw new IllegalStateException("native install injection");
            if (Hooks.installed.putIfAbsent(method, callback) != null)
                throw new IllegalStateException("duplicate physical target");
            return () -> Hooks.installed.remove(method, callback);
        }

        @Override public void validateDefinition(FeatureDefinition d) { check(d.equals(definition), "real definition"); }
        @Override public TaskOwner tasks(String id, Consumer<Throwable> errors) {
            if (rejectTasks) throw new RejectedExecutionException("fixture worker saturation");
            TaskOwner owner = tasks.open(id, definition.budget().taskSlots(), errors);
            taskOwners.put(id, owner);
            return owner;
        }
        @Override public <K,V> BudgetCache<K,V> cache(String id) {
            return new BudgetCache<>(cacheBytes,cacheEntries,id,definition.budget().cacheEntries());
        }
        @Override public AutoCloseable own(String id, AutoCloseable resource) throws Exception {
            AutoCloseable general = handles.reserve(id, 1), dedicated;
            try { dedicated = owned.reserve(id, 1); }
            catch (RuntimeException failure) { general.close(); resource.close(); throw failure; }
            return new DeferredCleanup() {
                boolean complete;
                public synchronized void close() throws Exception {
                    if (complete) return;
                    resource.close();
                    if (resource instanceof DeferredCleanup deferred && !deferred.cleanupComplete()) return;
                    complete = true; dedicated.close(); general.close();
                }
                public synchronized boolean cleanupComplete() { return complete; }
            };
        }
        @Override public AutoCloseable after(Executable method, String id, Consumer<FeatureInvocation> callback) throws Exception {
            AutoCloseable permit = handles.reserve(id, 1);
            try {
                AutoCloseable subscription = observations.subscribe(method, id, callback);
                return () -> { subscription.close(); permit.close(); };
            } catch (Exception | Error failure) { permit.close(); throw failure; }
        }
        @Override public AutoCloseable observe(Executable method,String id,Consumer<Executable> callback) { throw new AssertionError("undeclared observer"); }
        @Override public AutoCloseable modify(Executable method,String id,FeatureInterceptor callback) throws Exception {
            if (++installs == failedHookAt) throw new IllegalStateException("native install injection");
            AutoCloseable general = handles.reserve(id,1), modification;
            try { modification = modifying.reserve(id,1); }
            catch (RuntimeException failure) { general.close(); throw failure; }
            if (Hooks.installed.putIfAbsent(method, callback) != null) {
                general.close(); modification.close(); throw new IllegalStateException("duplicate physical target");
            }
            return () -> { Hooks.installed.remove(method,callback); modification.close(); general.close(); };
        }
        void awaitTasks() {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (taskOwners.values().stream().anyMatch(owner -> owner.size() != 0) && System.nanoTime() < deadline) Thread.yield();
            check(taskOwners.values().stream().allMatch(owner -> owner.size() == 0), "bounded worker exit");
        }
        @Override public void close() { tasks.close(); }
    }

    static final class Case implements AutoCloseable {
        final Application app = new Application();
        final LauncherUI activity;
        final ViewGroup root;
        final Services resources = new Services();
        final ConfigSchema schema = FeatureDefinitions.schema(List.of(resources.definition));
        final Map<String,Object> configuration = new HashMap<>(schema.defaults());
        final FeatureRegistry registry = new FeatureRegistry(schema, resources, "com.tencent.mm", resources.errors::add);
        Case() { this(application -> null); }
        Case(Function<Application, Context> decorContext) {
            Hooks.installed.clear(); Hooks.calls.clear(); Handler.drain();
            activity = new LauncherUI(app, decorContext.apply(app));
            root = (ViewGroup) activity.getWindow().getDecorView();
            root.setBackground(new ColorDrawable(0xffededed));
            registry.register(resources.definition, context -> MonetFeature.install(context, app));
        }
        void enable() { configuration.put(MonetSettings.ENABLED.id(),true); registry.apply(configuration,3180); pump(); }
        void pump() {
            resources.awaitTasks(); Handler.drain(); ViewTreeObserver.drawAll();
            resources.awaitTasks(); Handler.drain(); ViewTreeObserver.drawAll();
        }
        void disable() {
            configuration.put(MonetSettings.ENABLED.id(),false);
            registry.apply(configuration,3180); Handler.drain(); registry.apply(configuration,3180); Handler.drain();
        }
        @Override public void close() {
            registry.close(); Handler.drain(); registry.close(); resources.close(); Handler.drain();
            check(Hooks.installed.isEmpty(),"all physical hooks released");
            check(resources.handles.used()==0 && resources.modifying.used()==0 && resources.owned.used()==0,"all resource reservations released");
            check(resources.cacheBytes.used()==0 && resources.cacheEntries.used()==0,"all weighted journal cache reservations released");
            check(app.lifecycles.isEmpty() && app.components.isEmpty(),"all platform registrations released");
            check(Handler.pending()==0,"no late frame work");
            LauncherUI.current=null;
        }
    }

    public static void main(String[] args) throws Throwable {
        if (Arrays.equals(args, new String[]{"--window-only"})) {
            MonetWindowChecks.run();
            return;
        }
        check(args.length == 0, "unsupported fixture arguments");
        diagnosticRecording();
        installationAndSetters();
        footerPanelLifecycle();
        handoverOrders();
        systemBarOwnership();
        configurationAndNight();
        systemPaletteRefresh();
        settingsReturnAndQueuePressure();
        windowConfigurationRecovery();
        searchEntryAndMultiWindowRecovery();
        missingSystemAndCustomIdle();
        paletteFailureDoesNotPoll();
        workerRefusalRecovery();
        contrastScopeGuards();
        restorationAndFailure();
        cleanupFailureIsolation();
        boundsAndRollback();
        unpairedScopeSafety();
        System.out.println("PASS real Monet owner/core: native-dispatch doubles, 31 modifiers/26 successful observers, state lists, embedded-content and module-root protection, "
                + "handoff both orders, bar icon masks/foreign writes/partial rollback, 24 enable cycles, config/night/palette, "
                + "custom/pre12 idle, late callbacks, weighted cache refusal/recovery, bounded traversal/queue, install/cleanup failures/reopen gate");
        MonetWindowChecks.run();
        MonetCoverageChecks.run();
        MonetStabilityChecks.main(new String[0]);
    }

    private static void diagnosticRecording() throws Exception {
        var directory = java.nio.file.Files.createTempDirectory("nice-monet-trace-fixture");
        var marker = directory.resolve("nice-monet-trace");
        var lines = android.util.Log.lines;
        lines.clear();
        try (Case c = new Case()) {
            c.app.fixtureFilesDir = directory.toFile();
            check(MonetTrace.open(c.app) == null, "diagnostics default off");
            java.nio.file.Files.createFile(marker);
            java.nio.file.Files.setLastModifiedTime(marker,
                    java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 60_000 * 31));
            check(MonetTrace.open(c.app) == null, "old capture markers expire");
            java.nio.file.Files.setLastModifiedTime(marker,
                    java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 60_000 * 20));
            check(MonetTrace.open(c.app) != null, "capture remains available after twenty minutes");
            java.nio.file.Files.setLastModifiedTime(marker,
                    java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()));
            c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            c.enable();
            check(lines.stream().anyMatch(line -> line.contains("pid=1234 event=begin")), "trace records process identity");
            c.app.resume(c.activity);
            var list = new ViewGroup(c.activity);
            list.setId(0x7f0a0f73);
            var row = new TextView(c.activity);
            row.setId(0x7f0a0f77);
            row.setBackground(new ColorDrawable(0xff07c160));
            list.addView(row);
            c.root.addView(list);
            c.pump();
            check(color(row) != 0xff07c160, "normal control receives theme with diagnostic enabled");
            row.setBackground(new ColorDrawable(0xff07c160));
            c.pump();
            c.app.stop(c.activity);
            c.pump();
            for (String event : List.of("begin", "registered", "enqueue", "admitted", "before_apply", "after_apply",
                    "background_write", "before_restore", "after_restore")) {
                check(lines.stream().anyMatch(line -> line.contains("event=" + event + " ") || line.endsWith("event=" + event)),
                        "diagnostic event observed: " + event);
            }
            var capped = MonetTrace.open(c.app);
            for (int i = 0; i < 10000; i++) capped.record(MonetTrace.NATIVE, "repeat", null, null, row, 0, 0);
            check(lines.stream().filter(line -> line.contains("event=repeat ")).count() == 1, "repeat samples coalesce");
            for (int i = 0; i < 5000; i++) capped.record(MonetTrace.NATIVE, "fixture", null, null, row, i, 0);
            capped.record(MonetTrace.NATIVE, "reserved", null, null, row, 123, 0);
            capped.record(MonetTrace.WINDOW, "configuration", c.activity, c.root, null, 1, 0);
            check(lines.stream().anyMatch(line -> line.contains("event=reserved ")), "same-stream event reserve survives flood");
            check(lines.stream().anyMatch(line -> line.contains("event=configuration ")), "window reserve survives flood");
            check(lines.stream().filter(line -> line.contains("event=fixture ")).count() == 4096, "capture budget bounds a stream");
            check(lines.stream().anyMatch(line -> line.endsWith("stream=3 event=limit source=fixture")), "capture reports truncation");
            var surfaceTrace = MonetTrace.open(c.app);
            for (int i = 0; i < 49; i++) surfaceTrace.record(MonetTrace.NATIVE, "surface-slot-fill-" + i, null, null, row, i, 0);
            surfaceTrace.record(MonetTrace.SURFACE, "surface_control", c.activity, c.root, row, 1, 0);
            check(lines.stream().anyMatch(line -> line.contains("stream=5 event=surface_control ")), "surface reserved slots survive event-slot exhaustion");
            for (int i = 0; i < 600; i++) surfaceTrace.record(MonetTrace.SURFACE, "surface_bounded", c.activity, c.root, row, i, 0);
            check(lines.stream().filter(line -> line.contains("stream=5 event=surface_bounded ")).count() == 512, "surface event has independent 512-sample cap");
            check(lines.stream().anyMatch(line -> line.endsWith("stream=5 event=limit source=surface_bounded")), "surface truncation explicit");
        } finally {
            java.nio.file.Files.deleteIfExists(marker);
            java.nio.file.Files.deleteIfExists(directory);
            lines.clear();
        }
        System.out.println("PASS Monet diagnostic opt-in, expiry, normal control, apply, native write, restore, reserved surface slots and independent caps");
    }

    private static void installationAndSetters() throws Throwable {
        try (Case c = new Case()) {
            TextView label = new TextView(c.activity); label.setTextColor(0xff000000);
            TextView button = new TextView(c.activity); button.setBackground(new ColorDrawable(0xff07c160));button.setTextColor(0xffffffff);
            ImageView image = new ImageView(c.activity); Drawable bitmap = new BitmapDrawable();image.setBackground(bitmap);
            ImageView tint = new ImageView(c.activity);tint.setImageTintList(ColorStateList.valueOf(0xff07c160));
            TextView protectedLabel = new TextView(c.activity); ProtectedRoot protectedRoot = new ProtectedRoot(c.activity);protectedRoot.addView(protectedLabel);
            c.root.addView(label);c.root.addView(button);c.root.addView(image);c.root.addView(tint);c.root.addView(protectedRoot);
            c.enable();
            check(c.registry.states().get(ID).equals("ENABLED"),"production installer enabled: "+c.resources.errors);
            check(Hooks.installed.size()==PHYSICAL_TARGETS,"exact physical target graph");
            check(color(c.root)!=0xffededed && text(label)!=0xff000000,"native background and label mapped");
            check(MonetPalette.contrast(text(button),color(button))>=4.5,"paired accent button readability");
            check(image.getBackground()==bitmap,"bitmap content preserved");
            check(tint.getImageTintList().getDefaultColor()!=0xff07c160,"existing image tint mapped");
            check(text(protectedLabel)==0xff000000,"protected owner subtree excluded");
            check(protectedLabel.tags()==0,"protected subtree never owned");
            var payment = new com.tencent.mm.plugin.wallet.WalletUI(c.app);
            payment.getWindow().getDecorView().setBackground(new ColorDrawable(0xffededed));
            TextView paymentLabel=new TextView(payment);((ViewGroup)payment.getWindow().getDecorView()).addView(paymentLabel);
            ImageView paymentPhoto = new ImageView(payment);
            Drawable content = new BitmapDrawable(); paymentPhoto.setImageDrawable(content);
            paymentPhoto.setImageTintList(ColorStateList.valueOf(0xff07c160));
            ((ViewGroup)payment.getWindow().getDecorView()).addView(paymentPhoto);
            c.app.resume(payment); c.pump();
            check(text(paymentLabel) != 0xff000000, "payment Activity chrome is themed without excluding the entire page");
            check(paymentPhoto.getDrawable() == content && paymentPhoto.getImageTintList().getDefaultColor() == 0xff07c160,
                    "payment content and its native tint remain unchanged");
            int before=Hooks.calls.getOrDefault(TEXT,0);
            label.setTextColor(0xff333333);
            check(Hooks.calls.get(TEXT)==before+1,"setter host exactly once");
            check(text(label)!=0xff333333,"late host setter recolored");
            label.failText=true;
            before=Hooks.calls.get(TEXT);
            try {label.setTextColor(0xff000000);throw new AssertionError("host exception swallowed");}
            catch(IllegalStateException expected) { }
            check(Hooks.calls.get(TEXT)==before+1,"throwing setter called once");label.failText=false;
            ColorStateList states=new ColorStateList(new int[][]{{-1},{}},new int[]{0x66000000,0xff000000});
            label.setTextColor(states);
            int[] mapped=label.getTextColors().colors();
            check(mapped.length==2 && (mapped[0]>>>24)==0x66 && (mapped[1]>>>24)==255,"all state alphas preserved");
            check(label.getTextColors().specs()==states.specs(),"state identities preserved");
            TextView inserted=new TextView(c.activity);inserted.setTextColor(0xff333333);c.root.addView(inserted);c.pump();
            check(text(inserted)!=0xff333333,"dynamic child hook dispatch applies theme");
            var stale=Hooks.installed.get(TEXT);
            c.disable();
            check(text(label)==0xff000000,"latest complete native state restored");
            check(color(c.root)==0xffededed && color(button)==0xff07c160,"original backgrounds restored");
            int[] nativeRuns={0};
            Hooks.invoke(stale,TEXT,label,new Object[]{0xff000000}, args2->{nativeRuns[0]++;return null;});
            check(nativeRuns[0]==1 && label.tags()==0,"late closed hook only invokes native");
        }
    }

    private static void footerPanelLifecycle() throws Throwable {
        try (Case c = new Case()) {
            c.enable();
            c.app.resume(c.activity);
            var host = new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);
            c.root.addView(host);
            android.view.View footer = host.button;
            int[][] branches = {{0,0}, {1,0}, {0,1}, {1,1}};
            for (int[] branch : branches) {
                nt5.p4 panel = new nt5.p4(c.activity, branch[0] != 0, branch[1] != 0);
                panel.setBounds(new android.graphics.Rect(0, 0, 240, 48));
                int before = panel.boundsRebuilds;
                android.graphics.drawable.Drawable background = panel;
                boolean layered = branch[0] == 0 && branch[1] == 0;
                if (layered) background = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                        panel, new nt5.j0(c.activity)});
                footer.setBackground(background);
                c.pump();
                check(panel.boundsRebuilds > before,
                        "bounds rendering reruns for nt5.p4 branch " + branch[0] + "/" + branch[1]);
                if (branch[1] == 1 && branch[0] == 1)
                    check(panel.p != 0xffe5e5e5, "round branch maps active p fill");
                else if (branch[1] == 1)
                    check(panel.o != 0xffffffff, "round branch maps active o fill");
                else if (branch[0] == 1)
                    check(panel.f != 0xffe5e5e5, "flat branch maps active f fill");
                else
                    check(panel.d != 0xffe5e5e5 || panel.e != 0xfff2f2f2,
                            "gradient branch maps active d/e fills including LayerDrawable path");
                check(panel.q == 0x05000000, "native shadow field remains unchanged");
                c.disable();
                check(panel.d == 0xffe5e5e5 && panel.e == 0xfff2f2f2 && panel.f == 0xffe5e5e5
                                && panel.o == (branch[1] == 1 ? 0xffe5e5e5 : 0xffffffff)
                                && panel.p == (branch[1] == 1 ? 0xffe5e5e5 : 0xffffffff),
                        "branch fields restore on close " + branch[0] + "/" + branch[1]);
                c.enable();
            }
            nt5.p4 panel = new nt5.p4(c.activity, true, false);
            footer.setBackground(panel);
            c.pump();
            int hostColor = 0xff345678;
            var activeFill = nt5.p4.class.getDeclaredField("f");
            activeFill.setAccessible(true);
            activeFill.setInt(panel, hostColor);
            c.disable();
            check(activeFill.getInt(panel) == hostColor,
                    "compare-restore preserves later reflective writes to final host fields");
        }
        try (Case c = new Case()) {
            c.enable();
            c.app.resume(c.activity);
            var host = new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);
            c.root.addView(host);
            var panel = new nt5.p4(c.activity, true, false);
            panel.setBounds(new android.graphics.Rect(0, 0, 240, 48));
            host.button.setBackground(panel);
            c.pump();
            var fill = nt5.p4.class.getDeclaredField("f");
            fill.setAccessible(true);
            int themed = fill.getInt(panel);
            check(themed != 0xffe5e5e5, "failure case starts with Monet-owned final fill");
            c.disable();
            check(fill.getInt(panel) == 0xffe5e5e5, "successful close restores final host fill");
        }
        try (Case c = new Case()) {
            c.enable();
            c.app.resume(c.activity);
            var host = new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);
            c.root.addView(host);
            var panel = new nt5.p4(c.activity, true, false);
            panel.setBounds(new android.graphics.Rect(0, 0, 240, 48));
            host.button.setBackground(panel);
            c.pump();
            var fill = nt5.p4.class.getDeclaredField("f");
            fill.setAccessible(true);
            int themed = fill.getInt(panel);
            check(themed != 0xffe5e5e5, "failure case starts with Monet-owned final fill");
            panel.fixtureFailBounds = true;
            c.disable();
            check(fill.getInt(panel) == 0xffe5e5e5,
                    "failed restore leaves native fill but retains its failed snapshot");
            panel.fixtureFailBounds = false;
            // Re-enable is a real setting lifecycle event. It must retry renderer ownership safely.
            c.enable();
            c.pump();
            check(fill.getInt(panel) != 0xffe5e5e5, "real lifecycle retry re-applies mapped final fill");
            c.disable();
            check(fill.getInt(panel) == 0xffe5e5e5, "retry generation closes with native final fill");
        }
    }
    private static void handoverOrders() throws Throwable {
        for (boolean immersiveFirst : List.of(false,true)) try (Case c=new Case()) {
            View surface=new View(c.activity);surface.setBackground(new ColorDrawable(0xffffffff));c.root.addView(surface);
            var nativeStatus=new com.tencent.mm.ui.statusbar.DrawStatusBarFrameLayout(c.activity);c.root.addView(nativeStatus);
            if(immersiveFirst)MonetSurfaceHandoff.suspendBackground(surface);
            c.enable();
            if(immersiveFirst)check(color(surface)==0xffffffff,"existing immersive suspension respected");
            else {
                check(color(surface)!=0xffffffff,"monet first owns background");
                MonetSurfaceHandoff.suspendBackground(surface);
                check(color(surface)==0xffffffff,"handoff releases native before snapshot");
            }
            Drawable media=new BitmapDrawable();surface.setBackground(media);
            c.app.resume(c.activity);c.pump();check(surface.getBackground()==media,"suspended image stays intact");
            surface.setBackground(new ColorDrawable(0xffffffff));MonetSurfaceHandoff.resumeBackground(surface);c.pump();
            check(color(surface)!=0xffffffff,"resume re-applies own semantic background");
            int originalStatus=0xffededed;
            if(!immersiveFirst) check(nativeStatus.backgroundColor()!=0xffededed,"Monet applies native drawn status fill");
            MonetSurfaceHandoff.suspendBars(c.activity);
            check(nativeStatus.backgroundColor()==0xffededed,"immersive handoff compare-restores native drawn status fill");
            check(c.activity.getWindow().getStatusBarColor()==originalStatus,"system bar handoff restores native before snapshot");
            c.activity.getWindow().setStatusBarColor(0);c.app.resume(c.activity);c.pump();
            check(c.activity.getWindow().getStatusBarColor()==0,"immersive transparent bar preserved");
            c.activity.getWindow().setStatusBarColor(originalStatus);MonetSurfaceHandoff.resumeBars(c.activity);c.pump();
            check(c.activity.getWindow().getStatusBarColor()!=originalStatus,"bar resumed independent owner");
            if(!immersiveFirst) check(nativeStatus.backgroundColor()!=0xffededed,"native drawn status fill resumes after immersive owner");
            c.disable();check(color(surface)==0xffffffff,"close restores after handoff");
        }
    }

    private static void systemBarOwnership() throws Throwable {
        int mask=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        for(boolean night:List.of(false,true))try(Case c=new Case()) {
            int original=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|0x400;
            c.root.setSystemUiVisibility(original);
            c.configuration.put(MonetSettings.MODE.id(),night?MonetSettings.DARK:MonetSettings.LIGHT);c.enable();
            check((c.root.getSystemUiVisibility()&mask)==(night?0:mask),"opaque bars choose readable icon flags");
            check((c.root.getSystemUiVisibility()&0x400)!=0,"bar update preserves unrelated host flags");
            c.root.setSystemUiVisibility(c.root.getSystemUiVisibility()|0x100);
            c.disable();
            check((c.root.getSystemUiVisibility()&mask)==(original&mask),"close restores captured native icon policy");
            check((c.root.getSystemUiVisibility()&0x500)==0x500,"close preserves later unrelated flags");
        }
        try(Case c=new Case()) {
            c.enable();
            int foreign=c.root.getSystemUiVisibility()^View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            c.root.setSystemUiVisibility(foreign);
            c.activity.getWindow().setStatusBarColor(0xff123456);
            c.activity.getWindow().setNavigationBarColor(0xff654321);
            c.disable();
            check(c.root.getSystemUiVisibility()==foreign,"close never overwrites later host icon policy");
            check(c.activity.getWindow().getStatusBarColor()==0xff123456 &&
                    c.activity.getWindow().getNavigationBarColor()==0xff654321,"close never overwrites later host bar colors");
        }
        try(Case c=new Case()) {
            c.enable();c.activity.getWindow().failStatus=true;
            c.configuration.put(MonetSettings.ENABLED.id(),false);c.registry.apply(c.configuration,3180);Handler.drain();
            boolean isolated=c.activity.getWindow().getNavigationBarColor()==0xffededed
                    && (c.root.getSystemUiVisibility()&mask)==0;
            check(c.resources.owned.used()!=0,"failed status restore retains owner reservation");
            c.activity.getWindow().failStatus=false;c.disable();
            check(isolated,"failed status restore must not block navigation/icon policy restoration");
        }
        try(Case c=new Case()) {
            c.activity.getWindow().failNavigation=true;c.enable();
            boolean partial=c.activity.getWindow().getStatusBarColor()!=0xffededed;
            c.activity.getWindow().failNavigation=false;c.disable();
            check(partial,"navigation failure fixture occurs after status mutation");
            check(c.activity.getWindow().getStatusBarColor()==0xffededed,"partially applied bar writes retain captured rollback baseline");
        }
        try(Case c=new Case()) {
            int original=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|0x400;c.root.setSystemUiVisibility(original);
            c.activity.getWindow().setStatusBarColor(0);c.activity.getWindow().setNavigationBarColor(0);
            c.enable();
            check(c.root.getSystemUiVisibility()==original,"transparent bars preserve real-content icon policy");
            MonetSurfaceHandoff.suspendBars(c.activity);
            check(c.root.getSystemUiVisibility()==original,"suspension restores raw icon snapshot");
        }
    }

    private static void configurationAndNight() throws Throwable {
        try(Case c=new Case()) {
            TextView label=new TextView(c.activity);c.root.addView(label);
            c.configuration.put(MonetSettings.SOURCE.id(),MonetSettings.CUSTOM);
            c.configuration.put(MonetSettings.SEED.id(),"#6750A4");c.enable();
            int first=color(c.root);
            int installs = c.resources.installs;
            c.configuration.put(MonetSettings.SEED.id(), "#008877");
            c.registry.apply(c.configuration, 3180);
            MonetServices.configurePalette(c.app, c.configuration);
            check(color(c.root) == first && c.resources.installs == installs,
                    "palette edit must preserve the applied color and installed hook graph until draw");
            c.pump();
            check(color(c.root) != first, "live configuration changes palette");
            c.app.getResources().getConfiguration().uiMode=Configuration.UI_MODE_NIGHT_YES;
            c.app.configure();c.app.resume(c.activity);c.pump();
            check(MonetPalette.contrast(text(label),color(c.root))>=4.5,"night label contrast");
            check(color(c.root)==MonetPalette.custom(MonetPalette.parseSeed("#008877"),true).color(MonetPalette.Role.BACKGROUND),"AUTO follows host configuration: actual=" + Integer.toHexString(color(c.root)) + ", expected=" + Integer.toHexString(MonetPalette.custom(MonetPalette.parseSeed("#008877"),true).color(MonetPalette.Role.BACKGROUND)));
            c.configuration.put(MonetSettings.MODE.id(),MonetSettings.LIGHT);c.registry.apply(c.configuration,3180);
            MonetServices.configurePalette(c.app, c.configuration); c.pump();
            check(color(c.root)==MonetPalette.custom(MonetPalette.parseSeed("#008877"),false).color(MonetPalette.Role.BACKGROUND),"forced light mode");
            for(int cycle=0;cycle<24;cycle++){c.disable();check(label.tags()==0,"repeat close tag cleared");c.enable();}
            check(Hooks.installed.size()==PHYSICAL_TARGETS,"repeat install no graph growth");
        }
    }

    private static void settingsReturnAndQueuePressure() throws Throwable {
        try (Case c = new Case()) {
            c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            var settings = new com.tencent.mm.ui.MMActivity(c.app);
            var settingsRoot = (ViewGroup) settings.getWindow().getDecorView();
            settingsRoot.setBackground(new ColorDrawable(0xffededed));
            c.enable();
            c.app.resume(settings);
            c.pump();
            c.app.stop(settings);
            new com.tencent.mm.ui.ha().p0(0xffededed);
            c.configuration.put(MonetSettings.SEED.id(), "#008877");
            c.registry.apply(c.configuration, 3180);
            MonetServices.configurePalette(c.app, c.configuration);
            c.app.resume(settings);
            Handler.drain();
            ViewTreeObserver.drawAll();
            check(color(settingsRoot) == MonetPalette.custom(0xff008877, false).color(MonetPalette.Role.BACKGROUND),
                    "settings uses the latest palette on its first returning draw");
            var pending = new ArrayList<View>();
            for (int i = 0; i < 32; i++) {
                View child = new View(c.activity);
                child.setBackground(new ColorDrawable(0xffffffff));
                c.root.addView(child);
                pending.add(child);
            }
            View last = new View(settings);
            last.setBackground(new ColorDrawable(0xffffffff));
            settingsRoot.addView(last);
            check(pendingRootCount(c.root) <= 32, "global pending-root limit is preserved");
            ViewTreeObserver.drawAll();
            check(color(last) != 0xffffffff && pending.stream().noneMatch(view -> color(view) == 0xffffffff),
                    "queue pressure retains work for both windows");
            check(c.resources.errors.isEmpty(), "settings return and full queue produce no errors: " + c.resources.errors);
        }
        System.out.println("PASS live settings return, stopped-window callback and cross-window queue compaction");
    }

    private static void searchEntryAndMultiWindowRecovery() throws Throwable {
        try (Case c = new Case()) {
            c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            c.enable();
            c.app.resume(c.activity); c.pump();
            var searchChat = new com.tencent.mm.ui.chatting.ChattingUI(c.app);
            var chatRoot = (ViewGroup) searchChat.getWindow().getDecorView();
            var container = new ViewGroup(searchChat);
            container.setId(0x7f0a49c5);
            chatRoot.addView(container);
            c.app.start(searchChat);
            c.app.resume(searchChat); c.pump();
            var list = new com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView(searchChat);
            list.setId(0x7f0a0f73);
            list.setBackground(new ColorDrawable(0xffededed));
            var outgoing = new TextView(searchChat);
            outgoing.setBackground(new ColorDrawable(0xff07c160));
            outgoing.setTextColor(0xffffffff);
            list.addView(outgoing);
            container.addView(list);
            var observer = chatRoot.getViewTreeObserver();
            ViewTreeObserver.OnDrawListener nativeCommit = () -> outgoing.fixtureReplaceBackground(new ColorDrawable(0xff07c160));
            observer.addOnDrawListener(nativeCommit);
            ViewTreeObserver.drawAll();
            observer.removeOnDrawListener(nativeCommit);
            check(color(outgoing) != 0xff07c160 && text(outgoing) != 0xffffffff,
                    "FTS-selected ChattingUI gets themed on its first attached layout");
            searchChat.nativeConfiguration = () -> outgoing.fixtureReplaceBackground(new ColorDrawable(0xff07c160));
            c.app.activityConfiguration(searchChat);
            c.pump();
            check(color(outgoing) != 0xff07c160 && text(outgoing) != 0xffffffff,
                    "Activity-owned resize rebinds the search-entered chat and visible bubble");
            check(color(list) != 0xffededed, "chat list surface remains themed after Activity-owned resize");
            c.disable();
            check(color(outgoing) == 0xff07c160 && text(outgoing) == 0xffffffff,
                    "search-entry bubble native state restores on feature close");
        }
        try (Case c = new Case()) {
            c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            c.enable();
            var profile = new com.tencent.mm.plugin.profile.ui.ContactInfoUI(c.app);
            var profileRoot = (ViewGroup) profile.getWindow().getDecorView();
            View surface = new View(profile);
            surface.setBackground(new ColorDrawable(0xffededed));
            profileRoot.addView(surface);
            c.app.resume(profile); c.pump();
            int expected = color(surface);
            profile.nativeConfiguration = () -> surface.fixtureReplaceBackground(new ColorDrawable(0xffededed));
            c.app.activityConfiguration(profile); c.pump();
            check(color(surface) == expected && color(surface) != 0xffededed,
                    "ContactInfoUI-style profile surface restores after floated-window return");
        }
        System.out.println("PASS search-entered ChattingUI, chat bubble and profile multi-window recovery");
    }
    private static void windowConfigurationRecovery() throws Throwable {
        try (Case c = new Case()) {
            c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            var profile = new com.tencent.mm.ui.MMActivity(c.app);
            ViewGroup profileRoot = (ViewGroup) profile.getWindow().getDecorView();
            profileRoot.setBackground(new ColorDrawable(0xffededed));
            c.enable(); c.app.resume(profile); c.pump();
            int expected = color(profileRoot);
            check(expected != 0xffededed && color(profileRoot) == expected, "windows start themed");
            for (int resize = 0; resize < 2; resize++) {
                c.app.configure(); // unchanged palette/night and no start/resume;
                // Native resource rebinding can replace drawable state without an observed setter.
                c.root.fixtureReplaceBackground(new ColorDrawable(0xffededed));
                profileRoot.fixtureReplaceBackground(new ColorDrawable(0xffededed));
                ViewTreeObserver.drawAll();
                check(color(c.root) == expected && color(profileRoot) == expected,
                        "same-palette window resize repaints active roots on next draw");
                check(ViewTreeObserver.pending() == 0 && pendingRootCount(c.root) == 0,
                        "window configuration repaint does not poll");
            }
            c.app.stop(profile); c.pump();
            c.app.configure(); c.pump();
            check(color(profileRoot) == 0xffededed && profileRoot.fixtureLayoutWatches() == 0,
                    "application configuration does not revive a stopped window or retain its size listener");
            c.activity.nativeWindowChange = () -> c.root.fixtureReplaceBackground(new ColorDrawable(0xffededed));
            c.app.start(c.activity);
            c.app.resume(c.activity); c.pump();
            c.app.activityMultiWindow(c.activity, true); c.pump();
            check(color(c.root) == expected, "entering freeform repaints after the native window callback");
            int resumes = c.app.resumeCount;
            c.app.activityMultiWindow(c.activity, false); c.pump();
            check(color(c.root) == expected && c.app.resumeCount == resumes,
                    "returning to fullscreen repaints without another resume");
            check(color(profileRoot) == 0xffededed && profileRoot.fixtureLayoutWatches() == 0,
                    "window transition never revives a different stopped page");
            c.app.resume(profile); c.pump();
            check(color(profileRoot) == expected && profileRoot.fixtureLayoutWatches() == 1,
                    "returning window is themed and watches decor bounds exactly once");
            // Activity-only override bounds: no application configuration dispatch or resume.
            for (int width : new int[]{540, 1080}) {
                profileRoot.fixtureReplaceBackground(new ColorDrawable(0xffededed));
                profileRoot.fixtureResize(width, 1920, 1620 - width, 1920);
                ViewTreeObserver.drawAll();
                check(color(profileRoot) == expected, "decor-only bounds change repaints the affected window");
                check(ViewTreeObserver.pending() == 0, "no polling after independent window resize");
            }
            profileRoot.fixtureResize(1080, 1920, 1080, 1920);
            check(ViewTreeObserver.pending() == 0, "unchanged decor bounds do not enqueue work");
            check(c.resources.taskOwners.size() == 1, "configuration refreshes resources through the single owned worker");
            c.disable();
            check(c.root.fixtureLayoutWatches() == 0 && profileRoot.fixtureLayoutWatches() == 0,
                    "disable removes decor resize listeners");
        }
        System.out.println("PASS same-palette multi-window configuration, late native rewrite, bounded refresh and stopped-window exclusion");
    }
    private static void systemColors(Application application, int seed) {
        for (boolean night : List.of(false,true)) {
            var palette = MonetPalette.custom(seed,night);
            for (var role : MonetPalette.Role.values()) {
                String name = MonetPalette.systemColorName(role,night);
                if (name != null) application.getResources().color(name,palette.color(role));
            }
        }
    }

    private static void systemPaletteRefresh() throws Throwable {
        try(Case c=new Case()) {
            systemColors(c.app,0xff6750a4);
            c.enable();
            int old=color(c.root);
            systemColors(c.app,0xff008877);
            c.app.configure();c.resources.awaitTasks();
            check(color(c.root)==old,"palette worker never mutates UI");
            check(Handler.pending()>0,"changed system palette queues UI refresh");
            c.pump();check(color(c.root)!=old,"system colour changes reach existing native surfaces");
            c.app.configure();c.pump();
            check(Handler.pending()==0,"unchanged system palette creates no repeated polling");
        }
    }

    private static void missingSystemAndCustomIdle() throws Throwable {
        try(Case c=new Case()) {
            c.app.getResources().color("system_accent1_600",0xff880000);
            c.configuration.put(MonetSettings.SEED.id(),"#008877");c.enable();
            check(color(c.root)==MonetPalette.custom(0xff008877,false).color(MonetPalette.Role.BACKGROUND),
                    "incomplete system palette uses selected fallback seed just like preview");
        }
        for(boolean oldSdk:List.of(false,true)) {
            Build.VERSION.SDK_INT=oldSdk?30:31;
            try(Case c=new Case()) {
                c.configuration.put(MonetSettings.SOURCE.id(),oldSdk?MonetSettings.SYSTEM:MonetSettings.CUSTOM);
                c.enable();c.app.resume(c.activity);c.pump();
                check(c.resources.taskOwners.isEmpty(),"custom/pre12 palettes create no unnecessary resume worker tasks");
            } finally {Build.VERSION.SDK_INT=31;}
        }
    }

    private static void paletteFailureDoesNotPoll() throws Throwable {
        try(Case c=new Case()) {
            TextView faulty=new TextView(c.activity);c.root.addView(faulty);
            View healthy=new View(c.activity);healthy.setBackground(new ColorDrawable(0xffffffff));c.root.addView(healthy);
            systemColors(c.app,0xff6750a4);c.enable();int old=color(healthy);faulty.failText=true;
            systemColors(c.app,0xff008877);c.app.configure();c.pump();
            check(Handler.pending()==0,"palette setter failure causes no idle retry loop");
            check(color(healthy)!=old,"failed sibling palette refresh does not block independent surface");
            check(c.resources.errors.stream().anyMatch(IllegalStateException.class::isInstance),"setter failure reported");
            faulty.failText=false;c.app.resume(c.activity);c.pump();
            check(MonetPalette.contrast(text(faulty),color(c.root))>=4.5,"next control event recovers failed palette view");
        }
    }

    private static void workerRefusalRecovery() throws Throwable {
        try(Case c=new Case()) {
            systemColors(c.app,0xff6750a4);c.enable();int before=color(c.root);
            systemColors(c.app,0xff008877);c.resources.rejectTasks=true;c.app.configure();c.pump();
            check(color(c.root)==before,"worker refusal preserves existing valid theme");
            check(c.resources.errors.stream().anyMatch(RejectedExecutionException.class::isInstance),"worker refusal reported");
            c.resources.rejectTasks=false;c.app.configure();c.pump();
            check(color(c.root)!=before,"pending flag released after worker refusal permits recovery");
        }
    }

    private static void contrastScopeGuards() throws Throwable {
        try(Case c=new Case()) {
            TextView caption=new TextView(c.activity);caption.setBackground(new BitmapDrawable());caption.setTextColor(0xffffffff);c.root.addView(caption);
            TextView semantic=new TextView(c.activity);semantic.setBackground(new ColorDrawable(0xffb00020));semantic.setTextColor(0xffffffff);c.root.addView(semantic);
            c.configuration.put(MonetSettings.MODE.id(),MonetSettings.LIGHT);c.enable();
            check(text(caption)==0xffffffff,"photo overlay text preserved without known contrast target");
            check(MonetPalette.contrast(text(semantic),color(semantic))>=4.5,"preserved semantic background keeps readable text");
            c.disable();
            c.configuration.put(MonetSettings.SURFACES.id(),false);
            c.configuration.put(MonetSettings.MODE.id(),MonetSettings.DARK);
            c.enable();
            check(MonetPalette.contrast(text(semantic),color(semantic))>=4.5,"mixed surface scope keeps semantic label readable");
        }
    }

    private static void unpairedScopeSafety() throws Throwable {
        try(Case c=new Case()) {
            c.root.setBackground(new ColorDrawable(0xff191919));
            TextView label=new TextView(c.activity);label.setTextColor(0xffffffff);c.root.addView(label);
            c.configuration.put(MonetSettings.MODE.id(),MonetSettings.LIGHT);
            c.configuration.put(MonetSettings.TEXT.id(),false);c.enable();
            check(MonetPalette.contrast(text(label),color(c.root))>=4.5,
                    "text-disabled forced-light scope must preserve foreground/background readability");
        }
        try(Case c=new Case()) {
            TextView tinted=new TextView(c.activity);tinted.setBackground(new ColorDrawable(0xffffffff));
            tinted.setBackgroundTintList(ColorStateList.valueOf(0xff000000));tinted.setTextColor(0xffffffff);c.root.addView(tinted);
            TextView unknown=new TextView(c.activity);unknown.setBackground(new ColorDrawable(0xffffffff));
            unknown.setBackgroundTintList(ColorStateList.valueOf(0xff000000));unknown.setBackgroundTintMode(android.graphics.PorterDuff.Mode.MULTIPLY);
            unknown.setTextColor(0xffffffff);c.root.addView(unknown);
            c.enable();
            check(MonetPalette.contrast(text(tinted), tinted.getBackgroundTintList().getDefaultColor())>=4.5,
                    "known tint surface is paired with readable text");
            check(text(unknown)==0xffffffff && unknown.getBackgroundTintList().getDefaultColor()==0xff000000,
                    "unknown blend overlay preserves its native tint and foreground together");
        }
    }

    private static void restorationAndFailure() throws Throwable {
        try(Case c=new Case()) {
            TextView label=new TextView(c.activity);c.root.addView(label);c.enable();
            label.setTextColor(0xffdb3028); // Foreign semantic colour replaces our text journal.
            Drawable image=new NinePatchDrawable();label.setBackground(image);
            c.disable();check(text(label)==0xffdb3028 && label.getBackground()==image,"restore never overwrites later foreign write");
            c.enable();
            View surface=new View(c.activity);surface.setBackground(new ColorDrawable(0xffffffff));c.root.addView(surface);c.pump();
            ((ColorDrawable) surface.getBackground()).fixtureFailInvalidation=true;
            c.configuration.put(MonetSettings.ENABLED.id(),false);c.registry.apply(c.configuration,3180);Handler.drain();
            check(c.resources.owned.used()!=0,"failed UI cleanup retains reservation");
            int installs=c.resources.installs;
            c.configuration.put(MonetSettings.ENABLED.id(),true);c.registry.apply(c.configuration,3180);Handler.drain();
            check(c.resources.installs==installs && Hooks.installed.isEmpty(),"pending old UI cleanup blocks a new generation");
            ((ColorDrawable) surface.getBackground()).fixtureFailInvalidation=false;c.configuration.put(MonetSettings.ENABLED.id(),false);
            c.registry.apply(c.configuration,3180);Handler.drain();c.registry.apply(c.configuration,3180);Handler.drain();
            check(color(surface)==0xffffffff,"cleanup retry restores source");
            check(c.resources.owned.used()==0,"cleanup retry releases reservation");
        }
    }

    private static void cleanupFailureIsolation() throws Throwable {
        try(Case c=new Case()) {
            TextView faulty=new TextView(c.activity);c.root.addView(faulty);
            View independent=new View(c.activity);independent.setBackground(new ColorDrawable(0xffffffff));c.root.addView(independent);
            c.enable();faulty.failText=true;
            c.configuration.put(MonetSettings.ENABLED.id(),false);c.registry.apply(c.configuration,3180);Handler.drain();
            boolean isolated=color(independent)==0xffffffff;
            faulty.failText=false;c.disable();
            check(isolated,"one failed view restore must not block restoring independent views");
        }
    }

    private static int pendingRootCount(View view) throws ReflectiveOperationException {
        Object state=view.getTag(0x7e0f4e41);
        var ownerField=state.getClass().getDeclaredField("owner");ownerField.setAccessible(true);
        Object owner=((java.lang.ref.WeakReference<?>)ownerField.get(state)).get();
        var rootsField=MonetServices.class.getDeclaredField("roots");rootsField.setAccessible(true);
        return ((java.util.Collection<?>)rootsField.get(owner)).size();
    }

    private static void boundsAndRollback() throws Throwable {
        for(int hook=1;hook<=PHYSICAL_TARGETS;hook++)try(Case c=new Case()) {
            c.resources.failedHookAt=hook;c.enable();
            check(c.registry.states().get(ID).equals("FAILED"),"injected hook install failure visible");
            check(Hooks.installed.isEmpty() && c.resources.handles.used()==0,"partial native install fully rolled back");
        }
        try(Case c=new Case()) {
            AutoCloseable held=c.resources.cacheBytes.reserve(ID,c.resources.definition.budget().cacheBytes());
            try {
                c.enable();
                check(color(c.root)==0xffededed,"weighted journal refusal changes no unowned surface");
                check(c.resources.cacheEntries.used()==0,"byte refusal rolls back cache entry reservation");
                check(!c.resources.errors.isEmpty(),"weighted journal refusal visible");
            } finally {held.close();}
            c.app.resume(c.activity);c.pump();
            check(color(c.root)!=0xffededed,"journal resumes safely after budget becomes available");
        }
        try(Case c=new Case()) {
            c.enable();
            for(int i=0;i<48;i++) {
                View child=new View(c.activity);child.setBackground(new ColorDrawable(0xffffffff));c.root.addView(child);
            }
            check(Handler.pending()==0 && ViewTreeObserver.pending()==1,"48 additions share one pre-draw with no delayed traversal");
            ViewTreeObserver.drawAll();
            long modified=0;
            for(int i=0;i<48;i++)if(color(c.root.getChildAt(i))!=0xffffffff)modified++;
            check(modified==48,"the full 48-item supported batch is themed in one frame");
            check(Handler.pending()==0,"the covered batch does not queue needless continuation frames");
            check(c.resources.errors.isEmpty(),"a full supported batch is not reported as overload");
        }
        try(Case c=new Case()) {
            c.enable();
            var grandchildren=new ArrayList<View>();
            for(int i=0;i<64;i++) {
                ViewGroup child=new ViewGroup(c.activity);
                View descendant=new View(c.activity);descendant.setBackground(new ColorDrawable(0xffffffff));
                child.addView(descendant);grandchildren.add(descendant);c.root.addView(child);
                check(pendingRootCount(c.root)<=32,"subtree burst never enlarges the fixed 32 pending-root queue");
            }
            check(Handler.pending()==0 && ViewTreeObserver.pending()==1,"subtree burst coalesces into one pre-draw");
            ViewTreeObserver.drawAll();
            long modified=grandchildren.stream().filter(view->color(view)!=0xffffffff).count();
            check(modified==64,"a legal same-window burst is covered by one merged decor traversal instead of dropping later rows");
            check(c.resources.errors.isEmpty(),"merging a legal subtree burst is not a capacity failure");
            check(Handler.pending()==0,"a completed merged traversal leaves no idle work");
        }
        try(Case c=new Case()) {
            for(int i=0;i<2200;i++){View view=new View(c.activity);view.setBackground(new ColorDrawable(0xffffffff));c.root.addView(view);}
            c.enable();
            long owned=0;
            for(int i=0;i<c.root.getChildCount();i++)if(c.root.getChildAt(i).tags()>0)owned++;
            check(owned==0,"oversized batch must not partially recolor the viewport");
            check(!c.resources.errors.isEmpty(),"capacity refusal reported");
            c.disable();
            for(int i=0;i<c.root.getChildCount();i++)check(color(c.root.getChildAt(i))==0xffffffff,"bounded cleanup restores every owned native background");
        }
    }
}
