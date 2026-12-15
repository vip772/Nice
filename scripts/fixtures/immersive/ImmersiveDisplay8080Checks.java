package com.nice.mm.runtime;

import static com.nice.mm.runtime.ImmersiveRuntimeRegressionChecks.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

import android.os.Handler;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.features.home.HomeExtensionFeature;
import com.nice.mm.runtime.features.homecapsule.HomeCapsuleFeature;
import com.nice.mm.runtime.host.sidepanel.HomeSidePanelDrawer;
import com.tencent.mm.ui.conversation.ConversationListView;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Only display peers on the current profile. Full multi-owner tests remain separate. */
public final class ImmersiveDisplay8080Checks {
    private static final String ID = "four_page_immersive";

    private static void admission() throws Exception {
        for (var environment : List.of(
                new FeatureEnvironment(HostProfile.UNKNOWN, SideOwnerChecks.ENV.capabilities()),
                new FeatureEnvironment(HostProfile.V8080_3220, Set.of(HostCapability.DEX)),
                new FeatureEnvironment(HostProfile.V8080_3220, Set.of(HostCapability.FOUR_PAGE_IMMERSIVE)))) {
            try (var session = new SideOwnerChecks.Session(ID)) {
                session.values.put("four_page_immersive.enable", true);
                session.registry.apply(session.values, environment);
                check(session.owner == null && nativeHooks.isEmpty() && session.app.callbacks() == 0,
                        "Unknown profile or missing contract rejected before installation");
                session.enable(true);
                var previous = session.context;
                session.registry.apply(session.values, environment);
                Handler.drain();
                check(!previous.isActive() && nativeHooks.isEmpty(), "Lost capability retires the old renderer");
                session.enable(true);
                check(session.context != previous && !previous.isActive(), "Fresh renderer after capability recovery");
            }
        }
        System.out.println("PASS 8080 immersive: missing DEX/display, unknown, invalidation and independent recovery");
    }

    private static void setPeers(SideOwnerChecks.Session s, boolean enabled) {
        s.values.put(MessageDetailsSettings.ENABLED.id(), enabled);
        s.values.put(HomeSidePanelSettings.ENABLE.id(), enabled);
        s.values.put(HomeExtensionSettings.ENABLED.id(), enabled);
        s.values.put(HomeCapsuleSettings.ENABLED.id(), enabled);
        s.registry.apply(s.values, SideOwnerChecks.ENV);
        Handler.drain();
    }

    @SuppressWarnings("unchecked")
    private static void displayPeers() throws Exception {
        Method bind = ip5.o.class.getDeclaredMethod("h", qw5.s0.class, qw5.c.class,
                int.class, int.class, boolean.class, List.class);
        Method getView = cp5.a1.class.getDeclaredMethod("getView", int.class, View.class, ViewGroup.class);
        Method dispatch = ViewGroup.class.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
        Method visibility = View.class.getDeclaredMethod("setVisibility", int.class);
        check(SideOwnerChecks.ENV.supports(HostCapability.HOME_SIDE_PANEL), "Published side contract required");
        for (boolean first : List.of(true, false)) for (boolean closeFirst : List.of(true, false))
            for (int cycle = 0; cycle < 20; cycle++) try (var s = new SideOwnerChecks.Session(ID)) {
                ImmersiveBackgroundResumeChecks.associated(s);
                for (var def : FeatureDefinitions.all()) {
                    if (def.id().equals(HomeExtensionSettings.ID))
                        s.registry.register(def, c -> HomeExtensionFeature.install(c, s.app));
                    if (def.id().equals(HomeCapsuleSettings.ID))
                        s.registry.register(def, c -> HomeCapsuleFeature.install(c, s.app));
                }
                s.values.put("four_page_immersive.wechat", image(71));
                s.values.put(HomeExtensionSettings.CALENDAR.id(), false);
                s.values.put(HomeExtensionSettings.RECENT.id(), false);
                s.values.put(HomeExtensionSettings.PHOTO.id(), true);
                if (first) setPeers(s, true);
                s.enable(true);
                awaitWorker(s.owner);
                Object renderer = runtime(s);
                var page = new ImmersiveBackgroundResumeChecks.Page(s.app);
                var list = (com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView) page.lists.get(0);
                ImmersiveBackgroundResumeChecks.onMain(renderer, "rememberFragmentRoot", page.fragments.get(0), page.roots.get(0));
                page.resume(s.app);
                awaitWorker(s.owner);
                ImmersiveBackgroundResumeChecks.binding(renderer, page.lists.get(1));
                ImmersiveBackgroundResumeChecks.binding(renderer, list);
                var classicList = new ConversationListView(page.activity);
                new cp5.a1().X(classicList);
                ImmersiveBackgroundResumeChecks.binding(renderer, classicList);
                if (!first) setPeers(s, true);
                page.resume(s.app);
                awaitWorker(s.owner);
                var states = s.registry.states();
                if (!s.errors.isEmpty()) throw new AssertionError("8080 display peers: " + states, s.errors.get(0));
                check("ENABLED".equals(states.get(ID)) && "ENABLED".equals(states.get("message_details"))
                        && "ENABLED".equals(states.get(HomeExtensionSettings.ID))
                        && "ENABLED".equals(states.get(HomeCapsuleSettings.ID))
                        && "ENABLED".equals(states.get("home_side_panel")) && s.errors.isEmpty(),
                        "8080 display peers: " + states + " " + s.errors);
                check(HomeSidePanelDrawer.attached == 1, "Side owner attached one drawer");
                var rowHook = nativeHooks.get(bind);
                var classicHook = nativeHooks.get(getView);
                var dispatchHook = nativeHooks.get(dispatch);
                var visibilityHook = nativeHooks.get(visibility);
                check(classicHook != null && rowHook != null && dispatchHook != null && visibilityHook != null,
                        "Exact display hooks installed");
                Map<View, Boolean> dirty = (Map<View, Boolean>) field(renderer, renderer.getClass(), "dirtyBoundRows");
                var holder = new qw5.s0();
                holder.itemView = new View(page.activity);
                Object[] args = {holder, new qm5.d(), 0, 0, false, List.of()};
                holder.m = (androidx.recyclerview.widget.RecyclerView) page.lists.get(1);
                hook(bind, new ip5.o(), args, null);
                check(!dirty.containsKey(holder.itemView), "A foreign list cannot claim a conversation row");
                holder.m = list;
                hook(bind, new ip5.o(), args, null);
                check(Boolean.TRUE.equals(dirty.remove(holder.itemView)), "Owned holder marks current itemView on bind");
                if (closeFirst) {
                    setPeers(s, false);
                    s.enable(true);
                } else s.enable(false);
                check(nativeHooks.get(getView) == classicHook && nativeHooks.get(bind) == rowHook
                        && nativeHooks.get(dispatch) == dispatchHook,
                        "Either close order retains physical row/dispatch identity");
                check(nativeHooks.get(visibility) == visibilityHook, "Side/immersive visibility identity");
                hook(bind, new ip5.o(), args, null);
                check(dirty.containsKey(holder.itemView) == closeFirst, "No late writes from retired renderer");
                if (!closeFirst) setPeers(s, false);
                s.enable(false);
                check(nativeHooks.isEmpty() && s.errors.isEmpty() && HomeSidePanelDrawer.attached == 0,
                        "Shared display cleanup " + s.errors);
            }
        System.out.println("PASS 8080 immersive + details + side + home + capsule installers; "
                + "80 cycles, both orders, recycled row ownership and cleanup");
    }

    public static void main(String[] args) throws Exception {
        check(SideOwnerChecks.ENV.profile() == HostProfile.V8080_3220, "Explicit modern environment");
        admission();
        ImmersiveWindowOwnershipChecks.run();
        configuration();
        lifecycle();
        sharedHooks();
        executorCancellation();
        renderFlow();
        resourceRace();
        displayPeers();
        ImmersiveBackgroundResumeChecks.callbackAndResourceSemantics();
        ImmersiveBackgroundResumeChecks.backgroundSurfaces();
        lateInstallFailure();
    }
}
